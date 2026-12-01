export type RegionCode =
  | 'all'
  | 'mainland'
  | 'hongkong'
  | 'taiwan'
  | 'macau'
  | 'southeast_asia'
  | 'americas_oceania'
  | 'global_net'
  | 'news';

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
  isHls?: boolean;
  requiresProxy?: boolean;
  codec: string;
  bitrate: number;
  description: string;
  currentProgram: string;
  artworkKey?: string;
  schedule: ProgramSlot[];
  featured?: boolean;
  source: 'curated' | 'live';
}

export type PlaybackStatus = 'idle' | 'connecting' | 'playing' | 'paused' | 'error';
