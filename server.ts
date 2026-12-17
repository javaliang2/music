import compression from 'compression';
import crypto from 'crypto';
import express from 'express';
import http from 'http';
import net from 'net';
import path from 'path';
import { Readable } from 'stream';
import { fileURLToPath } from 'url';
import {
  fetchWithPinnedSsrf,
  getClientIp,
  handleWebDavConnect,
  handleWebDavDisconnect,
  handleWebDavList,
  handleWebDavStream,
  handleWebDavStreamToken,
  isPrivateIpAddress,
  PayloadTooLargeError,
  readResponseTextWithLimit,
} from './server/webdav.ts';
import { CURATED_STATIONS } from './src/data/stationSeeds.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const isTsxRuntime = process.execArgv.some((arg) => arg.includes('tsx'));
const isDevMode =
  process.env.NODE_ENV === 'development' ||
  (process.env.NODE_ENV !== 'production' &&
    (isTsxRuntime || process.env.npm_lifecycle_event === 'dev'));

const PORT = Number(process.env.PORT) || (isDevMode ? 3000 : 8000);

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

function createRateLimiter(options: {
  windowMs: number;
  max: number;
  message: string;
}): express.RequestHandler {
  const hits = new Map<string, { count: number; resetAt: number }>();
  const cleanupTimer = setInterval(() => {
    const now = Date.now();
    for (const [key, entry] of hits.entries()) {
      if (now >= entry.resetAt) {
        hits.delete(key);
      }
    }
  }, Math.max(30_000, options.windowMs));
  cleanupTimer.unref();

  return (req, res, next) => {
    if (req.method === 'OPTIONS') {
      next();
      return;
    }
    const ip = getClientIp(req);
    const now = Date.now();
    let bucket = hits.get(ip);
    if (!bucket || now >= bucket.resetAt) {
      bucket = { count: 0, resetAt: now + options.windowMs };
      hits.set(ip, bucket);
    }
    bucket.count += 1;
    if (bucket.count > options.max) {
      const retryAfterSec = Math.max(1, Math.ceil((bucket.resetAt - now) / 1000));
      res.setHeader('Retry-After', String(retryAfterSec));
      res.status(429).json({ error: options.message });
      return;
    }
    next();
  };
}

function limitConcurrentConnections(maxConcurrent: number, message: string): express.RequestHandler {
  const activeCounts = new Map<string, number>();

  return (req, res, next) => {
    if (req.method === 'OPTIONS') {
      next();
      return;
    }
    const ip = getClientIp(req);
    const current = activeCounts.get(ip) || 0;
    if (current >= maxConcurrent) {
      res.status(429).json({ error: message });
      return;
    }

    activeCounts.set(ip, current + 1);
    let released = false;
    const release = () => {
      if (released) return;
      released = true;
      const latest = activeCounts.get(ip) || 0;
      if (latest <= 1) {
        activeCounts.delete(ip);
      } else {
        activeCounts.set(ip, latest - 1);
      }
    };

    res.on('close', release);
    res.on('finish', release);
    next();
  };
}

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

function isSafePublicUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
    const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      !host ||
      host === 'localhost' ||
      host.endsWith('.localhost') ||
      host.endsWith('.local') ||
      host.endsWith('.internal')
    ) {
      return false;
    }
    if (net.isIP(host)) {
      return !isPrivateIpAddress(host);
    }
    return true;
  } catch {
    return false;
  }
}

function buildProxiedHlsPath(
  stationId: string,
  rawRef: string,
  baseUrl: string,
  endpointPath: '/api/hls' | '/api/custom/hls' = '/api/hls'
): string | null {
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
    if (endpointPath === '/api/custom/hls') {
      return `/api/custom/hls?u=${encodeURIComponent(targetUrl)}&sig=${sig}`;
    }
    return `/api/hls?id=${encodeURIComponent(stationId)}&u=${encodeURIComponent(targetUrl)}&sig=${sig}`;
  } catch {
    return null;
  }
}

