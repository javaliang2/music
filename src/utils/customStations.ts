import type { GenreCategory, RadioM3uSubscription, RadioStation } from '../types/radio.ts';

const CUSTOM_RADIO_STATIONS_KEY = 'xinghaifm_custom_radio_stations_v1';
const RADIO_SUBSCRIPTIONS_KEY = 'xinghaifm_radio_subs_v1';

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

export function subscriptionIdForRadioUrl(rawUrl: string): string {
  const normalized = normalizeRadioStreamUrl(rawUrl) || rawUrl.trim();
  return `radio-sub-${stableHash(normalized)}`;
}

export function defaultRadioSubscriptionName(rawUrl: string): string {
  try {
    const u = new URL(rawUrl.trim());
    const lastSeg = (u.pathname.split('/').filter(Boolean).pop() || '').replace(
      /\.(m3u8|m3u|txt)$/i,
      ''
    );
    return (lastSeg || u.hostname || 'M3U 订阅源').slice(0, 40);
  } catch {
    return 'M3U 订阅源';
  }
}

function inferFrequencyMeta(rawFreq?: string): { frequency: string; frequencyNum: number } {
  const cleaned = (rawFreq || '').trim();
  if (!cleaned) {
    return { frequency: '自定义', frequencyNum: 98.0 };
  }
  const numMatch = cleaned.match(/(\d+(?:\.\d+)?)/);
  const parsed = numMatch ? parseFloat(numMatch[1]) : NaN;
  const clamped = Number.isFinite(parsed) ? Math.min(108.0, Math.max(87.5, parsed)) : 98.0;
  const display =
    Number.isFinite(parsed) && !/[a-zA-Z\u4e00-\u9fff]/.test(cleaned)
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

function inferGenreFromHint(
  hint: string,
  fallback: Exclude<GenreCategory, 'all'> = 'pop'
): Exclude<GenreCategory, 'all'> {
  const lower = hint.toLowerCase();
  if (/新闻|资讯|财经|交通|经济|时政|news|talk|bbc|rfi|voa/.test(lower)) return 'news';
  if (/粤语|广东|香港|澳门|港台|canto/.test(lower)) return 'cantopop';
  if (/爵士|jazz|blues|lounge/.test(lower)) return 'jazz';
  if (/民谣|独立|indie|folk|rock|kexp/.test(lower)) return 'indie';
  if (/经典|怀旧|老歌|金曲|classic|retro|golden/.test(lower)) return 'classic';
  if (/国风|民乐|戏曲|古风|丝竹|chinese/.test(lower)) return 'guofeng';
  return fallback;
}

export function buildCustomRadioStation(input: {
  id?: string;
  name?: string;
  streamUrl: string;
  frequency?: string;
  city?: string;
  genre?: Exclude<GenreCategory, 'all'>;
  subtitle?: string;
  description?: string;
  subscriptionId?: string;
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
  const subId = input.subscriptionId?.trim() || undefined;
  const computedId = subId
    ? `custom-radio-${stableHash(`${subId}\n${cleanName}\n${normalizedUrl}`)}`
    : `custom-radio-${stableHash(normalizedUrl)}`;

  return {
    id: input.id?.trim() || computedId,
    name: cleanName,
    subtitle: input.subtitle?.trim() || `用户自定义音频流 · ${host}`,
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
    description: input.description?.trim() || `由您手动添加的个人广播流地址：${normalizedUrl}`,
    currentProgram: subId ? '远程订阅广播流' : '自定义广播直播流',
    artworkKey: 'studio',
    schedule: [
      {
        time: '全天 24 小时',
        title: subId ? '订阅广播直播流' : '个人自定义广播流',
        host: cleanName,
      },
    ],
    isCustom: true,
    ...(subId ? { subscriptionId: subId } : {}),
    source: 'curated',
  };
}

export interface ParseRadioM3uOptions {
  subscriptionId?: string;
  subscriptionName?: string;
  sourceUrl?: string;
  defaultGenre?: Exclude<GenreCategory, 'all'>;
}

export function parseRadioM3uText(
  rawText: string,
  options?: ParseRadioM3uOptions
): RadioStation[] {
  const normalizedText = rawText.replace(/^\uFEFF/, '');
  const subId = options?.subscriptionId;
  const subName = options?.subscriptionName?.trim();
  const defaultGenre = options?.defaultGenre || 'pop';

  // Guard against subscribing directly to an HLS media segment playlist (.ts chunks)
  const isMediaSegmentPlaylist =
    /#EXT-X-TARGETDURATION/i.test(normalizedText) &&
    !/#EXT-X-STREAM-INF/i.test(normalizedText);

  if (isMediaSegmentPlaylist) {
    const validSource = options?.sourceUrl ? normalizeRadioStreamUrl(options.sourceUrl) : null;
    if (!validSource) return [];
    const singleName = (subName || defaultRadioSubscriptionName(validSource)).slice(0, 48);
    const station = buildCustomRadioStation({
      name: singleName,
      streamUrl: validSource,
      city: subName ? subName.slice(0, 24) : '自定义源',
      genre: inferGenreFromHint(singleName, defaultGenre),
      subtitle: subName ? `订阅源 · ${subName}` : '用户导入音频流',
      description: `来自远程订阅「${subName || '自定义'}」的音频直播流：${validSource}`,
      subscriptionId: subId,
    });
    return station ? [station] : [];
  }

  const lines = normalizedText.split(/\r?\n/);
  const result: RadioStation[] = [];
  const seenUrls = new Set<string>();

  let pendingName = '';
  let pendingGroup = '';

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) continue;

    if (line.startsWith('#EXTINF')) {
      const commaIdx = line.indexOf(',');
      const afterComma = commaIdx >= 0 ? line.slice(commaIdx + 1).trim() : '';
      const tvgNameMatch = line.match(/tvg-name="([^"]*)"/i);
      pendingName = afterComma || (tvgNameMatch ? tvgNameMatch[1].trim() : '');
      const groupMatch = line.match(/group-title="([^"]*)"/i);
      pendingGroup = groupMatch ? groupMatch[1].trim() : '';
      continue;
    }

    if (line.startsWith('#')) {
      continue;
    }

    let validUrl = normalizeRadioStreamUrl(line);
    let inlineName = '';

    if (!validUrl) {
      const sepMatch = line.match(/^([^,\t]+)[,\t]+(https?:\/\/\S+)$/i);
      if (sepMatch) {
        const candidateName = sepMatch[1].trim();
        const candidateUrl = normalizeRadioStreamUrl(sepMatch[2]);
        if (candidateUrl && candidateName && !candidateName.includes('://')) {
          inlineName = candidateName;
          validUrl = candidateUrl;
        }
      }
    }

    if (!validUrl) {
      pendingName = '';
      pendingGroup = '';
      continue;
    }

    if (seenUrls.has(validUrl)) {
      pendingName = '';
      pendingGroup = '';
      continue;
    }
    seenUrls.add(validUrl);

    let fallbackName = '自定义电台';
    try {
      const u = new URL(validUrl);
      const lastSeg = u.pathname.split('/').filter(Boolean).pop() || u.hostname;
      fallbackName =
        lastSeg.replace(/\.(m3u8|m3u|mp3|aac|ogg|flac|pls)$/i, '') || u.hostname;
    } catch {
      fallbackName = '自定义电台';
    }

    const finalName = (pendingName || inlineName || fallbackName).slice(0, 48);
    const cityLabel = pendingGroup
      ? pendingGroup.slice(0, 24)
      : subName
        ? subName.slice(0, 24)
        : '自定义源';
    const subtitle = subName
      ? pendingGroup
        ? `${subName.slice(0, 20)} · ${pendingGroup.slice(0, 24)}`
        : `订阅源 · ${subName.slice(0, 28)}`
      : pendingGroup
        ? `${pendingGroup.slice(0, 28)} · 导入音频流`
        : '用户导入音频直播流';
    const description = subName
      ? `来自远程订阅「${subName}」的广播流，支持定时自动更新。`
      : `由用户批量导入的自定义广播流地址：${validUrl}`;

    const station = buildCustomRadioStation({
      name: finalName,
      streamUrl: validUrl,
      city: cityLabel,
      genre: inferGenreFromHint(`${pendingGroup} ${finalName}`, defaultGenre),
      subtitle,
      description,
      subscriptionId: subId,
    });

    if (station) {
      result.push(station);
    }

    pendingName = '';
    pendingGroup = '';
  }

  return result;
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
        id: typeof obj.id === 'string' ? obj.id : undefined,
        name: typeof obj.name === 'string' ? obj.name : undefined,
        streamUrl: obj.streamUrl,
        frequency: typeof obj.frequency === 'string' ? obj.frequency : undefined,
        city: typeof obj.city === 'string' ? obj.city : undefined,
        genre:
          typeof obj.genre === 'string' && obj.genre in GENRE_LABELS
            ? (obj.genre as Exclude<GenreCategory, 'all'>)
            : 'pop',
        subtitle: typeof obj.subtitle === 'string' ? obj.subtitle : undefined,
        description: typeof obj.description === 'string' ? obj.description : undefined,
        subscriptionId:
          typeof obj.subscriptionId === 'string' && obj.subscriptionId
            ? obj.subscriptionId
            : undefined,
      });
      if (!rebuilt) continue;
      if (seenIds.has(rebuilt.id)) continue;
      seenIds.add(rebuilt.id);
      results.push(rebuilt);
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
        subtitle: s.subtitle,
        description: s.description,
        ...(s.subscriptionId ? { subscriptionId: s.subscriptionId } : {}),
      }));
    localStorage.setItem(CUSTOM_RADIO_STATIONS_KEY, JSON.stringify(compact));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadRadioSubscriptions(): RadioM3uSubscription[] {
  try {
    const raw = localStorage.getItem(RADIO_SUBSCRIPTIONS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter(
        (item): item is RadioM3uSubscription =>
          Boolean(item) &&
          typeof item.id === 'string' &&
          typeof item.name === 'string' &&
          typeof item.url === 'string' &&
          normalizeRadioStreamUrl(item.url) !== null
      )
      .map((item) => ({
        id: item.id,
        name: item.name,
        url: item.url,
        refreshIntervalHours:
          typeof item.refreshIntervalHours === 'number'
            ? Math.max(0, Math.min(168, item.refreshIntervalHours))
            : 2,
        lastUpdatedAt:
          typeof item.lastUpdatedAt === 'number' && item.lastUpdatedAt > 0
            ? item.lastUpdatedAt
            : 0,
        channelCount:
          typeof item.channelCount === 'number' && item.channelCount >= 0
            ? item.channelCount
            : 0,
        lastError: typeof item.lastError === 'string' ? item.lastError : null,
      }));
  } catch {
    return [];
  }
}

export function saveRadioSubscriptions(subs: RadioM3uSubscription[]): void {
  try {
    localStorage.setItem(RADIO_SUBSCRIPTIONS_KEY, JSON.stringify(subs));
  } catch {
    // Ignore storage quota errors
  }
}
