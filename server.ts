import crypto from 'crypto';
import express from 'express';
import http from 'http';
import path from 'path';
import { Readable } from 'stream';
import { fileURLToPath } from 'url';
import {
  handleWebDavConnect,
  handleWebDavDisconnect,
  handleWebDavList,
  handleWebDavStream,
  validateSafeRemoteUrl,
} from './server/webdav.ts';
import { CURATED_STATIONS } from './src/data/stationSeeds.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || (process.env.NODE_ENV === 'production' ? 8000 : 3000);

function normalizeHttpOrigin(raw?: string): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.username || parsed.password) return null;
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
    return parsed.origin;
  } catch {
    return null;
  }
}

const NODE_REGION = (process.env.NODE_REGION || 'primary').trim() || 'primary';
const CN_STREAM_PROXY_ORIGIN = normalizeHttpOrigin(process.env.CN_STREAM_PROXY_ORIGIN);
const RELAY_ALLOWED_ORIGINS = new Set(
  (process.env.RELAY_ALLOWED_ORIGINS || '')
    .split(',')
    .map((item) => normalizeHttpOrigin(item))
    .filter((item): item is string => Boolean(item))
);
const HLS_SIGNING_KEY = crypto.randomBytes(32);

function signHlsTarget(stationId: string, targetUrl: string): string {
  return crypto
    .createHmac('sha256', HLS_SIGNING_KEY)
    .update(`${stationId}\n${targetUrl}`)
    .digest('hex')
    .slice(0, 32);
}

function verifyHlsSignature(stationId: string, targetUrl: string, sig: string): boolean {
  if (!sig || sig.length !== 32) return false;
  const expected = signHlsTarget(stationId, targetUrl);
  const a = Buffer.from(expected, 'utf8');
  const b = Buffer.from(sig, 'utf8');
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function buildProxiedHlsPath(stationId: string, rawRef: string, baseUrl: string): string | null {
  const trimmedRef = rawRef.trim();
  if (!trimmedRef) return null;
  try {
    const resolved = new URL(trimmedRef, baseUrl);
    if (resolved.protocol !== 'http:' && resolved.protocol !== 'https:') {
      return null;
    }
    const targetUrl = resolved.toString();
    if (!isSafePublicUrl(targetUrl)) {
      return null;
    }
    const sig = signHlsTarget(stationId, targetUrl);
    return `/api/hls?id=${encodeURIComponent(stationId)}&u=${encodeURIComponent(targetUrl)}&sig=${sig}`;
  } catch {
    return null;
  }
}

function rewriteHlsPlaylist(manifestText: string, stationId: string, baseUrl: string): string {
  return manifestText
    .split(/\r?\n/)
    .map((line) => {
      const trimmed = line.trim();
      if (!trimmed) return line;
      if (trimmed.startsWith('#')) {
        return line.replace(/URI="([^"]+)"/gi, (fullMatch, ref: string) => {
          const proxied = buildProxiedHlsPath(stationId, ref, baseUrl);
          return proxied ? `URI="${proxied}"` : fullMatch;
        });
      }
      return buildProxiedHlsPath(stationId, trimmed, baseUrl) || line;
    })
    .join('\n');
}

function applyPublicRelayCors(req: express.Request, res: express.Response): void {
  const originHeader = typeof req.headers.origin === 'string' ? req.headers.origin : '';
  if (RELAY_ALLOWED_ORIGINS.size > 0) {
    const normalizedReqOrigin = normalizeHttpOrigin(originHeader);
    if (normalizedReqOrigin && RELAY_ALLOWED_ORIGINS.has(normalizedReqOrigin)) {
      res.setHeader('Access-Control-Allow-Origin', normalizedReqOrigin);
      res.setHeader('Vary', 'Origin');
    }
  } else {
    res.setHeader('Access-Control-Allow-Origin', '*');
  }
  res.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, OPTIONS');
  res.setHeader('Access-Control-Expose-Headers', 'Content-Type, Content-Length, Accept-Ranges');
}



function isSafePublicUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
    const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host.startsWith('127.') ||
      host === '::1' ||
      host === '::' ||
      host === '0.0.0.0' ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
      host.startsWith('169.254.') ||
      /^172\.(1[6-9]|2\d|3[0-1])\./.test(host) ||
      /^100\.(6[4-9]|[7-9]\d|1[0-1]\d|12[0-7])\./.test(host) ||
      host.startsWith('fe80:') ||
      host.startsWith('fc') ||
      host.startsWith('fd') ||
      host.startsWith('::ffff:') ||
      host.endsWith('.localhost') ||
      host.endsWith('.local') ||
      host.endsWith('.internal')
    ) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

