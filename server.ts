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
} from './server/webdav.ts';
import { CURATED_STATIONS } from './src/data/stationSeeds.ts';
import type { GenreCategory, RadioStation, RegionCode } from './src/types/radio.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || (process.env.NODE_ENV === 'production' ? 8000 : 3000);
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
  CN: { region: 'mainland', label: '中国大陆', defaultCity: '中国' },
  HK: { region: 'hongkong', label: '香港', defaultCity: '香港' },
  TW: { region: 'taiwan', label: '台湾', defaultCity: '台北' },
  MO: { region: 'macau', label: '澳门', defaultCity: '澳门' },
  SG: { region: 'southeast_asia', label: '新马华语', defaultCity: '新加坡' },
  MY: { region: 'southeast_asia', label: '新马华语', defaultCity: '吉隆坡 · 马来西亚' },
  CA: { region: 'americas_oceania', label: '北美澳新', defaultCity: '加拿大' },
  US: { region: 'americas_oceania', label: '北美澳新', defaultCity: '美国' },
  AU: { region: 'americas_oceania', label: '北美澳新', defaultCity: '澳大利亚' },
  NZ: { region: 'americas_oceania', label: '北美澳新', defaultCity: '新西兰' },
};

const CITY_COUNTRY_SUFFIX: Record<string, string> = {
  MY: '马来西亚',
  CA: '加拿大',
  US: '美国',
  AU: '澳洲',
  NZ: '新西兰',
};

