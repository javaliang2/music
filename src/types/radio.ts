export type RegionCode =
  | 'all'
  | 'mainland'
  | 'hongkong'
  | 'taiwan'
  | 'southeast_asia'
  | 'americas_oceania'
  | 'europe_americas'
  | 'global_net'
  | 'news'
  | 'custom';

export type GenreCategory =
  | 'all'
  | 'pop'
  | 'cantopop'
  | 'classic'
  | 'indie'
  | 'jazz'
  | 'guofeng'
  | 'news';

export interface ProgramSlot {
  time: string;
  title: string;
  host: string;
}

export interface RadioStation {
  id: string;
  name: string;
  subtitle: string;
  frequency: string;
  frequencyNum: number;
  region: Exclude<RegionCode, 'all'>;
  regionLabel: string;
  city: string;
  genre: Exclude<GenreCategory, 'all'>;
  genreLabel: string;
  language: string;
  streamUrl: string;
  fallbackUrl?: string;
  fallbackCodec?: string;
  fallbackBitrate?: number;
  fallbackIsHls?: boolean;
  isHls?: boolean;
  requiresProxy?: boolean;
  codec: string;
  bitrate: number;
  description: string;
  currentProgram: string;
  artworkKey?: string;
  schedule: ProgramSlot[];
  featured?: boolean;
  isCustom?: boolean;
  subscriptionId?: string;
  source: 'curated' | 'live';
}

export interface RadioM3uSubscription {
  id: string;
  name: string;
  url: string;
  refreshIntervalHours: number;
  lastUpdatedAt: number;
  channelCount: number;
  lastError: string | null;
}

export type PlaybackStatus = 'idle' | 'connecting' | 'playing' | 'paused' | 'error';

export type EqPreset = 'balanced' | 'bass' | 'vocal' | 'flat';

export type BoostDb = 0 | 3 | 6;

export type AudioChannelMode = 'enhanced' | 'direct';

export interface AudioSettings {
  eqPreset: EqPreset;
  boostDb: BoostDb;
  preferHighQuality: boolean;
  smartIosRouting: boolean;
}

export type ProxyRoutingMode = 'auto' | 'cn-all' | 'primary-only';

export interface StreamRoutingSettings {
  mode: ProxyRoutingMode;
  customCnProxyOrigin: string;
}

export interface ServerRoutingConfig {
  cnProxyOrigin: string | null;
  nodeRegion: string;
}