async function fetchStreamWithSafeRedirects(
  initialUrl: string,
  method: 'HEAD' | 'GET',
  signal: AbortSignal,
  headers: Record<string, string>
): Promise<{ response: globalThis.Response; finalUrl: string }> {
  let currentUrl = initialUrl;
  for (let hop = 0; hop < 5; hop++) {
    await validateSafeRemoteUrl(currentUrl, '广播流');
    const attempt = await fetch(currentUrl, {
      method,
      signal,
      redirect: 'manual',
      headers,
    });

    if (attempt.status >= 300 && attempt.status < 400) {
      await attempt.body?.cancel().catch(() => {});
      const location = attempt.headers.get('location');
      if (!location) {
        throw new Error('Upstream redirect missing location');
      }
      const nextUrl = new URL(location, currentUrl);
      await validateSafeRemoteUrl(nextUrl.toString(), '广播流');
      currentUrl = nextUrl.toString();
      continue;
    }

    return { response: attempt, finalUrl: currentUrl };
  }
  throw new Error('Too many upstream redirects');
}

async function createServer() {
  const app = express();
  app.use(express.json({ limit: '64kb' }));

  app.options('/api/health', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  app.get('/api/health', (req, res) => {
    applyPublicRelayCors(req, res);
    res.setHeader('Cache-Control', 'no-store');
    res.json({ ok: true, nodeRegion: NODE_REGION });
  });

  app.options('/api/routing-config', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  app.get('/api/routing-config', (req, res) => {
    applyPublicRelayCors(req, res);
    res.setHeader('Cache-Control', 'no-store');
    res.json({
      cnProxyOrigin: CN_STREAM_PROXY_ORIGIN,
      nodeRegion: NODE_REGION,
    });
  });

  app.post('/api/webdav/connect', handleWebDavConnect);
  app.post('/api/webdav/list', handleWebDavList);
  app.post('/api/webdav/disconnect', handleWebDavDisconnect);
  app.head('/api/webdav/stream', handleWebDavStream);
  app.get('/api/webdav/stream', handleWebDavStream);

  app.options('/api/stations', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  app.get('/api/stations', (req, res) => {
    applyPublicRelayCors(req, res);
    const routing = {
      cnProxyOrigin: CN_STREAM_PROXY_ORIGIN,
      nodeRegion: NODE_REGION,
    };
    res.json({ stations: CURATED_STATIONS, updatedAt: Date.now(), routing });
  });

  app.options('/api/stream', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  const handleRadioStreamProxy = async (req: express.Request, res: express.Response) => {
    applyPublicRelayCors(req, res);
    const stationId = typeof req.query.id === 'string' ? req.query.id : '';
    const useFallback = req.query.fallback === '1';

    const station = CURATED_STATIONS.find((s) => s.id === stationId);

    if (!station) {
      res.status(404).json({ error: 'Station not found' });
      return;
    }

    const targetUrl = useFallback && station.fallbackUrl ? station.fallbackUrl : station.streamUrl;
    const isHead = req.method === 'HEAD';
    req.setTimeout(0);
    res.setTimeout(0);
    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 18000);
    let idleTimer: ReturnType<typeof setTimeout> | null = null;
    let nodeStream: Readable | null = null;

    const clearIdleTimer = () => {
      if (idleTimer !== null) {
        clearTimeout(idleTimer);
        idleTimer = null;
      }
    };

    const resetIdleTimer = () => {
      clearIdleTimer();
      idleTimer = setTimeout(() => {
        controller.abort();
        nodeStream?.destroy(new Error('Upstream stream idle timeout'));
      }, 35000);
    };

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
        clearIdleTimer();
        controller.abort();
        nodeStream?.destroy();
      }
    });

    try {
      const upstreamHeaders = {
        'User-Agent': 'XinghaiFM/1.0',
        Accept: '*/*',
        'Accept-Encoding': 'identity',
        Connection: 'keep-alive',
      };

      // Many Icecast/Shoutcast/Qingting streams reject or choke on HEAD (400/404/socket error),
      // so probe headers via GET and abort the body immediately for HEAD requests.
      const { response: upstream } = await fetchStreamWithSafeRedirects(
        targetUrl,
        'GET',
        controller.signal,
        upstreamHeaders
      );

      clearTimeout(connectTimer);

      if (!upstream.ok || (!isHead && !upstream.body)) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'audio/mpeg';
      res.setHeader('Content-Type', contentType);
      res.setHeader('Accept-Ranges', 'none');
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('X-Accel-Buffering', 'no');

      if (isHead) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        res.status(200).end();
        return;
      }

      res.socket?.setKeepAlive(true, 15000);
      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      resetIdleTimer();
      nodeStream.on('data', resetIdleTimer);
      nodeStream.on('end', clearIdleTimer);
      nodeStream.on('close', clearIdleTimer);
      nodeStream.on('error', () => {
        clearIdleTimer();
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.pipe(res);
    } catch {
      clearTimeout(connectTimer);
      clearIdleTimer();
      if (!res.headersSent) {
        res.status(504).json({ error: 'Stream connection timed out or unavailable' });
      }
    }
  };

  app.head('/api/stream', handleRadioStreamProxy);
  app.get('/api/stream', handleRadioStreamProxy);

  app.options('/api/hls', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  const handleHlsProxy = async (req: express.Request, res: express.Response) => {
    applyPublicRelayCors(req, res);
    const stationId = typeof req.query.id === 'string' ? req.query.id : '';
    const useFallback = req.query.fallback === '1';
    const subUrl = typeof req.query.u === 'string' ? req.query.u : '';
    const sig = typeof req.query.sig === 'string' ? req.query.sig : '';

    const station = CURATED_STATIONS.find((s) => s.id === stationId);

    if (!station) {
      res.status(404).json({ error: 'Station not found' });
      return;
    }

    let targetUrl: string;
    if (subUrl) {
      if (!verifyHlsSignature(station.id, subUrl, sig)) {
        res.status(403).json({ error: 'Invalid HLS proxy signature' });
        return;
      }
      targetUrl = subUrl;
    } else {
      targetUrl = useFallback && station.fallbackUrl ? station.fallbackUrl : station.streamUrl;
    }

    const isHead = req.method === 'HEAD';
    req.setTimeout(0);
    res.setTimeout(0);
    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 15000);
    let nodeStream: Readable | null = null;

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
        controller.abort();
        nodeStream?.destroy();
      }
    });

    try {
      const { response: upstream, finalUrl } = await fetchStreamWithSafeRedirects(
        targetUrl,
        'GET',
        controller.signal,
        {
          'User-Agent':
            'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15',
          Accept: '*/*',
          Connection: 'keep-alive',
        }
      );

      if (!upstream.ok || (!isHead && !upstream.body)) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'application/octet-stream';
      const lowerCt = contentType.toLowerCase();
      let pathname = '';
      try {
        pathname = new URL(finalUrl).pathname.toLowerCase();
      } catch {
        pathname = '';
      }
      const isPlaylist =
        lowerCt.includes('mpegurl') ||
        lowerCt.includes('m3u') ||
        lowerCt.includes('text/plain') ||
        pathname.endsWith('.m3u8') ||
        pathname.endsWith('.m3u') ||
        (!subUrl && Boolean(station.isHls || targetUrl.toLowerCase().includes('.m3u8')));

      if (isHead) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        res.setHeader(
          'Content-Type',
          isPlaylist ? 'application/vnd.apple.mpegurl; charset=utf-8' : contentType
        );
        res.setHeader('Cache-Control', 'no-cache, no-store');
        res.status(200).end();
        return;
      }

      if (isPlaylist) {
        const text = await upstream.text();
        clearTimeout(connectTimer);
        if (text.length > 2 * 1024 * 1024) {
          res.status(502).json({ error: 'Playlist too large' });
          return;
        }
        const rewritten = rewriteHlsPlaylist(text, station.id, finalUrl);
        res.setHeader('Content-Type', 'application/vnd.apple.mpegurl; charset=utf-8');
        res.setHeader('Cache-Control', 'no-cache, no-store');
        res.setHeader('X-Accel-Buffering', 'no');
        res.status(200).send(rewritten);
        return;
      }

      clearTimeout(connectTimer);
      const contentLength = upstream.headers.get('content-length');
      if (contentLength) {
        res.setHeader('Content-Length', contentLength);
      }
      res.setHeader('Content-Type', contentType);
      res.setHeader('Accept-Ranges', 'none');
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('X-Accel-Buffering', 'no');

      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      nodeStream.on('error', () => {
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.pipe(res);
    } catch {
      clearTimeout(connectTimer);
      if (!res.headersSent) {
        res.status(504).json({ error: 'HLS stream connection timed out or unavailable' });
      }
    }
  };

  app.head('/api/hls', handleHlsProxy);
  app.get('/api/hls', handleHlsProxy);

  const httpServer = http.createServer(app);
  // Node 18+ defaults requestTimeout to 300s (5 minutes), which would abort long-lived
  // /api/stream and /api/webdav/stream responses mid-playback.
  httpServer.requestTimeout = 0;
  httpServer.keepAliveTimeout = 65_000;
  httpServer.headersTimeout = 66_000;

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        ws: { server: httpServer },
        watch: null,
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, 'dist');
    app.use(
      express.static(distPath, {
        setHeaders: (res, filePath) => {
          if (filePath.endsWith('sw.js')) {
            res.setHeader('Content-Type', 'application/javascript; charset=utf-8');
            res.setHeader('Cache-Control', 'no-cache, no-store, must-revalidate');
          } else if (filePath.endsWith('manifest.webmanifest')) {
            res.setHeader('Content-Type', 'application/manifest+json; charset=utf-8');
            res.setHeader('Cache-Control', 'no-cache');
          } else if (filePath.endsWith('index.html')) {
            res.setHeader('Cache-Control', 'no-cache');
          }
        },
      })
    );
    app.get('*', (req, res, next) => {
      if (req.path === '/sw.js' || req.path === '/manifest.webmanifest') {
        res.status(404).end();
        return;
      }
      if (req.path.startsWith('/api/')) {
        next();
        return;
      }
      res.setHeader('Cache-Control', 'no-cache');
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  httpServer.listen(PORT, '0.0.0.0', () => {
    console.log(`Xinghai FM server running on http://0.0.0.0:${PORT}`);
  });
}

createServer();