function rewriteHlsPlaylist(
  manifestText: string,
  stationId: string,
  baseUrl: string,
  endpointPath: '/api/hls' | '/api/custom/hls' = '/api/hls'
): string {
  const lines = manifestText.split(/\r?\n/);
  const output: string[] = [];
  let skipNextUriLine = false;

  for (const line of lines) {
    const trimmed = line.trim();
    if (!trimmed) {
      output.push(line);
      continue;
    }
    if (trimmed.startsWith('#')) {
      skipNextUriLine = false;
      let blockedTagUri = false;
      const rewrittenTag = line.replace(/URI="([^"]+)"/gi, (_fullMatch, ref: string) => {
        const proxied = buildProxiedHlsPath(stationId, ref, baseUrl, endpointPath);
        if (!proxied) {
          blockedTagUri = true;
          return '';
        }
        return `URI="${proxied}"`;
      });
      if (blockedTagUri) {
        if (/^#EXT-X-STREAM-INF/i.test(trimmed)) {
          skipNextUriLine = true;
        }
        continue;
      }
      output.push(rewrittenTag);
      continue;
    }

    if (skipNextUriLine) {
      skipNextUriLine = false;
      continue;
    }

    const proxied = buildProxiedHlsPath(stationId, trimmed, baseUrl, endpointPath);
    if (!proxied) {
      if (output.length > 0 && /^#EXTINF/i.test(output[output.length - 1].trim())) {
        output.pop();
      }
      continue;
    }
    output.push(proxied);
  }

  return output.join('\n');
}

function applyPublicRelayCors(req: express.Request, res: express.Response): void {
  const originHeader = typeof req.headers.origin === 'string' ? req.headers.origin : '';
  if (RELAY_ALLOWED_ORIGINS.size > 0) {
    // 白名单模式下响应随 Origin 变化，无论是否命中都声明 Vary，避免中间缓存串用
    res.vary('Origin'); // 追加而非覆盖，保留 compression 等中间件已设置的 Vary
    const normalizedReqOrigin = normalizeHttpOrigin(originHeader);
    if (normalizedReqOrigin && RELAY_ALLOWED_ORIGINS.has(normalizedReqOrigin)) {
      res.setHeader('Access-Control-Allow-Origin', normalizedReqOrigin);
    }
  } else {
    res.setHeader('Access-Control-Allow-Origin', '*');
  }
  res.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, OPTIONS');
  res.setHeader(
    'Access-Control-Expose-Headers',
    'Content-Type, Content-Length, Content-Range, Accept-Ranges'
  );
  if (req.method === 'OPTIONS') {
    // 预检响应：允许 Range/Content-Type，并让浏览器缓存预检结果（Chrome 上限 7200s，Safari 更低）
    res.setHeader('Access-Control-Allow-Headers', 'Range, Content-Type');
    res.setHeader('Access-Control-Max-Age', '7200');
  }
}

function parseTrustProxy(raw?: string): boolean | number | string | undefined {
  if (!raw) return undefined;
  const trimmed = raw.trim();
  if (!trimmed) return undefined;
  const lower = trimmed.toLowerCase();
  if (lower === 'false') return false;
  if (lower === 'true') return 1;
  if (/^\d+$/.test(trimmed)) {
    const hops = Number(trimmed);
    return Number.isSafeInteger(hops) ? hops : undefined;
  }
  return trimmed;
}

