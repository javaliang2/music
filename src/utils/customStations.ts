import type { GenreCategory, RadioStation } from '../types/radio.ts';

const CUSTOM_RADIO_STATIONS_KEY = 'xinghaifm_custom_radio_stations_v1';

const GENRE_LABELS: Record<Exclude<GenreCategory, 'all'>, string> = {
  pop: '华语流行',
  cantopop: '粤语金曲',
  classic: '怀旧金曲',
  indie: '民谣独立',
  jazz: '都市爵士',
  guofeng: '国风民乐',
  news: '新闻资讯',
};

export function normalizeRadioStreamUrl(rawUrl: string): string | null {
  const trimmed = rawUrl.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      return null;
    }
    return parsed.toString();
  } catch {
    return null;
  }
}

function stableHash(input: string): string {
  let hash = 2166136261;
  for (let i = 0; i < input.length; i += 1) {
    hash ^= input.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  return (hash >>> 0).toString(36);
}

function inferFrequencyMeta(rawFreq?: string): { frequency: string; frequencyNum: number } {
  const cleaned = (rawFreq || '').trim();
  if (!cleaned) {
    return { frequency: '自定义', frequencyNum: 98.0 };
  }
  const numMatch = cleaned.match(/(\d+(?:\.\d+)?)/);
  const parsed = numMatch ? parseFloat(numMatch[1]) : NaN;
  const clamped = Number.isFinite(parsed) ? Math.min(108.0, Math.max(87.5, parsed)) : 98.0;
  const display = Number.isFinite(parsed) && !/[a-zA-Z\u4e00-\u9fff]/.test(cleaned)
    ? `FM ${parsed}`
    : cleaned.slice(0, 16);
  return { frequency: display, frequencyNum: clamped };
}

function inferCodecFromUrl(url: string): { codec: string; isHls: boolean } {
  const lower = url.toLowerCase();
  if (lower.includes('.m3u8')) return { codec: 'HLS', isHls: true };
  if (lower.includes('.aac') || lower.includes('aac')) return { codec: 'AAC', isHls: false };
  if (lower.includes('.flac')) return { codec: 'FLAC', isHls: false };
  if (lower.includes('.ogg') || lower.includes('.opus')) return { codec: 'OGG', isHls: false };
  return { codec: 'MP3', isHls: false };
}

export function buildCustomRadioStation(input: {
  name?: string;
  streamUrl: string;
  frequency?: string;
  city?: string;
  genre?: Exclude<GenreCategory, 'all'>;
}): RadioStation | null {
  const normalizedUrl = normalizeRadioStreamUrl(input.streamUrl);
  if (!normalizedUrl) return null;

  let host = '网络电台';
  try {
    host = new URL(normalizedUrl).hostname || host;
  } catch {
    host = '网络电台';
  }

  const cleanName = (input.name || '').trim().slice(0, 48) || host;
  const cleanCity = (input.city || '').trim().slice(0, 24) || '自定义源';
  const genre: Exclude<GenreCategory, 'all'> =
    input.genre && input.genre in GENRE_LABELS ? input.genre : 'pop';
  const genreLabel = GENRE_LABELS[genre];
  const { frequency, frequencyNum } = inferFrequencyMeta(input.frequency);
  const { codec, isHls } = inferCodecFromUrl(normalizedUrl);

  return {
    id: `custom-radio-${stableHash(normalizedUrl)}`,
    name: cleanName,
    subtitle: `用户自定义音频流 · ${host}`,
    frequency,
    frequencyNum,
    region: 'custom',
    regionLabel: '自定义',
    city: cleanCity,
    genre,
    genreLabel,
    language: '自选语言',
    streamUrl: normalizedUrl,
    isHls,
    codec,
    bitrate: 128,
    description: `由您手动添加的个人广播流地址：${normalizedUrl}`,
    currentProgram: '自定义广播直播流',
    artworkKey: 'studio',
    schedule: [
      {
        time: '全天 24 小时',
        title: '个人自定义广播流',
        host: cleanName,
      },
    ],
    isCustom: true,
    source: 'curated',
  };
}

export function loadCustomRadioStations(): RadioStation[] {
  try {
    const raw = localStorage.getItem(CUSTOM_RADIO_STATIONS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    const seenIds = new Set<string>();
    const results: RadioStation[] = [];
    for (const item of parsed) {
      if (!item || typeof item !== 'object') continue;
      const obj = item as Partial<RadioStation>;
      if (typeof obj.streamUrl !== 'string') continue;
      const rebuilt = buildCustomRadioStation({
        name: typeof obj.name === 'string' ? obj.name : undefined,
        streamUrl: obj.streamUrl,
        frequency: typeof obj.frequency === 'string' ? obj.frequency : undefined,
        city: typeof obj.city === 'string' ? obj.city : undefined,
        genre:
          typeof obj.genre === 'string' && obj.genre in GENRE_LABELS
            ? (obj.genre as Exclude<GenreCategory, 'all'>)
            : 'pop',
      });
      if (!rebuilt) continue;
      const finalId = typeof obj.id === 'string' && obj.id.trim() ? obj.id.trim() : rebuilt.id;
      if (seenIds.has(finalId)) continue;
      seenIds.add(finalId);
      results.push({
        ...rebuilt,
        id: finalId,
      });
    }
    return results;
  } catch {
    return [];
  }
}

export function saveCustomRadioStations(stations: RadioStation[]): void {
  try {
    const compact = stations
      .filter((s) => s.isCustom)
      .map((s) => ({
        id: s.id,
        name: s.name,
        streamUrl: s.streamUrl,
        frequency: s.frequency,
        city: s.city,
        genre: s.genre,
      }));
    localStorage.setItem(CUSTOM_RADIO_STATIONS_KEY, JSON.stringify(compact));
  } catch {
    // Ignore storage quota errors
  }
}
