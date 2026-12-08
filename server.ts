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
import type { GenreCategory, RadioStation, RegionCode } from './src/types/radio.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || (process.env.NODE_ENV === 'production' ? 8000 : 3000);
const CACHE_TTL_MS = 20 * 60 * 1000;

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
const PRIMARY_SERVER_ORIGIN = normalizeHttpOrigin(process.env.PRIMARY_SERVER_ORIGIN);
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

let inFlightStationsFetch: Promise<RadioStation[]> | null = null;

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
      /chinese|mandarin|cantonese|mandopop|cantopop|\b(yes\s*933|love\s*972|ufm\s*100\.?3?|96\.?3|88\.?3|95\.?8|hao\s*963|883\s*jia)\b/.test(
        text
      )
    );
  }

  if (raw.countrycode === 'MY') {
    return (
      hasCjk ||
      /chinese|mandarin|cantonese|mandopop|cantopop|eight无限|\b(988|melody|my\s*fm|ai\s*fm|eight\s*fm|goxuan|cityplus|afo.*chinese|red\s*fm)\b/.test(
        text
      )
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

  if (inFlightStationsFetch) {
    return inFlightStationsFetch;
  }

  inFlightStationsFetch = (async () => {
    const refreshStart = Date.now();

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

  const extractCanonicalKeys = (name: string, ...urls: (string | undefined)[]): string[] => {
    const keys: string[] = [];
    const n = name.trim().toLowerCase();
    const compact = n.replace(/[\s·\-_.·()[\]]+/g, '');

    if (/yes\s*933|yes\s*fm\s*933/.test(n) || compact.includes('yes933')) keys.push('brand:sg-yes933');
    if (/love\s*972|love97\.?2/.test(n) || compact.includes('love972')) keys.push('brand:sg-love972');
    if (/ufm\s*100\.?3|ufm1003/.test(n) || compact.includes('ufm1003')) keys.push('brand:sg-ufm1003');
    if (/88\.?3\s*jia|883jia/.test(n)) {
      if (/cantopop|粤语|粵語/.test(n)) keys.push('brand:sg-883jia-cantopop');
      else keys.push('brand:sg-883jia');
    }
    if (/96\.?3\s*好|hao\s*963|sph\s*963/.test(n) || compact.includes('963好fm')) keys.push('brand:sg-hao963');
    if (/capital\s*95\.?8|城市频道\s*958/.test(n) || compact.includes('capital958')) keys.push('brand:sg-capital958');
    if (/\b988\b/.test(n) && (n.includes('fm') || n.includes('友声') || n.includes('马来'))) keys.push('brand:my-988');
    if (/\bmy\s*fm\b/.test(n) || compact.includes('myfm')) keys.push('brand:my-myfm');
    if (/\bmelody\b/.test(n) && !n.includes('brother bjorn')) keys.push('brand:my-melody');
    if (/\bai\s*fm\b|爱\s*fm/.test(n) || compact.includes('aifm')) keys.push('brand:my-aifm');
    if (/eight\s*无限|eight\s*fm/.test(n)) keys.push('brand:my-eightfm');
    if (/goxuan/.test(compact)) keys.push('brand:my-goxuan');
    if (/cityplus/.test(compact)) keys.push('brand:my-cityplus');
    if (/aforadio.*chinese|aforadio.*中文/.test(compact)) keys.push('brand:my-afo');
    if (/正声|正聲/.test(n) && /104/.test(n)) keys.push('brand:tw-chengsheng104');

    for (const rawUrl of urls) {
      if (!rawUrl) continue;
      try {
        const parsed = new URL(rawUrl);
        const host = parsed.hostname.toLowerCase();
        const path = parsed.pathname.toLowerCase();
        if (host.includes('streamtheworld.com')) {
          const callSign = path
            .split('/')
            .pop()
            ?.replace(/\.(aac|mp3|m3u8)$/i, '')
            .replace(/(_prem|_sc|aac|fm)$/gi, '')
            .replace(/(_prem|_sc|aac|fm)$/gi, '');
          if (callSign) keys.push(`stw:${callSign}`);
        } else if (host.includes('rcs.revma.com')) {
          const slug = path.split('/').filter(Boolean)[0];
          if (slug) keys.push(`revma:${slug}`);
        }
      } catch {
        // Ignore malformed URLs
      }
    }
    return keys;
  };

  const curatedUrls = new Set(
    CURATED_STATIONS.flatMap((s) =>
      [s.streamUrl, s.fallbackUrl].filter((u): u is string => Boolean(u)).map((u) => u.replace(/^https?:\/\//, '').toLowerCase())
    )
  );
  const curatedNames = new Set(CURATED_STATIONS.map((s) => s.name.trim().toLowerCase()));
  const curatedCanonicalKeys = new Set(
    CURATED_STATIONS.flatMap((s) => extractCanonicalKeys(s.name, s.streamUrl, s.fallbackUrl))
  );

  const candidatesByName = new Map<string, RadioBrowserRaw[]>();
  const seenUrls = new Set<string>(curatedUrls);
  const seenCanonicalKeys = new Set<string>(curatedCanonicalKeys);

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
          const canonicalKeys = extractCanonicalKeys(cleanName, streamUrl);
          if (
            !cleanName ||
            curatedNames.has(nameKey) ||
            seenUrls.has(normUrl) ||
            canonicalKeys.some((k) => curatedCanonicalKeys.has(k))
          ) {
            continue;
          }

          seenUrls.add(normUrl);
          const groupKey = canonicalKeys.find((k) => seenCanonicalKeys.has(k)) || canonicalKeys[0] || nameKey;
          for (const k of canonicalKeys) {
            seenCanonicalKeys.add(k);
          }
          foundAny = true;
          const group = candidatesByName.get(groupKey);
          if (group) {
            group.push(raw);
          } else {
            candidatesByName.set(groupKey, [raw]);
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
  let liveItems = scoredLive.slice(0, 64).map((item) => item.station);

  // If this server runs as a CN relay where radio-browser.info may be unreachable,
  // optionally fall back to syncing the station catalog from PRIMARY_SERVER_ORIGIN.
  if (
    liveItems.length === 0 &&
    PRIMARY_SERVER_ORIGIN &&
    isSafePublicUrl(PRIMARY_SERVER_ORIGIN)
  ) {
    const syncController = new AbortController();
    const syncTimer = setTimeout(() => syncController.abort(), 6000);
    try {
      await validateSafeRemoteUrl(PRIMARY_SERVER_ORIGIN, '主站同步源');
      const syncRes = await fetch(`${PRIMARY_SERVER_ORIGIN}/api/stations`, {
        signal: syncController.signal,
        redirect: 'error',
        headers: { 'User-Agent': 'XinghaiFM-Relay/1.0' },
      });
      if (syncRes.ok) {
        const payload = (await syncRes.json()) as { stations?: unknown };
        if (Array.isArray(payload.stations)) {
          liveItems = payload.stations
            .filter((item): item is RadioStation => {
              if (!item || typeof item !== 'object') return false;
              const s = item as Partial<RadioStation>;
              if (
                typeof s.id !== 'string' ||
                typeof s.name !== 'string' ||
                typeof s.streamUrl !== 'string' ||
                s.source !== 'live'
              ) {
                return false;
              }
              if (!isSafePublicUrl(s.streamUrl)) return false;
              if (s.fallbackUrl && !isSafePublicUrl(s.fallbackUrl)) return false;
              return true;
            })
            .slice(0, 64);
        }
      }
    } catch {
      // Keep curated stations fallback if primary sync fails
    } finally {
      clearTimeout(syncTimer);
    }
  }

    const merged = [...CURATED_STATIONS, ...liveItems];
    cache = {
      stations: merged,
      fetchedAt: refreshStart,
    };
    return merged;
  })().finally(() => {
    inFlightStationsFetch = null;
  });

  return inFlightStationsFetch;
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

  // Pre-warm station directory in background
  fetchLiveStations().catch(() => {});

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

  app.get('/api/stations', async (req, res) => {
    applyPublicRelayCors(req, res);
    const routing = {
      cnProxyOrigin: CN_STREAM_PROXY_ORIGIN,
      nodeRegion: NODE_REGION,
    };
    try {
      const stations = await fetchLiveStations();
      res.json({ stations, updatedAt: cache.fetchedAt || Date.now(), routing });
    } catch {
      res.json({ stations: CURATED_STATIONS, updatedAt: Date.now(), routing });
    }
  });

  app.options('/api/stream', (req, res) => {
    applyPublicRelayCors(req, res);
    res.status(204).end();
  });

  const handleRadioStreamProxy = async (req: express.Request, res: express.Response) => {
    applyPublicRelayCors(req, res);
    const stationId = typeof req.query.id === 'string' ? req.query.id : '';
    const useFallback = req.query.fallback === '1';

    let stations = cache.stations.length > 0 ? cache.stations : CURATED_STATIONS;
    let station = stations.find((s) => s.id === stationId);

    if (!station && stationId) {
      stations = await fetchLiveStations().catch(() => stations);
      station = stations.find((s) => s.id === stationId);
    }

    if (!station) {
      res.status(404).json({ error: 'Station not found' });
      return;
    }

    const targetUrl = useFallback && station.fallbackUrl ? station.fallbackUrl : station.streamUrl;
    const isHead = req.method === 'HEAD';
    const controller = new AbortController();
    const connectTimer = setTimeout(() => controller.abort(), 18000);
    let nodeStream: Readable | null = null;

    res.on('close', () => {
      if (!res.writableEnded) {
        clearTimeout(connectTimer);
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

    let stations = cache.stations.length > 0 ? cache.stations : CURATED_STATIONS;
    let station = stations.find((s) => s.id === stationId);

    if (!station && stationId) {
      stations = await fetchLiveStations().catch(() => stations);
      station = stations.find((s) => s.id === stationId);
    }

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

      clearTimeout(connectTimer);

      if (!upstream.ok || (!isHead && !upstream.body)) {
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