async function createServer() {
  const app = express();
  app.disable('x-powered-by');
  const trustProxy = parseTrustProxy(process.env.TRUST_PROXY);
  if (trustProxy !== undefined) {
    app.set('trust proxy', trustProxy);
  }

  // Baseline response hardening (kept iframe-safe without X-Frame-Options)
  app.use((_req, res, next) => {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
    next();
  });

  app.use(
    compression({
      filter: (req, res) => {
        if (
          req.path.startsWith('/api/stream') ||
          req.path.startsWith('/api/custom/stream') ||
          req.path.startsWith('/api/webdav/stream')
        ) {
          return false;
        }
        return compression.filter(req, res);
      },
    })
  );

  app.use(express.json({ limit: '64kb' }));

  const stationsLimiter = createRateLimiter({
    windowMs: 60_000,
    max: 120,
    message: '请求过于频繁，请稍后再试',
  });
  const webdavConnectLimiter = createRateLimiter({
    windowMs: 5 * 60_000,
    max: 15,
    message: 'WebDAV 连接尝试过于频繁，请 5 分钟后再试',
  });
  const webdavApiLimiter = createRateLimiter({
    windowMs: 60_000,
    max: 90,
    message: 'WebDAV 目录请求过于频繁，请稍后再试',
  });
  const streamLimiter = createRateLimiter({
    windowMs: 60_000,
    max: 150,
    message: '音频流请求过于频繁，请稍后再试',
  });
  const hlsLimiter = createRateLimiter({
    windowMs: 60_000,
    max: 800,
    message: 'HLS 分片请求过于频繁，请稍后再试',
  });
  const streamConcurrencyGuard = limitConcurrentConnections(
    20,
    '当前并发音频流数量已达上限，请关闭多余播放窗口后重试'
  );
  const hlsConcurrencyGuard = limitConcurrentConnections(
    32,
    '当前并发 HLS 请求已达上限，请稍后重试'
  );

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

  app.post('/api/webdav/connect', webdavConnectLimiter, handleWebDavConnect);
  app.post('/api/webdav/list', webdavApiLimiter, handleWebDavList);
  app.post('/api/webdav/stream-token', webdavApiLimiter, handleWebDavStreamToken);
  app.post('/api/webdav/disconnect', webdavApiLimiter, handleWebDavDisconnect);
  app.head('/api/webdav/stream', streamLimiter, streamConcurrencyGuard, handleWebDavStream);
  app.get('/api/webdav/stream', streamLimiter, streamConcurrencyGuard, handleWebDavStream);

  app.options('/api/stations', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  app.get('/api/stations', stationsLimiter, (req, res) => {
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
    let closeAgent: (() => void) | null = null;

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
      closeAgent?.();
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
      const result = await fetchWithPinnedSsrf(targetUrl, {
        method: 'GET',
        signal: controller.signal,
        headers: upstreamHeaders,
        label: '广播流',
        maxRedirects: 5,
      });
      closeAgent = result.closeAgent;
      const upstream = result.response;

      clearTimeout(connectTimer);

      if (!upstream.ok || (!isHead && !upstream.body)) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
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
        closeAgent();
        res.status(200).end();
        return;
      }

      res.socket?.setKeepAlive(true, 15000);
      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      resetIdleTimer();
      nodeStream.on('data', resetIdleTimer);
      nodeStream.on('end', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('close', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('error', () => {
        clearIdleTimer();
        closeAgent?.();
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.pipe(res);
    } catch {
      clearTimeout(connectTimer);
      clearIdleTimer();
      closeAgent?.();
      if (!res.headersSent) {
        res.status(504).json({ error: 'Stream connection timed out or unavailable' });
      }
    }
  };

  app.head('/api/stream', streamLimiter, streamConcurrencyGuard, handleRadioStreamProxy);
  app.get('/api/stream', streamLimiter, streamConcurrencyGuard, handleRadioStreamProxy);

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
    let idleTimer: ReturnType<typeof setTimeout> | null = null;
    let nodeStream: Readable | null = null;
    let closeAgent: (() => void) | null = null;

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
        nodeStream?.destroy(new Error('HLS upstream idle timeout'));
      }, 30000);
    };

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
        clearIdleTimer();
        controller.abort();
        nodeStream?.destroy();
      } else {
        clearIdleTimer();
      }
      closeAgent?.();
    });

    try {
      const result = await fetchWithPinnedSsrf(targetUrl, {
        method: 'GET',
        signal: controller.signal,
        headers: {
          'User-Agent':
            'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15',
          Accept: '*/*',
          Connection: 'keep-alive',
        },
        label: 'HLS 广播流',
        maxRedirects: 5,
      });
      closeAgent = result.closeAgent;
      const upstream = result.response;
      const finalUrl = result.finalUrl;

      if (!upstream.ok || (!isHead && !upstream.body)) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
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
        closeAgent();
        res.setHeader(
          'Content-Type',
          isPlaylist ? 'application/vnd.apple.mpegurl; charset=utf-8' : contentType
        );
        res.setHeader('Cache-Control', 'no-cache, no-store');
        res.status(200).end();
        return;
      }

      if (isPlaylist) {
        const text = await readResponseTextWithLimit(
          upstream,
          2 * 1024 * 1024,
          'Playlist too large'
        );
        clearTimeout(connectTimer);
        closeAgent();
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

      res.socket?.setKeepAlive(true, 15000);
      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      resetIdleTimer();
      nodeStream.on('data', resetIdleTimer);
      nodeStream.on('error', () => {
        clearIdleTimer();
        closeAgent?.();
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.on('close', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('end', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.pipe(res);
    } catch (err) {
      clearTimeout(connectTimer);
      clearIdleTimer();
      closeAgent?.();
      if (!res.headersSent) {
        if (err instanceof PayloadTooLargeError) {
          res.status(502).json({ error: err.message });
        } else {
          res.status(504).json({ error: 'HLS stream connection timed out or unavailable' });
        }
      }
    }
  };

  app.head('/api/hls', hlsLimiter, hlsConcurrencyGuard, handleHlsProxy);
  app.get('/api/hls', hlsLimiter, hlsConcurrencyGuard, handleHlsProxy);

  const isDisallowedRelayMime = (contentType: string): boolean => {
    const lower = contentType.toLowerCase();
    return (
      lower.includes('text/html') ||
      lower.includes('application/xhtml') ||
      lower.includes('image/svg') ||
      lower.includes('javascript') ||
      lower.includes('text/xml') ||
      lower.includes('application/xml')
    );
  };

  const isAllowedMediaStreamMime = (contentType: string): boolean => {
    if (!contentType) return true;
    const lower = contentType.toLowerCase();
    if (isDisallowedRelayMime(lower)) return false;
    return (
      lower.startsWith('audio/') ||
      lower.startsWith('video/') ||
      lower.includes('application/octet-stream') ||
      lower.includes('binary/octet-stream') ||
      lower.includes('application/ogg') ||
      lower.includes('application/mp4') ||
      lower.includes('flv-application/')
    );
  };

  app.options('/api/custom/stream', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  const handleCustomStreamProxy = async (req: express.Request, res: express.Response) => {
    applyPublicRelayCors(req, res);
    const targetUrl = typeof req.query.u === 'string' ? req.query.u.trim() : '';
    if (!targetUrl || !isSafePublicUrl(targetUrl)) {
      res.status(400).json({
        error: '仅支持通过服务端中转公开 http(s) 音视频流，局域网内网地址请使用 Android 客户端或本地 HTTP 访问',
      });
      return;
    }

    const isHead = req.method === 'HEAD';
    req.setTimeout(0);
    res.setTimeout(0);
    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 18000);
    let idleTimer: ReturnType<typeof setTimeout> | null = null;
    let nodeStream: Readable | null = null;
    let closeAgent: (() => void) | null = null;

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
        nodeStream?.destroy(new Error('Custom upstream idle timeout'));
      }, 35000);
    };

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
        clearIdleTimer();
        controller.abort();
        nodeStream?.destroy();
      } else {
        clearIdleTimer();
      }
      closeAgent?.();
    });

    try {
      const result = await fetchWithPinnedSsrf(targetUrl, {
        method: 'GET',
        signal: controller.signal,
        headers: {
          'User-Agent': 'XinghaiFM/1.0',
          Accept: '*/*',
          'Accept-Encoding': 'identity',
          Connection: 'keep-alive',
        },
        label: '自定义音视频流',
        maxRedirects: 5,
        stripAuthOnCrossOrigin: true,
      });
      closeAgent = result.closeAgent;
      const upstream = result.response;
      clearTimeout(connectTimer);

      if (!upstream.ok || (!isHead && !upstream.body)) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'audio/mpeg';
      if (!isAllowedMediaStreamMime(contentType)) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.status(415).json({ error: '目标地址返回的不是受支持的音视频媒体流' });
        return;
      }

      res.setHeader('Content-Type', contentType);
      res.setHeader('Content-Security-Policy', 'sandbox');
      res.setHeader('Accept-Ranges', 'none');
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('X-Accel-Buffering', 'no');

      if (isHead) {
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.status(200).end();
        return;
      }

      res.socket?.setKeepAlive(true, 15000);
      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      resetIdleTimer();
      nodeStream.on('data', resetIdleTimer);
      nodeStream.on('end', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('close', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('error', () => {
        clearIdleTimer();
        closeAgent?.();
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.pipe(res);
    } catch {
      clearTimeout(connectTimer);
      clearIdleTimer();
      closeAgent?.();
      if (!res.headersSent) {
        res.status(504).json({ error: 'Custom stream connection timed out or unavailable' });
      }
    }
  };

  app.head('/api/custom/stream', streamLimiter, streamConcurrencyGuard, handleCustomStreamProxy);
  app.get('/api/custom/stream', streamLimiter, streamConcurrencyGuard, handleCustomStreamProxy);

  app.options('/api/custom/hls', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  const handleCustomHlsProxy = async (req: express.Request, res: express.Response) => {
    applyPublicRelayCors(req, res);
    const targetUrl = typeof req.query.u === 'string' ? req.query.u.trim() : '';
    const sig = typeof req.query.sig === 'string' ? req.query.sig : '';

    if (!targetUrl || !isSafePublicUrl(targetUrl)) {
      res.status(400).json({
        error: '仅支持通过服务端中转公开 http(s) HLS 直播流，局域网内网地址请使用 Android 客户端或本地 HTTP 访问',
      });
      return;
    }
    if (sig && !verifyHlsSignature('__custom__', targetUrl, sig)) {
      res.status(403).json({ error: 'Invalid custom HLS proxy signature' });
      return;
    }

    const isHead = req.method === 'HEAD';
    req.setTimeout(0);
    res.setTimeout(0);
    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 15000);
    let idleTimer: ReturnType<typeof setTimeout> | null = null;
    let nodeStream: Readable | null = null;
    let closeAgent: (() => void) | null = null;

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
        nodeStream?.destroy(new Error('Custom HLS upstream idle timeout'));
      }, 30000);
    };

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
        clearIdleTimer();
        controller.abort();
        nodeStream?.destroy();
      } else {
        clearIdleTimer();
      }
      closeAgent?.();
    });

    try {
      const result = await fetchWithPinnedSsrf(targetUrl, {
        method: 'GET',
        signal: controller.signal,
        headers: {
          'User-Agent':
            'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15',
          Accept: '*/*',
          Connection: 'keep-alive',
        },
        label: '自定义 HLS 直播流',
        maxRedirects: 5,
        stripAuthOnCrossOrigin: true,
      });
      closeAgent = result.closeAgent;
      const upstream = result.response;
      const finalUrl = result.finalUrl;

      if (!upstream.ok || (!isHead && !upstream.body)) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'application/octet-stream';
      if (isDisallowedRelayMime(contentType)) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.status(415).json({ error: '目标地址返回的不是有效的 HLS 列表或媒体分片' });
        return;
      }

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
        (!sig && targetUrl.toLowerCase().includes('.m3u8'));

      if (isHead) {
        clearTimeout(connectTimer);
        await upstream.body?.cancel().catch(() => {});
        controller.abort();
        closeAgent();
        res.setHeader(
          'Content-Type',
          isPlaylist ? 'application/vnd.apple.mpegurl; charset=utf-8' : contentType
        );
        res.setHeader('Content-Security-Policy', 'sandbox');
        res.setHeader('Cache-Control', 'no-cache, no-store');
        res.status(200).end();
        return;
      }

      if (isPlaylist) {
        const text = await readResponseTextWithLimit(
          upstream,
          2 * 1024 * 1024,
          'Playlist too large'
        );
        clearTimeout(connectTimer);
        closeAgent();
        const rewritten = rewriteHlsPlaylist(text, '__custom__', finalUrl, '/api/custom/hls');
        res.setHeader('Content-Type', 'application/vnd.apple.mpegurl; charset=utf-8');
        res.setHeader('Content-Security-Policy', 'sandbox');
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
      res.setHeader('Content-Security-Policy', 'sandbox');
      res.setHeader('Accept-Ranges', 'none');
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('X-Accel-Buffering', 'no');

      res.socket?.setKeepAlive(true, 15000);
      nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      resetIdleTimer();
      nodeStream.on('data', resetIdleTimer);
      nodeStream.on('error', () => {
        clearIdleTimer();
        closeAgent?.();
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.on('close', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.on('end', () => {
        clearIdleTimer();
        closeAgent?.();
      });
      nodeStream.pipe(res);
    } catch (err) {
      clearTimeout(connectTimer);
      clearIdleTimer();
      closeAgent?.();
      if (!res.headersSent) {
        if (err instanceof PayloadTooLargeError) {
          res.status(502).json({ error: err.message });
        } else {
          res.status(504).json({ error: 'Custom HLS stream connection timed out or unavailable' });
        }
      }
    }
  };

  app.head('/api/custom/hls', hlsLimiter, hlsConcurrencyGuard, handleCustomHlsProxy);
  app.get('/api/custom/hls', hlsLimiter, hlsConcurrencyGuard, handleCustomHlsProxy);

  const m3uFetchLimiter = createRateLimiter({
    windowMs: 60_000,
    max: 12,
    message: 'M3U 订阅拉取过于频繁，请稍后再试',
  });
  const m3uConcurrencyGuard = limitConcurrentConnections(
    3,
    '当前 M3U 订阅拉取并发已达上限，请稍后再试'
  );

  const handleFetchM3u: express.RequestHandler = async (req, res) => {
    const rawUrl = typeof req.body?.url === 'string' ? req.body.url.trim() : '';
    if (!rawUrl || !isSafePublicUrl(rawUrl)) {
      res.status(400).json({ error: '请输入有效的公开 http:// 或 https:// 订阅地址' });
      return;
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 10_000);
    let closeAgent: (() => void) | null = null;
    try {
      const result = await fetchWithPinnedSsrf(rawUrl, {
        method: 'GET',
        signal: controller.signal,
        headers: {
          'User-Agent': 'XinghaiFM/1.0',
          Accept: 'application/vnd.apple.mpegurl, application/x-mpegurl, audio/mpegurl, text/plain, */*',
        },
        label: 'M3U 订阅源',
        maxRedirects: 4,
        stripAuthOnCrossOrigin: true,
      });
      closeAgent = result.closeAgent;
      const upstream = result.response;
      if (!upstream.ok || !upstream.body) {
        await upstream.body?.cancel().catch(() => {});
        res.status(502).json({ error: `订阅源返回 HTTP ${upstream.status}` });
        return;
      }

      const contentType = (upstream.headers.get('content-type') || '').toLowerCase();
      if (
        contentType &&
        !contentType.includes('text/') &&
        !contentType.includes('mpegurl') &&
        !contentType.includes('m3u') &&
        !contentType.includes('octet-stream')
      ) {
        await upstream.body.cancel().catch(() => {});
        res.status(415).json({ error: '目标地址返回的不是 M3U 文本或播放列表格式' });
        return;
      }

      const maxBytes = 3 * 1024 * 1024; // 3 MB
      const text = await readResponseTextWithLimit(
        upstream,
        maxBytes,
        'M3U 订阅文件超过 3 MB 大小限制'
      );

      const headSample = text.slice(0, 512).trimStart().toLowerCase();
      if (headSample.startsWith('<!doctype html') || headSample.startsWith('<html')) {
        res.status(422).json({ error: '目标地址返回了网页内容而非 M3U 播放列表' });
        return;
      }

      const looksLikeM3uOrLinks =
        /#EXTM3U/i.test(text) ||
        /#EXTINF/i.test(text) ||
        /^[^\s#,]+,https?:\/\/\S+/im.test(text) ||
        /^https?:\/\/\S+/im.test(text);
      if (!looksLikeM3uOrLinks) {
        res.status(422).json({ error: '未在响应中识别到有效的 M3U 频道内容' });
        return;
      }

      res.setHeader('Cache-Control', 'no-store');
      res.json({
        text,
        finalUrl: result.finalUrl,
        fetchedAt: Date.now(),
      });
    } catch (err) {
      if (err instanceof PayloadTooLargeError) {
        res.status(413).json({ error: err.message });
      } else {
        res.status(504).json({ error: '拉取 M3U 订阅超时或地址不可达' });
      }
    } finally {
      clearTimeout(timer);
      closeAgent?.();
    }
  };

  app.post('/api/tv/fetch-m3u', m3uFetchLimiter, m3uConcurrencyGuard, handleFetchM3u);
  app.post('/api/radio/fetch-m3u', m3uFetchLimiter, m3uConcurrencyGuard, handleFetchM3u);

  const httpServer = http.createServer(app);
  // Node 18+ defaults requestTimeout to 300s (5 minutes), which would abort long-lived
  // /api/stream and /api/webdav/stream responses mid-playback.
  httpServer.requestTimeout = 0;
  httpServer.keepAliveTimeout = 65_000;
  httpServer.headersTimeout = 66_000;

  if (isDevMode) {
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
    const assetsDirPrefix = `${path.join(distPath, 'assets')}${path.sep}`;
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
          } else if (filePath.startsWith(assetsDirPrefix)) {
            res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');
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

  const shutdown = () => {
    const forceTimer = setTimeout(() => process.exit(0), 5000);
    forceTimer.unref();
    httpServer.close(() => {
      clearTimeout(forceTimer);
      process.exit(0);
    });
  };
  process.once('SIGTERM', shutdown);
  process.once('SIGINT', shutdown);

  httpServer.listen(PORT, '0.0.0.0', () => {
    console.log(`Xinghai FM server running on http://0.0.0.0:${PORT}`);
  });
}

createServer();
