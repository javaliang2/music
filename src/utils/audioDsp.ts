import type { AudioSettings, BoostDb, EqPreset } from '../types/radio.ts';

export const AUDIO_SETTINGS_KEY = 'soundisle_audio_settings_v1';

export const DEFAULT_AUDIO_SETTINGS: AudioSettings = {
  eqPreset: 'balanced',
  boostDb: 3,
  preferHighQuality: true,
  smartIosRouting: true,
};

export interface EqPresetConfig {
  id: EqPreset;
  label: string;
  shortDesc: string;
  lowGainDb: number;
  midGainDb: number;
  highGainDb: number;
  compressorThreshold: number;
  compressorRatio: number;
  compressorKnee: number;
  makeupDb: number;
}

export const EQ_PRESET_CONFIGS: Record<EqPreset, EqPresetConfig> = {
  balanced: {
    id: 'balanced',
    label: '均衡通透',
    shortDesc: '人声清晰，适合多数电台',
    lowGainDb: 1.5,
    midGainDb: 2.5,
    highGainDb: 3.0,
    compressorThreshold: -20,
    compressorRatio: 3.0,
    compressorKnee: 12,
    makeupDb: 1.5,
  },
  bass: {
    id: 'bass',
    label: '低音浑厚',
    shortDesc: '增强下潜与氛围感',
    lowGainDb: 5.0,
    midGainDb: 1.0,
    highGainDb: 1.5,
    compressorThreshold: -20,
    compressorRatio: 3.2,
    compressorKnee: 12,
    makeupDb: 1.5,
  },
  vocal: {
    id: 'vocal',
    label: '人声清晰',
    shortDesc: '突出主播对话与齿音',
    lowGainDb: -2.0,
    midGainDb: 4.5,
    highGainDb: 2.5,
    compressorThreshold: -22,
    compressorRatio: 3.5,
    compressorKnee: 10,
    makeupDb: 1.8,
  },
  flat: {
    id: 'flat',
    label: '原声直出',
    shortDesc: '无均衡染色',
    lowGainDb: 0,
    midGainDb: 0,
    highGainDb: 0,
    compressorThreshold: -8,
    compressorRatio: 1.5,
    compressorKnee: 6,
    makeupDb: 0,
  },
};

export const EQ_PRESET_ORDER: EqPreset[] = ['balanced', 'vocal', 'bass', 'flat'];

export const BOOST_OPTIONS: { db: BoostDb; label: string }[] = [
  { db: 0, label: '标准' },
  { db: 3, label: '+3 dB' },
  { db: 6, label: '+6 dB' },
];

export function isIosDevice(): boolean {
  if (typeof navigator === 'undefined') return false;
  const ua = navigator.userAgent || '';
  if (/iP(ad|hone|od)/i.test(ua)) return true;
  // iPadOS 13+ reports Macintosh in UA with multi-touch support
  return navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1;
}

export function readStoredAudioSettings(): AudioSettings {
  try {
    const raw = localStorage.getItem(AUDIO_SETTINGS_KEY);
    if (!raw) return DEFAULT_AUDIO_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<AudioSettings>;
    const eqPreset: EqPreset =
      parsed.eqPreset && parsed.eqPreset in EQ_PRESET_CONFIGS ? parsed.eqPreset : 'balanced';
    const boostDb: BoostDb =
      parsed.boostDb === 0 || parsed.boostDb === 3 || parsed.boostDb === 6 ? parsed.boostDb : 3;
    return {
      eqPreset,
      boostDb,
      preferHighQuality:
        typeof parsed.preferHighQuality === 'boolean' ? parsed.preferHighQuality : true,
      smartIosRouting:
        typeof parsed.smartIosRouting === 'boolean' ? parsed.smartIosRouting : true,
    };
  } catch {
    return DEFAULT_AUDIO_SETTINGS;
  }
}

