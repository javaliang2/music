import type {
  ProxyRoutingMode,
  RadioStation,
  ServerRoutingConfig,
  StreamRoutingSettings,
} from '../types/radio.ts';

export const STREAM_ROUTING_KEY = 'xinghai_stream_routing_v1';

export const DEFAULT_STREAM_ROUTING: StreamRoutingSettings = {
  mode: 'auto',
  customCnProxyOrigin: '',
};

const MAINLAND_CITY_REGEX =
  /^(北京|上海|广州|深圳|杭州|成都|重庆|南京|武汉|西安|天津|苏州|长沙|青岛|厦门|大连|沈阳|哈尔滨|郑州|昆明|福州|合肥|济南|石家庄|太原|南昌|南宁|贵阳|海口|兰州|银川|西宁|乌鲁木齐|拉萨|呼和浩特|长春|全国|央广)/;

const MAINLAND_HOST_REGEX =
  /(qingting\.fm|qtfm\.cn|cnr\.cn|ajmide\.com|ximalaya\.com|xmcdn\.com|tingtingfm\.com|linker\.cc|radio\.cn|china\.com\.cn|\.cn(\/|:|$))/i;

export function normalizeProxyOrigin(raw: string, allowHttp = false): string | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.username || parsed.password) return null;
    if (parsed.protocol === 'https:') {
      return parsed.origin;
    }
    if (allowHttp && parsed.protocol === 'http:') {
      return parsed.origin;
    }
    return null;
  } catch {
    return null;
  }
}

export function isLocalHttpContext(): boolean {
  if (typeof window === 'undefined') return false;
  return (
    window.location.protocol === 'http:' &&
    /^(localhost|127\.0\.0\.1|\[::1\])$/.test(window.location.hostname)
  );
}

export function readStoredStreamRouting(): StreamRoutingSettings {
  try {
    const raw = localStorage.getItem(STREAM_ROUTING_KEY);
    if (!raw) return DEFAULT_STREAM_ROUTING;
    const parsed = JSON.parse(raw) as Partial<StreamRoutingSettings>;
    const mode: ProxyRoutingMode =
      parsed.mode === 'auto' || parsed.mode === 'cn-all' || parsed.mode === 'primary-only'
        ? parsed.mode
        : 'auto';
    const customCnProxyOrigin =
      typeof parsed.customCnProxyOrigin === 'string'
        ? normalizeProxyOrigin(parsed.customCnProxyOrigin, isLocalHttpContext()) || ''
        : '';
    return { mode, customCnProxyOrigin };
  } catch {
    return DEFAULT_STREAM_ROUTING;
  }
}

export function saveStoredStreamRouting(settings: StreamRoutingSettings): void {
  try {
    localStorage.setItem(STREAM_ROUTING_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors
  }
}

export function isMainlandChinaStation(
  station: Pick<RadioStation, 'id' | 'region' | 'regionLabel' | 'city' | 'streamUrl' | 'fallbackUrl'>
): boolean {
  if (station.region === 'mainland') return true;
  if (station.id.startsWith('cn-')) return true;
  if (station.regionLabel.includes('中国大陆')) return true;
  if (MAINLAND_CITY_REGEX.test(station.city.trim())) return true;
  if (MAINLAND_HOST_REGEX.test(station.streamUrl)) return true;
  if (station.fallbackUrl && MAINLAND_HOST_REGEX.test(station.fallbackUrl)) return true;
  return false;
}

export function resolveEffectiveCnProxyOrigin(
  routing: StreamRoutingSettings,
  serverConfig: ServerRoutingConfig | null
): string | null {
  if (routing.mode === 'primary-only') return null;

  const allowHttp = isLocalHttpContext();
  const buildFallbackOrigin =
    typeof import.meta !== 'undefined' &&
    import.meta.env &&
    typeof import.meta.env.VITE_CN_STREAM_PROXY_ORIGIN === 'string'
      ? normalizeProxyOrigin(import.meta.env.VITE_CN_STREAM_PROXY_ORIGIN, allowHttp)
      : null;

  const candidate =
    normalizeProxyOrigin(routing.customCnProxyOrigin, allowHttp) ||
    (serverConfig?.cnProxyOrigin
      ? normalizeProxyOrigin(serverConfig.cnProxyOrigin, allowHttp)
      : null) ||
    buildFallbackOrigin;

  if (!candidate) return null;

  if (typeof window !== 'undefined' && candidate === window.location.origin) {
    return null;
  }

  return candidate;
}

export function shouldUseCnRelayForStation(
  station: Pick<RadioStation, 'id' | 'region' | 'regionLabel' | 'city' | 'streamUrl' | 'fallbackUrl'>,
  routing: StreamRoutingSettings,
  effectiveCnOrigin: string | null
): boolean {
  if (!effectiveCnOrigin) return false;
  if (routing.mode === 'primary-only') return false;
  if (routing.mode === 'cn-all') return true;
  return isMainlandChinaStation(station);
}
