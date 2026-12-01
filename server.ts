import express from 'express';
import path from 'path';
import { Readable } from 'stream';
import { fileURLToPath } from 'url';
import {
  handleWebDavConnect,
  handleWebDavDisconnect,
  handleWebDavList,
  handleWebDavStream,
} from './server/webdav.ts';
import { CURATED_STATIONS } from './src/data/stationSeeds.ts';
import type { GenreCategory, RadioStation, RegionCode } from './src/types/radio.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;
const CACHE_TTL_MS = 20 * 60 * 1000;

interface RadioBrowserRaw {
  stationuuid: string;
  name: string;
  url: string;
  url_resolved: string;
  countrycode: string;
  state: string;
  language: string;
  tags: string;
  codec: string;
  bitrate: number;
  hls: number;
  votes: number;
}

interface StationCache {
  stations: RadioStation[];
  fetchedAt: number;
}

let cache: StationCache = {
  stations: CURATED_STATIONS,
  fetchedAt: 0,
};

const REGION_MAP: Record<string, { region: Exclude<RegionCode, 'all'>; label: string; defaultCity: string }> = {
  CN: { region: 'mainland', label: '中国大陆', defaultCity: '北京 / 全国' },
  HK: { region: 'hongkong', label: '香港', defaultCity: '香港' },
  TW: { region: 'taiwan', label: '台湾', defaultCity: '台北' },
  MO: { region: 'macau', label: '澳门', defaultCity: '澳门' },
  SG: { region: 'overseas', label: '新加坡 / 海外华语', defaultCity: '新加坡' },
};

function classifyGenre(name: string, tags: string): { genre: Exclude<GenreCategory, 'all'>; label: string } {
  const combined = `${name} ${tags}`.toLowerCase();
  if (/cantopop|粤语|香港|港乐/.test(combined)) {
    return { genre: 'cantopop', label: '粤语金曲' };
  }
  if (/classical|guzheng|guqin|folk|traditional|民乐|国风|丝竹|古琴|戏曲/.test(combined)) {
    return { genre: 'guofeng', label: '国风民乐' };
  }
  if (/jazz|blues|lounge|chill|soul|爵士|蓝调/.test(combined)) {
    return { genre: 'jazz', label: '都市爵士' };
  }
  if (/indie|acoustic|folk|rock|民谣|独立|摇滚/.test(combined)) {
    return { genre: 'indie', label: '民谣独立' };
  }
  if (/classic|oldies|retro|80s|90s|怀旧|经典|老歌/.test(combined)) {
    return { genre: 'classic', label: '怀旧金曲' };
  }
  return { genre: 'pop', label: '华语流行' };
}

function extractFrequency(name: string, tags: string, index: number): { label: string; num: number } {
  const match = `${name} ${tags}`.match(/\b(8[7-9]|9\d|10[0-8])(?:\.(\d))?\b/);
  if (match) {
    const val = parseFloat(match[2] ? `${match[1]}.${match[2]}` : `${match[1]}.0`);
    if (val >= 87.5 && val <= 108.0) {
      return { label: `FM ${val.toFixed(1)}`, num: val };
    }
  }
  const pseudo = Number((88.1 + ((index * 1.3) % 19.4)).toFixed(1));
  return { label: `FM ${pseudo.toFixed(1)}`, num: pseudo };
}

function isMusicRelevant(raw: RadioBrowserRaw): boolean {
  const text = `${raw.name} ${raw.tags}`.toLowerCase();
  if (/catholic|christian|religious|bible|gospel|quran|islamic|talk only|stock|traffic/.test(text)) {
    return false;
  }
  if (!raw.url_resolved && !raw.url) {
    return false;
  }
  return /music|pop|hits|jazz|rock|indie|oldies|classic|fm|radio|音乐|电台|广播|金曲|流行|民谣|之声|电台|廣播|電台/.test(text) || raw.votes >= 5;
}