export function saveStoredAudioSettings(settings: AudioSettings): void {
  try {
    localStorage.setItem(AUDIO_SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors
  }
}

function dbToLinear(db: number): number {
  return Math.pow(10, db / 20);
}

export class AudioDspEngine {
  private ctx: AudioContext | null = null;
  private sourceNode: MediaElementAudioSourceNode | null = null;
  private lowShelf: BiquadFilterNode | null = null;
  private midPeak: BiquadFilterNode | null = null;
  private highShelf: BiquadFilterNode | null = null;
  private compressor: DynamicsCompressorNode | null = null;
  private boostGain: GainNode | null = null;
  private limiter: DynamicsCompressorNode | null = null;
  private attachedElement: HTMLAudioElement | null = null;
  private stateListener: ((state: AudioContextState) => void) | null = null;

  public isSupported(): boolean {
    if (typeof window === 'undefined') return false;
    const w = window as unknown as {
      AudioContext?: typeof AudioContext;
      webkitAudioContext?: typeof AudioContext;
    };
    return Boolean(w.AudioContext || w.webkitAudioContext);
  }

  public getState(): AudioContextState | 'uninitialized' {
    return this.ctx ? this.ctx.state : 'uninitialized';
  }

  public setOnStateChange(listener: ((state: AudioContextState) => void) | null): void {
    this.stateListener = listener;
  }

  public ensureInitialized(audioElement: HTMLAudioElement): boolean {
    if (typeof window === 'undefined') return false;

    if (!this.ctx) {
      const w = window as unknown as {
        AudioContext?: typeof AudioContext;
        webkitAudioContext?: typeof AudioContext;
      };
      const AudioCtx = w.AudioContext || w.webkitAudioContext;
      if (!AudioCtx) return false;

      try {
        const ctx = new AudioCtx({ latencyHint: 'playback' });
        const source = ctx.createMediaElementSource(audioElement);

        const lowShelf = ctx.createBiquadFilter();
        lowShelf.type = 'lowshelf';
        lowShelf.frequency.value = 110;

        const midPeak = ctx.createBiquadFilter();
        midPeak.type = 'peaking';
        midPeak.frequency.value = 2600;
        midPeak.Q.value = 0.95;

        const highShelf = ctx.createBiquadFilter();
        highShelf.type = 'highshelf';
        highShelf.frequency.value = 7500;

        const compressor = ctx.createDynamicsCompressor();
        compressor.attack.value = 0.008;
        compressor.release.value = 0.18;

        const boostGain = ctx.createGain();
        boostGain.gain.value = 1;

        // Safety brickwall limiter at -0.5 dBFS to prevent clipping on +6 dB boost
        const limiter = ctx.createDynamicsCompressor();
        limiter.threshold.value = -0.5;
        limiter.knee.value = 0;
        limiter.ratio.value = 20;
        limiter.attack.value = 0.002;
        limiter.release.value = 0.05;

        source.connect(lowShelf);
        lowShelf.connect(midPeak);
        midPeak.connect(highShelf);
        highShelf.connect(compressor);
        compressor.connect(boostGain);
        boostGain.connect(limiter);
        limiter.connect(ctx.destination);

        ctx.addEventListener('statechange', () => {
          this.stateListener?.(ctx.state);
        });

        this.ctx = ctx;
        this.sourceNode = source;
        this.lowShelf = lowShelf;
        this.midPeak = midPeak;
        this.highShelf = highShelf;
        this.compressor = compressor;
        this.boostGain = boostGain;
        this.limiter = limiter;
        this.attachedElement = audioElement;
      } catch {
        return false;
      }
    }

    return this.attachedElement === audioElement;
  }

  public unlockSync(audioElement: HTMLAudioElement): void {
    if (!this.ensureInitialized(audioElement) || !this.ctx) return;
    if (this.ctx.state === 'suspended' || (this.ctx.state as string) === 'interrupted') {
      this.ctx.resume().catch(() => {});
    }
  }

  public async resume(): Promise<AudioContextState | 'uninitialized'> {
    if (!this.ctx) return 'uninitialized';
    if (this.ctx.state !== 'running') {
      try {
        await this.ctx.resume();
      } catch {
        // Ignore resume rejection outside user gesture
      }
    }
    return this.ctx.state;
  }

  public applyParameters(
    eqPreset: EqPreset,
    boostDb: BoostDb,
    volume: number,
    isMuted: boolean
  ): void {
    if (!this.ctx || !this.lowShelf || !this.midPeak || !this.highShelf || !this.compressor || !this.boostGain) {
      return;
    }

    const preset = EQ_PRESET_CONFIGS[eqPreset];
    const now = this.ctx.currentTime;
    const tau = 0.04;

    this.lowShelf.gain.setTargetAtTime(preset.lowGainDb, now, tau);
    this.midPeak.gain.setTargetAtTime(preset.midGainDb, now, tau);
    this.highShelf.gain.setTargetAtTime(preset.highGainDb, now, tau);

    this.compressor.threshold.setTargetAtTime(preset.compressorThreshold, now, tau);
    this.compressor.ratio.setTargetAtTime(preset.compressorRatio, now, tau);
    this.compressor.knee.setTargetAtTime(preset.compressorKnee, now, tau);

    const effectiveVolume = isMuted ? 0 : Math.min(1, Math.max(0, volume));
    const totalLinearGain =
      effectiveVolume * dbToLinear(boostDb + preset.makeupDb);
    this.boostGain.gain.setTargetAtTime(totalLinearGain, now, tau);
  }

  public dispose(): void {
    this.stateListener = null;
    try {
      this.sourceNode?.disconnect();
      this.lowShelf?.disconnect();
      this.midPeak?.disconnect();
      this.highShelf?.disconnect();
      this.compressor?.disconnect();
      this.boostGain?.disconnect();
      this.limiter?.disconnect();
    } catch {
      // Ignore disconnect errors
    }
    if (this.ctx && this.ctx.state !== 'closed') {
      this.ctx.close().catch(() => {});
    }
    this.ctx = null;
    this.sourceNode = null;
    this.lowShelf = null;
    this.midPeak = null;
    this.highShelf = null;
    this.compressor = null;
    this.boostGain = null;
    this.limiter = null;
    this.attachedElement = null;
  }
}