function classifyGenre(name: string, tags: string): { genre: Exclude<GenreCategory, 'all'>; label: string } {
  const combined = `${name} ${tags}`.toLowerCase();
  if (/cantopop|cantonese|粤语|粵語|香港|港乐|港樂/.test(combined)) {
    return { genre: 'cantopop', label: '粤语金曲' };
  }
  if (/guzheng|guqin|traditional|民乐|民樂|国风|國風|丝竹|絲竹|古琴|戏曲|戲曲|chinese music world/.test(combined)) {
    return { genre: 'guofeng', label: '国风民乐' };
  }
  if (/classical|jazz|blues|lounge|chill|soul|爵士|蓝调|古典/.test(combined)) {
    return { genre: 'jazz', label: '都市爵士' };
  }
  if (/indie|acoustic|folk|rock|民谣|民謠|独立|獨立|摇滚/.test(combined)) {
    return { genre: 'indie', label: '民谣独立' };
  }
  if (/classic|oldies|retro|80s|90s|怀旧|懷舊|经典|經典|老歌|melody/.test(combined)) {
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

function isChineseStationCandidate(raw: RadioBrowserRaw): boolean {
  const text = `${raw.name} ${raw.language} ${raw.tags}`.toLowerCase();
  const hasCjk = /[\u4e00-\u9fff]/.test(raw.name);
  const coreChineseRegion = raw.countrycode === 'CN' || raw.countrycode === 'HK' || raw.countrycode === 'TW' || raw.countrycode === 'MO';

  if (coreChineseRegion) {
    return true;
  }

  if (raw.countrycode === 'SG') {
    return (
      hasCjk ||
      /chinese|mandarin|cantonese|yes\s*933|love\s*972|ufm|963|883|958|hao|jia|mandopop|cantopop/.test(text)
    );
  }

  if (raw.countrycode === 'MY') {
    return (
      hasCjk ||
      /chinese|mandarin|cantonese|988|melody|my\s*fm|ai\s*fm|eight|goxuan|cityplus|afo.*chinese|red\s*fm|mandopop|cantopop/.test(text)
    );
  }

  return (
    hasCjk ||
    /chinese|mandarin|cantonese|mandopop|cantopop|cpop|c-pop|fairchild|popasia/.test(text)
  );
}

function isMusicRelevant(raw: RadioBrowserRaw): boolean {
  const text = `${raw.name} ${raw.tags} ${raw.language}`.toLowerCase();
  if (
    /catholic|christian|religious|bible|gospel|quran|islamic|talk only|stock|traffic|police|警察|治安交通|少儿|儿童|storytelling|恐怖|sound of hope|希望之声|supreme master|radio maria|universal health|gachi|美国之音|voa/.test(
      text
    )
  ) {
    return false;
  }
  if (!raw.url_resolved && !raw.url) {
    return false;
  }
  if (!isChineseStationCandidate(raw)) {
    return false;
  }
  return (
    /music|pop|hits|jazz|rock|indie|oldies|classic|fm|radio|mandopop|cantopop|cpop|音乐|音樂|电台|電台|广播|廣播|金曲|流行|民谣|之声|之聲|精选|精選/.test(
      text
    ) || raw.votes >= 5
  );
}

function scoreStreamQuality(raw: RadioBrowserRaw): number {
  const codec = (raw.codec || '').toUpperCase();
  const bitrate = raw.bitrate > 0 ? Math.min(raw.bitrate, 512) : 64;
  let codecBonus = 0;
  if (codec.includes('FLAC')) codecBonus = 120;
  else if (codec.includes('AAC')) codecBonus = 36;
  else if (codec.includes('OGG') || codec.includes('OPUS')) codecBonus = 28;
  else if (codec.includes('MP3')) codecBonus = 12;

  const streamUrl = (raw.url_resolved || raw.url || '').trim();
  const httpsBonus = streamUrl.startsWith('https://') ? 8 : 0;
  return bitrate + codecBonus + httpsBonus;
}

async function fetchLiveStations(): Promise<RadioStation[]> {
  const now = Date.now();
  if (now - cache.fetchedAt < CACHE_TTL_MS && cache.stations.length > CURATED_STATIONS.length) {
    return cache.stations;
  }

  const queries = [
    'countrycode=CN&limit=28&order=votes&reverse=true&hidebroken=true',
    'countrycode=TW&limit=25&order=votes&reverse=true&hidebroken=true',
    'countrycode=HK&limit=20&order=votes&reverse=true&hidebroken=true',
    'countrycode=MO&limit=10&order=votes&reverse=true&hidebroken=true',
    'countrycode=SG&limit=20&order=votes&reverse=true&hidebroken=true',
    'countrycode=MY&limit=40&order=votes&reverse=true&hidebroken=true',
    'countrycode=CA&language=chinese&limit=20&order=votes&reverse=true&hidebroken=true',
    'countrycode=CA&language=cantonese&limit=15&order=votes&reverse=true&hidebroken=true',
    'countrycode=US&language=chinese&limit=20&order=votes&reverse=true&hidebroken=true',
    'countrycode=US&language=cantonese&limit=15&order=votes&reverse=true&hidebroken=true',
    'countrycode=AU&language=chinese&limit=20&order=votes&reverse=true&hidebroken=true',
    'countrycode=NZ&language=chinese&limit=10&order=votes&reverse=true&hidebroken=true',
    'tag=mandopop&limit=30&order=votes&reverse=true&hidebroken=true',
    'tag=cantopop&limit=25&order=votes&reverse=true&hidebroken=true',
    'tag=cpop&limit=25&order=votes&reverse=true&hidebroken=true',
  ];
  const hosts = ['https://de1.api.radio-browser.info', 'https://nl1.api.radio-browser.info'];

  const curatedUrls = new Set(
    CURATED_STATIONS.flatMap((s) =>
      [s.streamUrl, s.fallbackUrl].filter((u): u is string => Boolean(u)).map((u) => u.replace(/^https?:\/\//, '').toLowerCase())
    )
  );
  const curatedNames = new Set(CURATED_STATIONS.map((s) => s.name.trim().toLowerCase()));

  const candidatesByName = new Map<string, RadioBrowserRaw[]>();
  const seenUrls = new Set<string>(curatedUrls);

  for (const host of hosts) {
    try {
      const results = await Promise.all(
        queries.map(async (qs) => {
          const controller = new AbortController();
          const timer = setTimeout(() => controller.abort(), 5000);
          try {
            const url = `${host}/json/stations/search?${qs}`;
            const res = await fetch(url, {
              signal: controller.signal,
              headers: { 'User-Agent': 'XinghaiFM/1.0' },
            });
            if (!res.ok) return [] as RadioBrowserRaw[];
            return (await res.json()) as RadioBrowserRaw[];
          } catch {
            return [] as RadioBrowserRaw[];
          } finally {
            clearTimeout(timer);
          }
        })
      );

      let foundAny = false;
      for (const batch of results) {
        for (const raw of batch) {
          if (!isMusicRelevant(raw)) continue;
          const streamUrl = (raw.url_resolved || raw.url || '').trim();
          if (!streamUrl.startsWith('http://') && !streamUrl.startsWith('https://')) continue;

          const normUrl = streamUrl.replace(/^https?:\/\//, '').toLowerCase();
          const cleanName = raw.name.trim().replace(/\s+/g, ' ');
          const nameKey = cleanName.toLowerCase();
          if (!cleanName || curatedNames.has(nameKey) || seenUrls.has(normUrl)) continue;

          seenUrls.add(normUrl);
          foundAny = true;
          const group = candidatesByName.get(nameKey);
          if (group) {
            group.push(raw);
          } else {
            candidatesByName.set(nameKey, [raw]);
          }
        }
      }
      if (foundAny) break;
    } catch {
      // Try next Radio Browser mirror
    }
  }

  const scoredLive: { station: RadioStation; rank: number }[] = [];
  let idx = 0;

  for (const group of candidatesByName.values()) {
    group.sort((a, b) => scoreStreamQuality(b) - scoreStreamQuality(a));
    const primary = group[0];
    const secondary = group.length > 1 ? group[group.length - 1] : undefined;

    const cleanName = primary.name.trim().replace(/\s+/g, ' ');
    const streamUrl = (primary.url_resolved || primary.url || '').trim();
    const regionInfo = REGION_MAP[primary.countrycode] || {
      region: 'global_net' as const,
      label: '全球网络',
      defaultCity: '全球华语网络',
    };
    const genreInfo = classifyGenre(cleanName, primary.tags || '');
    const freq = extractFrequency(cleanName, primary.tags || '', idx++);
    const isHls = primary.hls === 1 || streamUrl.includes('.m3u8');
    const requiresProxy = streamUrl.startsWith('http://');
    const rawCity =
      primary.state && primary.state.trim().length > 0 && primary.state.trim().length < 18
        ? primary.state.trim()
        : '';
    const countrySuffix = CITY_COUNTRY_SUFFIX[primary.countrycode];
    const city = rawCity
      ? countrySuffix && !rawCity.includes(countrySuffix)
        ? `${rawCity} · ${countrySuffix}`
        : rawCity
      : regionInfo.defaultCity;

    const displayLang =
      primary.language && primary.language.trim()
        ? primary.language
            .split(',')
            .slice(0, 2)
            .map((l) => l.trim())
            .map((l) =>
              l === 'chinese' || l === 'mandarin'
                ? '华语'
                : l === 'cantonese'
                  ? '粤语'
                  : l === 'hokkien'
                    ? '闽南语'
                    : l === 'english'
                      ? '英语'
                      : l
            )
            .join(' / ')
        : primary.countrycode === 'HK' || primary.countrycode === 'MO'
          ? '粤语 / 华语'
          : '华语';

    const secondaryUrl = secondary ? (secondary.url_resolved || secondary.url || '').trim() : undefined;
    const secondaryIsHls = secondary ? secondary.hls === 1 || Boolean(secondaryUrl?.includes('.m3u8')) : undefined;
    const secondaryCodec = secondary
      ? secondary.codec && secondary.codec !== 'UNKNOWN'
        ? secondary.codec
        : secondaryIsHls
          ? 'AAC'
          : 'MP3'
      : undefined;
    const secondaryBitrate = secondary ? (secondary.bitrate > 0 ? secondary.bitrate : 64) : undefined;

    const station: RadioStation = {
      id: `rb-${primary.stationuuid.slice(0, 12)}`,
      name: cleanName,
      subtitle: `${regionInfo.label}实时在线音乐广播`,
      frequency: freq.label,
      frequencyNum: freq.num,
      region: regionInfo.region,
      regionLabel: regionInfo.label,
      city,
      genre: genreInfo.genre,
      genreLabel: genreInfo.label,
      language: displayLang,
      streamUrl,
      fallbackUrl: secondaryUrl && secondaryUrl !== streamUrl ? secondaryUrl : undefined,
      fallbackCodec: secondaryUrl && secondaryUrl !== streamUrl ? secondaryCodec : undefined,
      fallbackBitrate: secondaryUrl && secondaryUrl !== streamUrl ? secondaryBitrate : undefined,
      fallbackIsHls: secondaryUrl && secondaryUrl !== streamUrl ? secondaryIsHls : undefined,
      isHls,
      requiresProxy,
      codec: primary.codec && primary.codec !== 'UNKNOWN' ? primary.codec : isHls ? 'AAC' : 'MP3',
      bitrate: primary.bitrate > 0 ? primary.bitrate : 128,
      description: `来自${city}的实时在线华语音乐广播，支持跨终端即时调频收听。`,
      currentProgram: `${genreInfo.label} · 24小时直播信号`,
      schedule: [
        { time: '06:00 - 12:00', title: '早间城市音乐广播', host: '直播主持' },
        { time: '12:00 - 18:00', title: '午后好歌不间断', host: '音乐编辑' },
        { time: '18:00 - 00:00', title: '晚间调频精选夜', host: '值班DJ' },
      ],
      source: 'live',
    };

    const rank = scoreStreamQuality(primary) + Math.min(80, (primary.votes || 0) * 0.5);
    scoredLive.push({ station, rank });
  }

  scoredLive.sort((a, b) => b.rank - a.rank);
  const liveItems = scoredLive.slice(0, 64).map((item) => item.station);

  const merged = [...CURATED_STATIONS, ...liveItems];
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

  app.get('/api/health', (_req, res) => {
    res.json({ ok: true });
  });

  app.post('/api/webdav/connect', handleWebDavConnect);
  app.post('/api/webdav/list', handleWebDavList);
  app.post('/api/webdav/disconnect', handleWebDavDisconnect);
  app.head('/api/webdav/stream', handleWebDavStream);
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
          'User-Agent': 'Mozilla/5.0 (compatible; XinghaiFM/1.0)',
          Accept: '*/*',
          Connection: 'keep-alive',
        },
      });

      clearTimeout(connectTimer);

      if (upstream.url && !isSafePublicUrl(upstream.url)) {
        res.status(403).json({ error: 'Blocked unsafe stream redirect target' });
        return;
      }

      if (!upstream.ok || !upstream.body) {
        res.status(502).json({ error: `Upstream returned ${upstream.status}` });
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'audio/mpeg';
      res.socket?.setKeepAlive(true, 15000);
      res.setHeader('Content-Type', contentType);
      res.setHeader('Cache-Control', 'no-cache, no-store');
      res.setHeader('X-Accel-Buffering', 'no');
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

  const httpServer = http.createServer(app);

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