async function fetchLiveStations(): Promise<RadioStation[]> {
  const now = Date.now();
  if (now - cache.fetchedAt < CACHE_TTL_MS && cache.stations.length > CURATED_STATIONS.length) {
    return cache.stations;
  }

  const countryCodes = ['CN', 'TW', 'HK', 'MO', 'SG'];
  const hosts = ['https://de1.api.radio-browser.info', 'https://nl1.api.radio-browser.info'];

  let liveItems: RadioStation[] = [];
  const seenUrls = new Set(CURATED_STATIONS.map((s) => s.streamUrl.replace(/^https?:\/\//, '').toLowerCase()));
  const seenNames = new Set(CURATED_STATIONS.map((s) => s.name.trim().toLowerCase()));

  for (const host of hosts) {
    try {
      const results = await Promise.all(
        countryCodes.map(async (cc) => {
          const controller = new AbortController();
          const timer = setTimeout(() => controller.abort(), 5000);
          try {
            const url = `${host}/json/stations/search?countrycode=${cc}&limit=25&order=votes&reverse=true&hidebroken=true`;
            const res = await fetch(url, {
              signal: controller.signal,
              headers: { 'User-Agent': 'SoundIsleFM/1.0' },
            });
            if (!res.ok) return [] as RadioBrowserRaw[];
            return (await res.json()) as RadioBrowserRaw[];
          } finally {
            clearTimeout(timer);
          }
        })
      );

      let idx = 0;
      for (const batch of results) {
        for (const raw of batch) {
          if (!isMusicRelevant(raw)) continue;
          const streamUrl = (raw.url_resolved || raw.url || '').trim();
          if (!streamUrl.startsWith('http://') && !streamUrl.startsWith('https://')) continue;

          const normUrl = streamUrl.replace(/^https?:\/\//, '').toLowerCase();
          const cleanName = raw.name.trim().replace(/\s+/g, ' ');
          if (!cleanName || seenUrls.has(normUrl) || seenNames.has(cleanName.toLowerCase())) continue;

          seenUrls.add(normUrl);
          seenNames.add(cleanName.toLowerCase());

          const regionInfo = REGION_MAP[raw.countrycode] || REGION_MAP.CN;
          const genreInfo = classifyGenre(cleanName, raw.tags || '');
          const freq = extractFrequency(cleanName, raw.tags || '', idx++);
          const isHls = raw.hls === 1 || streamUrl.includes('.m3u8');
          const requiresProxy = streamUrl.startsWith('http://');
          const city = raw.state && raw.state.length < 18 ? raw.state : regionInfo.defaultCity;

          liveItems.push({
            id: `rb-${raw.stationuuid.slice(0, 12)}`,
            name: cleanName,
            subtitle: `${regionInfo.label}实时在线音乐广播`,
            frequency: freq.label,
            frequencyNum: freq.num,
            region: regionInfo.region,
            regionLabel: regionInfo.label,
            city,
            genre: genreInfo.genre,
            genreLabel: genreInfo.label,
            language: raw.language || (raw.countrycode === 'HK' || raw.countrycode === 'MO' ? '粤语 / 华语' : '华语'),
            streamUrl,
            isHls,
            requiresProxy,
            codec: raw.codec && raw.codec !== 'UNKNOWN' ? raw.codec : isHls ? 'AAC' : 'MP3',
            bitrate: raw.bitrate > 0 ? raw.bitrate : 128,
            description: `来自${city}的实时网络调频广播电台，支持在线流媒体即时收听与频段切换。`,
            currentProgram: `${genreInfo.label} · 24小时直播信号`,
            schedule: [
              { time: '06:00 - 12:00', title: '早间城市音乐广播', host: '直播主持' },
              { time: '12:00 - 18:00', title: '午后好歌不间断', host: '音乐编辑' },
              { time: '18:00 - 00:00', title: '晚间调频精选夜', host: '值班DJ' },
            ],
            source: 'live',
          });
        }
      }
      if (liveItems.length > 0) break;
    } catch {
      // Try next Radio Browser mirror
    }
  }

  const merged = [...CURATED_STATIONS, ...liveItems.slice(0, 36)];
  cache = {
    stations: merged,
    fetchedAt: now,
  };
  return merged;
}

function isSafePublicUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
    const host = parsed.hostname.toLowerCase();
    if (
      host === 'localhost' ||
      host === '127.0.0.1' ||
      host === '::1' ||
      host === '0.0.0.0' ||
      host.startsWith('10.') ||
      host.startsWith('192.168.') ||
      host.startsWith('169.254.') ||
      /^172\.(1[6-9]|2\d|3[0-1])\./.test(host) ||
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

async function createServer() {
  const app = express();
  app.use(express.json({ limit: '64kb' }));

  // Pre-warm station directory in background
  fetchLiveStations().catch(() => {});

  app.post('/api/webdav/connect', handleWebDavConnect);
  app.post('/api/webdav/list', handleWebDavList);
  app.post('/api/webdav/disconnect', handleWebDavDisconnect);
  app.get('/api/webdav/stream', handleWebDavStream);

  app.get('/api/stations', async (_req, res) => {
    try {
      const stations = await fetchLiveStations();
      res.json({ stations, updatedAt: cache.fetchedAt || Date.now() });
    } catch {
      res.json({ stations: CURATED_STATIONS, updatedAt: Date.now() });
    }
  });

  app.get('/api/stream', async (req, res) => {
    const stationId = typeof req.query.id === 'string' ? req.query.id : '';
    const useFallback = req.query.fallback === '1';

    const stations = cache.stations.length > 0 ? cache.stations : CURATED_STATIONS;
    const station = stations.find((s) => s.id === stationId);

    if (!station) {
      res.status(404).json({ error: 'Station not found' });
      return;
    }

    const targetUrl = useFallback && station.fallbackUrl ? station.fallbackUrl : station.streamUrl;
    if (!isSafePublicUrl(targetUrl)) {
      res.status(400).json({ error: 'Invalid stream URL' });
      return;
    }

    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 12000);

    req.on('close', () => {
      clearTimeout(connectTimer);
      controller.abort();
    });

    try {
      const upstream = await fetch(targetUrl, {
        signal: controller.signal,
        redirect: 'follow',
        headers: {
          'User-Agent': 'Mozilla/5.0 (compatible; SoundIsleFM/1.0)',
          Accept: '*/*',
        },
      });

      clearTimeout(connectTimer);

      if (!upstream.ok || !upstream.body) {
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'audio/mpeg';
      res.setHeader('Content-Type', contentType);
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('Access-Control-Allow-Origin', '*');

      const nodeStream = Readable.fromWeb(upstream.body as unknown as import('stream/web').ReadableStream);
      nodeStream.on('error', () => {
        if (!res.headersSent) res.status(502).end();
        else res.end();
      });
      nodeStream.pipe(res);
    } catch {
      clearTimeout(connectTimer);
      if (!res.headersSent) {
        res.status(504).json({ error: 'Stream connection timed out or unavailable' });
      }
    }
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`SoundIsle FM server running on http://0.0.0.0:${PORT}`);
  });
}

createServer();
