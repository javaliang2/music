import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from 'react';
import type Hls from 'hls.js';
import { resolveStationArtworkUrl } from '../data/stationArtwork.ts';
import type {
  AudioChannelMode,
  AudioSettings,
  BoostDb,
  EqPreset,
  PlaybackStatus,
  RadioStation,
  ServerRoutingConfig,
  StreamRoutingSettings,
} from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';
import {
  AudioDspEngine,
  isIosDevice,
  readStoredAudioSettings,
  saveStoredAudioSettings,
} from '../utils/audioDsp.ts';
import {
  readStoredStreamRouting,
  resolveEffectiveCnProxyOrigin,
  saveStoredStreamRouting,
  shouldUseCnRelayForStation,
} from '../utils/streamRouting.ts';

const FAVORITES_KEY = 'soundisle_favorites_v1';
const RECENT_KEY = 'soundisle_recent_v1';
const VOLUME_KEY = 'soundisle_volume_v1';

const RECONNECT_WINDOW_MS = 90_000;
const RECONNECT_DELAYS_MS = [1500, 3000, 5000, 8000, 12000, 15000];
const STALL_TIMEOUT_MS = 18_000;

export type AudioSourceMode = 'radio' | 'webdav';
export type DirectChannelReason = 'flat' | 'ios-hls' | 'ios-background' | 'fallback' | null;

export interface ActiveStreamQuality {
  codec: string;
  bitrate: number;
}

export interface PlaybackProgressSnapshot {
  elapsedSeconds: number;
  trackCurrentTime: number;
  trackDuration: number;
}

export type SubscribeProgressFn = (listener: () => void) => () => void;
export type GetProgressSnapshotFn = () => PlaybackProgressSnapshot;

export function usePlaybackProgress(
  subscribe: SubscribeProgressFn,
  getSnapshot: GetProgressSnapshotFn
): PlaybackProgressSnapshot {
  return useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
}

function isMseSupported(): boolean {
  if (typeof window === 'undefined') return false;
  const win = window as unknown as {
    MediaSource?: typeof MediaSource;
    ManagedMediaSource?: typeof MediaSource;
  };
  const ms = win.MediaSource || win.ManagedMediaSource;
  return typeof ms === 'function' && typeof ms.isTypeSupported === 'function';
}

function readStoredIds(key: string): string[] {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed)
      ? parsed.filter((item): item is string => typeof item === 'string')
      : [];
  } catch {
    return [];
  }
}

function wantsDspProcessing(settings: AudioSettings): boolean {
  return settings.boostDb > 0 || settings.eqPreset !== 'flat';
}

interface NetworkInformationLike {
  addEventListener?: (type: 'change', listener: () => void) => void;
  removeEventListener?: (type: 'change', listener: () => void) => void;
}

function getNetworkConnection(): NetworkInformationLike | null {
  if (typeof navigator === 'undefined') return null;
  const nav = navigator as unknown as {
    connection?: NetworkInformationLike;
    mozConnection?: NetworkInformationLike;
    webkitConnection?: NetworkInformationLike;
  };
  return nav.connection || nav.mozConnection || nav.webkitConnection || null;
}

function ensurePlaybackAudioSession(): void {
  try {
    const nav = navigator as unknown as { audioSession?: { type: string } };
    if (nav.audioSession && nav.audioSession.type !== 'playback') {
      nav.audioSession.type = 'playback';
    }
  } catch {
    // Ignore if AudioSession API is unavailable
  }
}

function toAbsoluteMediaUrl(raw?: string): string | undefined {
  if (!raw || typeof window === 'undefined') return raw;
  try {
    return new URL(raw, window.location.origin).href;
  } catch {
    return raw;
  }
}

function inferImageMimeType(url: string): string {
  const clean = url.split('?')[0].toLowerCase();
  if (clean.endsWith('.png')) return 'image/png';
  if (clean.endsWith('.webp')) return 'image/webp';
  if (clean.endsWith('.svg')) return 'image/svg+xml';
  return 'image/jpeg';
}

function isPrivateOrLocalStreamUrl(rawUrl: string): boolean {
  try {
    const host = new URL(rawUrl).hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      !host ||
      host === 'localhost' ||
      host.endsWith('.localhost') ||
      host.endsWith('.local') ||
      host.endsWith('.internal')
    ) {
      return true;
    }
    if (
      /^127\./.test(host) ||
      /^10\./.test(host) ||
      /^192\.168\./.test(host) ||
      /^169\.254\./.test(host) ||
      /^0\./.test(host)
    ) {
      return true;
    }
    const m172 = host.match(/^172\.(\d+)\./);
    if (m172 && Number(m172[1]) >= 16 && Number(m172[1]) <= 31) return true;
    const m100 = host.match(/^100\.(\d+)\./);
    if (m100 && Number(m100[1]) >= 64 && Number(m100[1]) <= 127) return true;
    if (host === '::1' || host.startsWith('fe80:') || host.startsWith('fc') || host.startsWith('fd')) {
      return true;
    }
    return false;
  } catch {
    return false;
  }
}

function isAudioStreamPlayable(audio: HTMLAudioElement, url: string, codec?: string): boolean {
  const upperCodec = (codec || '').toUpperCase();
  const lowerUrl = url.toLowerCase();
  if (
    upperCodec.includes('OGG') ||
    upperCodec.includes('OPUS') ||
    /\.(ogg|oga|opus|weba|webm)(\?|$)/i.test(lowerUrl)
  ) {
    const canOgg =
      audio.canPlayType('audio/ogg; codecs="vorbis"') ||
      audio.canPlayType('audio/ogg; codecs="opus"') ||
      audio.canPlayType('audio/ogg');
    const canWebm = audio.canPlayType('audio/webm; codecs="opus"') || audio.canPlayType('audio/webm');
    return canOgg !== '' || canWebm !== '';
  }
  return true;
}

function createAudioElement(withCors: boolean): HTMLAudioElement {
  const audio = document.createElement('audio');
  audio.preload = 'none';
  if (withCors) {
    audio.crossOrigin = 'anonymous';
  }
  audio.setAttribute('playsinline', '');
  audio.setAttribute('webkit-playsinline', '');
  audio.setAttribute('x-webkit-airplay', 'allow');
  audio.style.display = 'none';
  document.body.appendChild(audio);
  return audio;
}

export function useRadioPlayer(
  stations: RadioStation[],
  serverRoutingConfig: ServerRoutingConfig | null = null
) {
  const nativeAudioRef = useRef<HTMLAudioElement | null>(null);
  const dspAudioRef = useRef<HTMLAudioElement | null>(null);
  const dspEngineRef = useRef<AudioDspEngine | null>(null);
  const hlsRef = useRef<Hls | null>(null);
  const hlsConstructorRef = useRef<typeof Hls | null>(null);
  const hlsPlaySeqRef = useRef<number>(0);
  const webdavPlaySeqRef = useRef<number>(0);

  const activeChannelRef = useRef<AudioChannelMode>('direct');
  const autoSwitchedForBgRef = useRef<boolean>(false);
  const bgCheckTimerRef = useRef<number | null>(null);
  const retryStepRef = useRef<number>(0);
  const hlsInPlaceRecoveryRef = useRef<number>(0);
  const hlsProxyUsedRef = useRef<boolean>(false);
  const usedCnRelayRef = useRef<boolean>(false);
  const proxyNodeModeRef = useRef<'auto' | 'primary'>('auto');

  // Playback intent & bounded reconnect tracking
  const wantsPlaybackRef = useRef<boolean>(false);
  const interruptedByNetworkRef = useRef<boolean>(false);
  const streamStalledEventRef = useRef<boolean>(false);
  const lastNetworkChangeAtRef = useRef<number>(0);
  const networkDebounceTimerRef = useRef<number | null>(null);
  const networkProbeTimerRef = useRef<number | null>(null);
  const reconnectWindowStartRef = useRef<number | null>(null);
  const reconnectAttemptRef = useRef<number>(0);
  const reconnectTimerRef = useRef<number | null>(null);
  const reconnectTickTimerRef = useRef<number | null>(null);
  const lastProgressTimeRef = useRef<number>(0);
  const lastAudioPositionRef = useRef<number>(0);
  const lastWebDavSeekRef = useRef<number>(0);
  const pendingWebDavSeekRef = useRef<number>(0);
  const lastPositionSyncAtRef = useRef<number>(0);
  const wasInterruptedRef = useRef<boolean>(false);
  const externalPauseTimerRef = useRef<number | null>(null);
  const sleepTargetAtRef = useRef<number | null>(null);
  const listeningBaseMsRef = useRef<number>(0);
  const listeningStartedAtRef = useRef<number | null>(null);

  const progressSnapshotRef = useRef<PlaybackProgressSnapshot>({
    elapsedSeconds: 0,
    trackCurrentTime: 0,
    trackDuration: 0,
  });
  const progressListenersRef = useRef<Set<() => void>>(new Set());

  const [sourceMode, setSourceMode] = useState<AudioSourceMode>('radio');
  const [currentStation, setCurrentStation] = useState<RadioStation | null>(null);

  // WebDAV track state
  const [currentTrack, setCurrentTrack] = useState<WebDavTrack | null>(null);
  const [webdavQueue, setWebdavQueue] = useState<WebDavTrack[]>([]);
  const [webdavSessionId, setWebdavSessionId] = useState<string | null>(null);

  const [status, setStatus] = useState<PlaybackStatus>('idle');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [reconnectAttempt, setReconnectAttempt] = useState(0);
  const [reconnectSecondsLeft, setReconnectSecondsLeft] = useState(0);
  const [airplayAvailable, setAirplayAvailable] = useState(false);
  const [airplayActive, setAirplayActive] = useState(false);

  const [audioSettings, setAudioSettings] = useState<AudioSettings>(() =>
    readStoredAudioSettings()
  );
  const [streamRouting, setStreamRoutingState] = useState<StreamRoutingSettings>(() =>
    readStoredStreamRouting()
  );
  const [channelMode, setChannelMode] = useState<AudioChannelMode>('direct');
  const [directReason, setDirectReason] = useState<DirectChannelReason>(null);
  const [activeStreamQuality, setActiveStreamQuality] =
    useState<ActiveStreamQuality | null>(null);

  const [volume, setVolumeState] = useState<number>(() => {
    try {
      const saved = localStorage.getItem(VOLUME_KEY);
      const val = saved ? parseFloat(saved) : 0.82;
      return Number.isFinite(val) ? Math.min(1, Math.max(0, val)) : 0.82;
    } catch {
      return 0.82;
    }
  });
  const [isMuted, setIsMuted] = useState(false);
  const [favorites, setFavorites] = useState<string[]>(() => readStoredIds(FAVORITES_KEY));
  const [recentIds, setRecentIds] = useState<string[]>(() => readStoredIds(RECENT_KEY));
  const [sleepSecondsLeft, setSleepSecondsLeft] = useState<number | null>(null);
  const [sleepTimerActive, setSleepTimerActive] = useState(false);

  const publishProgress = useCallback((patch: Partial<PlaybackProgressSnapshot>) => {
    const prev = progressSnapshotRef.current;
    const nextElapsed = patch.elapsedSeconds ?? prev.elapsedSeconds;
    const nextTime = patch.trackCurrentTime ?? prev.trackCurrentTime;
    const nextDuration = patch.trackDuration ?? prev.trackDuration;
    if (
      nextElapsed === prev.elapsedSeconds &&
      nextTime === prev.trackCurrentTime &&
      nextDuration === prev.trackDuration
    ) {
      return;
    }
    progressSnapshotRef.current = {
      elapsedSeconds: nextElapsed,
      trackCurrentTime: nextTime,
      trackDuration: nextDuration,
    };
    progressListenersRef.current.forEach((listener) => listener());
  }, []);

  const subscribeProgress = useCallback((listener: () => void) => {
    progressListenersRef.current.add(listener);
    return () => {
      progressListenersRef.current.delete(listener);
    };
  }, []);

  const getProgressSnapshot = useCallback((): PlaybackProgressSnapshot => {
    return progressSnapshotRef.current;
  }, []);

  // Refs synced to latest values for async timers & event handlers
  const statusRef = useRef(status);
  statusRef.current = status;
  const sourceModeRef = useRef(sourceMode);
  sourceModeRef.current = sourceMode;
  const currentStationRef = useRef(currentStation);
  currentStationRef.current = currentStation;
  const currentTrackRef = useRef(currentTrack);
  currentTrackRef.current = currentTrack;
  const webdavQueueRef = useRef(webdavQueue);
  webdavQueueRef.current = webdavQueue;
  const webdavSessionIdRef = useRef(webdavSessionId);
  webdavSessionIdRef.current = webdavSessionId;
  const audioSettingsRef = useRef(audioSettings);
  audioSettingsRef.current = audioSettings;
  const streamRoutingRef = useRef(streamRouting);
  streamRoutingRef.current = streamRouting;
  const serverRoutingRef = useRef<ServerRoutingConfig | null>(serverRoutingConfig);
  serverRoutingRef.current = serverRoutingConfig;
  const volumeRef = useRef(volume);
  volumeRef.current = volume;
  const isMutedRef = useRef(isMuted);
  isMutedRef.current = isMuted;

  const getActiveAudio = useCallback((): HTMLAudioElement | null => {
    return activeChannelRef.current === 'enhanced'
      ? dspAudioRef.current
      : nativeAudioRef.current;
  }, []);

  const stopAudioElement = useCallback((el: HTMLAudioElement | null) => {
    if (!el) return;
    try {
      el.pause();
      if (el.hasAttribute('src')) {
        el.removeAttribute('src');
        el.load();
      }
    } catch {
      // Ignore cleanup errors
    }
  }, []);

  const clearExternalPauseTimer = useCallback(() => {
    if (externalPauseTimerRef.current !== null) {
      window.clearTimeout(externalPauseTimerRef.current);
      externalPauseTimerRef.current = null;
    }
  }, []);

  const clearBgCheckTimer = useCallback(() => {
    if (bgCheckTimerRef.current !== null) {
      window.clearTimeout(bgCheckTimerRef.current);
      bgCheckTimerRef.current = null;
    }
  }, []);

  const clearNetworkTimers = useCallback(() => {
    if (networkDebounceTimerRef.current !== null) {
      window.clearTimeout(networkDebounceTimerRef.current);
      networkDebounceTimerRef.current = null;
    }
    if (networkProbeTimerRef.current !== null) {
      window.clearTimeout(networkProbeTimerRef.current);
      networkProbeTimerRef.current = null;
    }
  }, []);

  const clearReconnectState = useCallback(() => {
    clearExternalPauseTimer();
    clearNetworkTimers();
    if (reconnectTimerRef.current !== null) {
      window.clearTimeout(reconnectTimerRef.current);
      reconnectTimerRef.current = null;
    }
    if (reconnectTickTimerRef.current !== null) {
      window.clearInterval(reconnectTickTimerRef.current);
      reconnectTickTimerRef.current = null;
    }
    reconnectWindowStartRef.current = null;
    reconnectAttemptRef.current = 0;
    setIsReconnecting(false);
    setReconnectAttempt(0);
    setReconnectSecondsLeft(0);
  }, [clearExternalPauseTimer, clearNetworkTimers]);

  const destroyHls = useCallback(() => {
    hlsPlaySeqRef.current += 1;
    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }
  }, []);

  const syncDspParameters = useCallback(
    (settings: AudioSettings = audioSettingsRef.current) => {
      const engine = dspEngineRef.current;
      if (!engine) return;
      engine.applyParameters(
        settings.eqPreset,
        settings.boostDb,
        volumeRef.current,
        isMutedRef.current
      );
    },
    []
  );

  const unlockDspSync = useCallback(() => {
    const dspAudio = dspAudioRef.current;
    const engine = dspEngineRef.current;
    const settings = audioSettingsRef.current;
    if (!dspAudio || !engine || !wantsDspProcessing(settings)) return;
    engine.unlockSync(dspAudio);
    engine.applyParameters(
      settings.eqPreset,
      settings.boostDb,
      volumeRef.current,
      isMutedRef.current
    );
  }, []);

  // Mount dual DOM-attached <audio> elements and DSP engine
  useEffect(() => {
    const nativeAudio = createAudioElement(false);
    const dspAudio = createAudioElement(true);
    nativeAudio.volume = isMutedRef.current ? 0 : volumeRef.current;
    nativeAudio.muted = isMutedRef.current;
    // dspAudio must remain at unity 1.0 because AudioDspEngine controls volume + boost via GainNode
    dspAudio.volume = 1;
    dspAudio.muted = isMutedRef.current;

    nativeAudioRef.current = nativeAudio;
    dspAudioRef.current = dspAudio;
    dspEngineRef.current = new AudioDspEngine();

    ensurePlaybackAudioSession();

    const handleTargetAvailability = (e: Event) => {
      const avail = (e as Event & { availability?: string }).availability;
      if (avail === 'available') {
        setAirplayAvailable(true);
      } else if (avail === 'not-available') {
        const hasOtherPicker =
          typeof (nativeAudio as unknown as { webkitShowPlaybackTargetPicker?: () => void })
            .webkitShowPlaybackTargetPicker === 'function';
        if (!hasOtherPicker) setAirplayAvailable(false);
      }
    };

    const handleWirelessChange = () => {
      const activeEl = activeChannelRef.current === 'enhanced' ? dspAudio : nativeAudio;
      const isWireless = Boolean(
        (activeEl as unknown as { webkitCurrentPlaybackTargetIsWireless?: boolean })
          .webkitCurrentPlaybackTargetIsWireless
      );
      setAirplayActive(isWireless);
    };

    nativeAudio.addEventListener('webkitplaybacktargetavailabilitychanged', handleTargetAvailability);
    dspAudio.addEventListener('webkitplaybacktargetavailabilitychanged', handleTargetAvailability);
    nativeAudio.addEventListener('webkitcurrentplaybacktargetiswirelesschanged', handleWirelessChange);
    dspAudio.addEventListener('webkitcurrentplaybacktargetiswirelesschanged', handleWirelessChange);

    return () => {
      if (externalPauseTimerRef.current !== null) {
        window.clearTimeout(externalPauseTimerRef.current);
        externalPauseTimerRef.current = null;
      }
      clearReconnectState();
      clearBgCheckTimer();
      nativeAudio.removeEventListener('webkitplaybacktargetavailabilitychanged', handleTargetAvailability);
      dspAudio.removeEventListener('webkitplaybacktargetavailabilitychanged', handleTargetAvailability);
      nativeAudio.removeEventListener('webkitcurrentplaybacktargetiswirelesschanged', handleWirelessChange);
      dspAudio.removeEventListener('webkitcurrentplaybacktargetiswirelesschanged', handleWirelessChange);
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
      dspEngineRef.current?.dispose();
      dspEngineRef.current = null;
      [nativeAudio, dspAudio].forEach((el) => {
        el.pause();
        el.removeAttribute('src');
        el.load();
        el.remove();
      });
    };
  }, [clearBgCheckTimer, clearReconnectState]);

  // Sync volume, mute, and EQ parameters across both pipelines
  useEffect(() => {
    if (nativeAudioRef.current) {
      nativeAudioRef.current.volume = isMuted ? 0 : volume;
      nativeAudioRef.current.muted = isMuted;
    }
    if (dspAudioRef.current) {
      dspAudioRef.current.volume = 1;
      dspAudioRef.current.muted = isMuted;
    }
    dspEngineRef.current?.applyParameters(
      audioSettings.eqPreset,
      audioSettings.boostDb,
      volume,
      isMuted
    );
    try {
      localStorage.setItem(VOLUME_KEY, String(volume));
    } catch {
      // Ignore storage quota errors
    }
  }, [audioSettings.boostDb, audioSettings.eqPreset, isMuted, volume]);

  const resetListeningTimer = useCallback(
    (isCurrentlyPlaying = false) => {
      listeningBaseMsRef.current = 0;
      listeningStartedAtRef.current = isCurrentlyPlaying ? Date.now() : null;
      publishProgress({ elapsedSeconds: 0 });
    },
    [publishProgress]
  );

  const syncListeningElapsed = useCallback(() => {
    const activeMs =
      listeningStartedAtRef.current !== null
        ? Date.now() - listeningStartedAtRef.current
        : 0;
    publishProgress({
      elapsedSeconds: Math.floor((listeningBaseMsRef.current + activeMs) / 1000),
    });
  }, [publishProgress]);

  const syncSleepTimer = useCallback(() => {
    const targetAt = sleepTargetAtRef.current;
    if (targetAt === null) return false;
    const remainingSec = Math.ceil((targetAt - Date.now()) / 1000);
    if (remainingSec <= 0) {
      sleepTargetAtRef.current = null;
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      nativeAudioRef.current?.pause();
      dspAudioRef.current?.pause();
      setStatus('paused');
      setSleepTimerActive(false);
      setSleepSecondsLeft(null);
      return true;
    }
    setSleepSecondsLeft(remainingSec);
    return false;
  }, [clearReconnectState]);

  // Real wall-clock listening timer (for radio mode; drift-free across tab throttling)
  useEffect(() => {
    if (status !== 'playing' || sourceMode !== 'radio') return;
    const startedAt = Date.now();
    listeningStartedAtRef.current = startedAt;
    syncListeningElapsed();
    const interval = window.setInterval(syncListeningElapsed, 1000);
    return () => {
      window.clearInterval(interval);
      if (listeningStartedAtRef.current !== null) {
        listeningBaseMsRef.current += Math.max(0, Date.now() - listeningStartedAtRef.current);
        listeningStartedAtRef.current = null;
      }
    };
  }, [sourceMode, status, syncListeningElapsed]);

  // Wall-clock sleep timer countdown (single stable interval, immune to JS timer throttling)
  useEffect(() => {
    if (!sleepTimerActive) return;
    if (syncSleepTimer()) return;
    const timer = window.setInterval(() => {
      syncSleepTimer();
    }, 1000);
    return () => window.clearInterval(timer);
  }, [sleepTimerActive, syncSleepTimer]);

  const startRadioPlayback = useCallback(
    (
      station: RadioStation,
      attempt = 0,
      cacheBust = false,
      forceDirect = false,
      directReasonOverride: DirectChannelReason = null,
      proxyNodeOverride: 'auto' | 'primary' = 'auto',
      forceHlsProxy = false
    ) => {
      const nativeAudio = nativeAudioRef.current;
      const dspAudio = dspAudioRef.current;
      const engine = dspEngineRef.current;
      if (!nativeAudio || !dspAudio) return;

      ensurePlaybackAudioSession();
      clearExternalPauseTimer();
      destroyHls();
      retryStepRef.current = attempt;
      hlsInPlaceRecoveryRef.current = 0;
      lastProgressTimeRef.current = Date.now();
      wasInterruptedRef.current = false;
      setErrorMessage(null);
      setStatus('connecting');

      const settings = audioSettingsRef.current;
      const hasLowerBitrateFallback = Boolean(
        station.fallbackUrl &&
          station.fallbackBitrate &&
          station.fallbackBitrate < station.bitrate
      );

      const primaryPlayable = isAudioStreamPlayable(
        nativeAudio,
        station.streamUrl,
        station.codec
      );
      const fallbackPlayable = Boolean(
        station.fallbackUrl &&
          isAudioStreamPlayable(nativeAudio, station.fallbackUrl, station.fallbackCodec)
      );

      if (!primaryPlayable && !fallbackPlayable) {
        wantsPlaybackRef.current = false;
        setStatus('error');
        setErrorMessage('该电台音频编码暂不被当前 iOS / Safari 原生支持，请切换其他频道');
        return;
      }

      // Select stream variant based on Apple codec compatibility, attempt & quality preference
      let useFallbackVariant = false;
      if (!primaryPlayable && fallbackPlayable) {
        useFallbackVariant = true;
      } else if (attempt === 2 && station.fallbackUrl && fallbackPlayable) {
        useFallbackVariant = true;
      } else if (
        !settings.preferHighQuality &&
        hasLowerBitrateFallback &&
        fallbackPlayable &&
        attempt === 0
      ) {
        useFallbackVariant = true;
      }

      const selectedUrl =
        useFallbackVariant && station.fallbackUrl ? station.fallbackUrl : station.streamUrl;
      const selectedIsHls = useFallbackVariant
        ? Boolean(station.fallbackIsHls || selectedUrl.includes('.m3u8'))
        : Boolean(station.isHls || selectedUrl.includes('.m3u8'));
      const selectedCodec = useFallbackVariant
        ? station.fallbackCodec || station.codec
        : station.codec;
      const selectedBitrate = useFallbackVariant
        ? station.fallbackBitrate || station.bitrate
        : station.bitrate;

      setActiveStreamQuality({ codec: selectedCodec, bitrate: selectedBitrate });

      const mseAvailable = isMseSupported();
      const supportsNativeHls =
        nativeAudio.canPlayType('application/vnd.apple.mpegurl') !== '' ||
        nativeAudio.canPlayType('audio/mpegurl') !== '';
      const preferNativeHls =
        selectedIsHls &&
        supportsNativeHls &&
        (!mseAvailable ||
          (isIosDevice() && settings.smartIosRouting) ||
          forceDirect);
      const hlsViaMse = selectedIsHls && mseAvailable && !preferNativeHls;
      const isNativeOnlyHls = selectedIsHls && !hlsViaMse;
      const iosNativeHlsBlocked =
        isNativeOnlyHls && (settings.smartIosRouting || isIosDevice());

      const dspWanted = wantsDspProcessing(settings);
      const canUseDsp =
        dspWanted &&
        !forceDirect &&
        !iosNativeHlsBlocked &&
        Boolean(engine?.isSupported());

      let resolvedChannel: AudioChannelMode = 'direct';
      let resolvedReason: DirectChannelReason = directReasonOverride;

      if (canUseDsp && engine?.ensureInitialized(dspAudio)) {
        resolvedChannel = 'enhanced';
        resolvedReason = null;
      } else {
        resolvedChannel = 'direct';
        if (!resolvedReason) {
          if (!dspWanted) resolvedReason = 'flat';
          else if (iosNativeHlsBlocked) resolvedReason = 'ios-hls';
          else if (forceDirect) resolvedReason = 'fallback';
        }
      }

      // Route non-HLS radio through /api/stream, and route HLS through /api/hls
      // when mixed-content http://, CN relay is preferred, or direct HLS failed (e.g. CORS).
      proxyNodeModeRef.current = proxyNodeOverride;

      const currentRouting = streamRoutingRef.current;
      const effectiveCnOrigin = resolveEffectiveCnProxyOrigin(
        currentRouting,
        serverRoutingRef.current
      );
      const preferCnRelay =
        proxyNodeOverride !== 'primary' &&
        shouldUseCnRelayForStation(station, currentRouting, effectiveCnOrigin);

      const requiresMseCorsProxy =
        hlsViaMse && /ngcdn\d*\.cnr\.cn/i.test(selectedUrl);

      const isPageHttps =
        typeof window !== 'undefined' && window.location.protocol === 'https:';
      const isCustomHttpMixed = Boolean(
        station.isCustom && isPageHttps && selectedUrl.startsWith('http://')
      );
      const isCustomPrivateHost = Boolean(
        station.isCustom && isPrivateOrLocalStreamUrl(selectedUrl)
      );

      if (isCustomHttpMixed && isCustomPrivateHost) {
        wantsPlaybackRef.current = false;
        clearReconnectState();
        setStatus('error');
        setErrorMessage('局域网内网 HTTP 电台源无法在 HTTPS 页面或公网中转播放，请使用 Android 端或在局域网 HTTP 下访问');
        return;
      }

      const allowServerProxy = !station.isCustom;
      const allowCustomRelay = Boolean(station.isCustom && !isCustomPrivateHost);

      const useHlsProxy =
        selectedIsHls &&
        ((allowServerProxy &&
          (forceHlsProxy ||
            attempt === 1 ||
            station.requiresProxy ||
            requiresMseCorsProxy ||
            selectedUrl.startsWith('http://') ||
            preferCnRelay)) ||
          (allowCustomRelay && (forceHlsProxy || isCustomHttpMixed)));

      let streamHost = '';
      try {
        streamHost = new URL(selectedUrl).hostname;
      } catch {
        streamHost = '';
      }
      const isCorsFriendlyHttpsStream =
        selectedUrl.startsWith('https://') &&
        !station.requiresProxy &&
        /(\.|^)streamtheworld\.com$/i.test(streamHost);

      const useStreamProxy =
        !selectedIsHls &&
        ((allowServerProxy &&
          (attempt === 1 ||
            station.requiresProxy ||
            selectedUrl.startsWith('http://') ||
            preferCnRelay ||
            (resolvedChannel === 'enhanced' && !isCorsFriendlyHttpsStream))) ||
          (allowCustomRelay && (forceHlsProxy || isCustomHttpMixed || resolvedChannel === 'enhanced')));

      hlsProxyUsedRef.current = useHlsProxy;

      let rawTarget: string;
      if (useHlsProxy) {
        if (allowCustomRelay) {
          usedCnRelayRef.current = false;
          const params = new URLSearchParams({ u: selectedUrl });
          if (cacheBust) params.set('t', String(Date.now()));
          rawTarget = `/api/custom/hls?${params.toString()}`;
        } else {
          usedCnRelayRef.current = preferCnRelay && Boolean(effectiveCnOrigin);
          const params = new URLSearchParams({ id: station.id });
          if (useFallbackVariant) params.set('fallback', '1');
          if (cacheBust) params.set('t', String(Date.now()));
          const basePrefix = usedCnRelayRef.current && effectiveCnOrigin ? effectiveCnOrigin : '';
          rawTarget = `${basePrefix}/api/hls?${params.toString()}`;
        }
      } else if (useStreamProxy) {
        if (allowCustomRelay) {
          usedCnRelayRef.current = false;
          const params = new URLSearchParams({ u: selectedUrl });
          if (cacheBust) params.set('t', String(Date.now()));
          rawTarget = `/api/custom/stream?${params.toString()}`;
        } else {
          usedCnRelayRef.current = preferCnRelay && Boolean(effectiveCnOrigin);
          const params = new URLSearchParams({ id: station.id });
          if (useFallbackVariant) params.set('fallback', '1');
          if (cacheBust) params.set('t', String(Date.now()));
          const basePrefix = usedCnRelayRef.current && effectiveCnOrigin ? effectiveCnOrigin : '';
          rawTarget = `${basePrefix}/api/stream?${params.toString()}`;
        }
      } else {
        usedCnRelayRef.current = false;
        rawTarget = selectedUrl;
      }

      activeChannelRef.current = resolvedChannel;
      setChannelMode(resolvedChannel);
      setDirectReason(resolvedReason);

      const targetAudio = resolvedChannel === 'enhanced' ? dspAudio : nativeAudio;
      const inactiveAudio = resolvedChannel === 'enhanced' ? nativeAudio : dspAudio;

      stopAudioElement(inactiveAudio);
      targetAudio.pause();
      targetAudio.removeAttribute('src');

      if (resolvedChannel === 'enhanced') {
        dspAudio.volume = 1;
        dspAudio.muted = isMutedRef.current;
        engine?.unlockSync(dspAudio);
        engine?.applyParameters(
          settings.eqPreset,
          settings.boostDb,
          volumeRef.current,
          isMutedRef.current
        );
      } else {
        nativeAudio.volume = isMutedRef.current ? 0 : volumeRef.current;
        nativeAudio.muted = isMutedRef.current;
      }

      const targetIsHls = selectedIsHls || rawTarget.includes('.m3u8');

      if (targetIsHls && hlsViaMse) {
        const playSeq = ++hlsPlaySeqRef.current;

        void (async () => {
          let HlsCtor = hlsConstructorRef.current;
          if (!HlsCtor) {
            try {
              const mod = await import('hls.js');
              HlsCtor = mod.default;
              hlsConstructorRef.current = HlsCtor;
            } catch {
              if (hlsPlaySeqRef.current !== playSeq) return;
              if (supportsNativeHls && !forceDirect) {
                startRadioPlayback(
                  station,
                  attempt,
                  cacheBust,
                  true,
                  'ios-hls',
                  proxyNodeOverride,
                  forceHlsProxy
                );
              } else {
                setStatus('error');
                setErrorMessage('HLS 播放器模块加载失败，请刷新页面重试');
              }
              return;
            }
          }

          if (hlsPlaySeqRef.current !== playSeq) return;
          if (!HlsCtor.isSupported()) {
            if (supportsNativeHls && !forceDirect) {
              startRadioPlayback(
                station,
                attempt,
                cacheBust,
                true,
                'ios-hls',
                proxyNodeOverride,
                forceHlsProxy
              );
            } else {
              setStatus('error');
              setErrorMessage('当前浏览器不支持 HLS 流媒体播放');
            }
            return;
          }

          const hls = new HlsCtor({
            enableWorker: true,
            lowLatencyMode: false,
            maxBufferLength: 30,
            maxMaxBufferLength: 60,
            backBufferLength: 24,
            manifestLoadingTimeOut: 15000,
            manifestLoadingMaxRetry: 4,
            manifestLoadingRetryDelay: 1200,
            fragLoadingTimeOut: 15000,
            fragLoadingMaxRetry: 5,
            fragLoadingRetryDelay: 1200,
            levelLoadingTimeOut: 15000,
            levelLoadingMaxRetry: 3,
            levelLoadingRetryDelay: 1200,
          });
          hlsRef.current = hls;

          hls.on(HlsCtor.Events.MANIFEST_PARSED, (_evt, data) => {
            if (data.levels && data.levels.length > 1) {
              let bestIdx = 0;
              let lowestIdx = 0;
              data.levels.forEach((lvl, i) => {
                if (lvl.bitrate > data.levels[bestIdx].bitrate) bestIdx = i;
                if (lvl.bitrate < data.levels[lowestIdx].bitrate) lowestIdx = i;
              });
              if (audioSettingsRef.current.preferHighQuality) {
                hls.autoLevelCapping = -1;
                hls.startLevel = bestIdx;
                hls.nextLevel = bestIdx;
                const bestBitrate = Math.round((data.levels[bestIdx].bitrate || 0) / 1000);
                if (bestBitrate > 0) {
                  setActiveStreamQuality({ codec: selectedCodec, bitrate: bestBitrate });
                }
              } else {
                hls.autoLevelCapping = lowestIdx;
                hls.startLevel = lowestIdx;
                hls.nextLevel = lowestIdx;
                const lowBitrate = Math.round((data.levels[lowestIdx].bitrate || 0) / 1000);
                if (lowBitrate > 0) {
                  setActiveStreamQuality({ codec: selectedCodec, bitrate: lowBitrate });
                }
              }
            }

            if (!wantsPlaybackRef.current) return;
            targetAudio.play().catch((err) => {
              const name = (err as { name?: string })?.name;
              if (name === 'AbortError') return;
              if (name === 'NotAllowedError') {
                wantsPlaybackRef.current = false;
                clearReconnectState();
                setStatus('paused');
                setErrorMessage('浏览器限制了自动播放，请再次轻点播放按钮');
                return;
              }
              if (!wantsPlaybackRef.current) {
                setStatus('paused');
              }
            });
          });

          hls.on(HlsCtor.Events.LEVEL_SWITCHED, (_evt, data) => {
            const lvl = hls.levels[data.level];
            if (lvl && lvl.bitrate > 0) {
              setActiveStreamQuality({
                codec: selectedCodec,
                bitrate: Math.round(lvl.bitrate / 1000),
              });
            }
          });

          hls.on(HlsCtor.Events.ERROR, (_event, data) => {
            if (!data.fatal) return;

            if (data.type === HlsCtor.ErrorTypes.MEDIA_ERROR && hlsInPlaceRecoveryRef.current < 2) {
              hlsInPlaceRecoveryRef.current += 1;
              hls.recoverMediaError();
              return;
            }

            if (data.type === HlsCtor.ErrorTypes.NETWORK_ERROR) {
              const responseCode = (data as { response?: { code?: number } }).response?.code;
              const likelyCorsOrBlocked = responseCode === 0;

              if (!likelyCorsOrBlocked && hlsInPlaceRecoveryRef.current < 2) {
                hlsInPlaceRecoveryRef.current += 1;
                hls.startLoad();
                return;
              }

              if (!hlsProxyUsedRef.current && (!station.isCustom || !isPrivateOrLocalStreamUrl(selectedUrl))) {
                destroyHls();
                startRadioPlayback(
                  station,
                  attempt === 2 ? 2 : 1,
                  true,
                  forceDirect,
                  directReasonOverride,
                  proxyNodeModeRef.current,
                  true
                );
                return;
              }

              if (usedCnRelayRef.current && proxyNodeModeRef.current !== 'primary') {
                destroyHls();
                startRadioPlayback(
                  station,
                  attempt,
                  true,
                  forceDirect,
                  directReasonOverride,
                  'primary',
                  true
                );
                return;
              }
            }

            if (
              supportsNativeHls &&
              !forceDirect &&
              directReasonOverride !== 'ios-hls'
            ) {
              destroyHls();
              startRadioPlayback(
                station,
                attempt,
                true,
                true,
                'ios-hls',
                proxyNodeModeRef.current,
                hlsProxyUsedRef.current
              );
              return;
            }

            if (attempt < 2 && station.fallbackUrl) {
              startRadioPlayback(
                station,
                2,
                true,
                forceDirect,
                directReasonOverride,
                proxyNodeModeRef.current,
                false
              );
              return;
            }

            destroyHls();
            if (wantsPlaybackRef.current) {
              targetAudio.dispatchEvent(new Event('error'));
            } else {
              setStatus('error');
              setErrorMessage('该台当前 HLS 信号暂无响应，请重试或切换其他电台');
            }
          });

          hls.loadSource(rawTarget);
          hls.attachMedia(targetAudio);
        })();
      } else {
        targetAudio.src = rawTarget;
        targetAudio.load();
        targetAudio.play().catch((err) => {
          const name = (err as { name?: string })?.name;
          if (name === 'AbortError') return;
          if (name === 'NotAllowedError') {
            wantsPlaybackRef.current = false;
            interruptedByNetworkRef.current = false;
            clearReconnectState();
            setStatus('paused');
            setErrorMessage('浏览器限制了自动播放，请再次轻点播放按钮');
          }
        });
      }
    },
    [clearExternalPauseTimer, clearReconnectState, destroyHls, stopAudioElement]
  );

  // Bounded auto-reconnect scheduler (90s window with exponential backoff)
  const scheduleReconnectRef = useRef<(reason?: string) => void>(() => {});

  const startWebDavPlayback = useCallback(
    (
      track: WebDavTrack,
      sessionId: string,
      resumeAtSeconds = 0,
      forceDirect = false,
      directReasonOverride: DirectChannelReason = null,
      refreshToken = false
    ) => {
      const nativeAudio = nativeAudioRef.current;
      const dspAudio = dspAudioRef.current;
      const engine = dspEngineRef.current;
      if (!nativeAudio || !dspAudio) return;

      ensurePlaybackAudioSession();
      clearExternalPauseTimer();
      destroyHls();
      const seq = ++webdavPlaySeqRef.current;
      lastProgressTimeRef.current = Date.now();
      const safeResumeAt = resumeAtSeconds > 1 ? resumeAtSeconds : 0;
      lastWebDavSeekRef.current = safeResumeAt;
      pendingWebDavSeekRef.current = safeResumeAt;
      wasInterruptedRef.current = false;
      setErrorMessage(null);
      setStatus('connecting');
      if (safeResumeAt <= 1) {
        publishProgress({ trackCurrentTime: 0, trackDuration: 0 });
      }

      const settings = audioSettingsRef.current;
      const dspWanted = wantsDspProcessing(settings);
      const canUseDsp = dspWanted && !forceDirect && Boolean(engine?.isSupported());

      let resolvedChannel: AudioChannelMode = 'direct';
      let resolvedReason: DirectChannelReason = directReasonOverride;

      if (canUseDsp && engine?.ensureInitialized(dspAudio)) {
        resolvedChannel = 'enhanced';
        resolvedReason = null;
      } else {
        resolvedChannel = 'direct';
        if (!resolvedReason) {
          if (!dspWanted) resolvedReason = 'flat';
          else if (forceDirect) resolvedReason = 'fallback';
        }
      }

      activeChannelRef.current = resolvedChannel;
      setChannelMode(resolvedChannel);
      setDirectReason(resolvedReason);
      setActiveStreamQuality(null);

      const targetAudio = resolvedChannel === 'enhanced' ? dspAudio : nativeAudio;
      const inactiveAudio = resolvedChannel === 'enhanced' ? nativeAudio : dspAudio;

      stopAudioElement(inactiveAudio);

      if (resolvedChannel === 'enhanced') {
        dspAudio.volume = 1;
        dspAudio.muted = isMutedRef.current;
        engine?.unlockSync(dspAudio);
        engine?.applyParameters(
          settings.eqPreset,
          settings.boostDb,
          volumeRef.current,
          isMutedRef.current
        );
      } else {
        nativeAudio.volume = isMutedRef.current ? 0 : volumeRef.current;
        nativeAudio.muted = isMutedRef.current;
      }

      const beginWithToken = (token: string) => {
        const streamUrl = `/api/webdav/stream?token=${encodeURIComponent(token)}&_t=${Date.now()}`;
        targetAudio.pause();
        targetAudio.src = streamUrl;
        targetAudio.load();
        targetAudio.play().catch((err) => {
          const name = (err as { name?: string })?.name;
          if (name === 'AbortError') return;
          if (name === 'NotAllowedError') {
            wantsPlaybackRef.current = false;
            interruptedByNetworkRef.current = false;
            clearReconnectState();
            setStatus('paused');
            setErrorMessage('浏览器限制了自动播放，请再次轻点播放按钮');
          }
        });
      };

      if (!refreshToken && track.streamToken) {
        beginWithToken(track.streamToken);
        return;
      }

      void fetch('/api/webdav/stream-token', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${sessionId}`,
        },
        body: JSON.stringify({ path: track.path }),
      })
        .then(async (res) => {
          const data = (await res.json().catch(() => null)) as
            | { streamToken?: string; error?: string }
            | null;
          if (!res.ok || !data?.streamToken) {
            const err = new Error(data?.error || 'WebDAV 播放凭证获取失败') as Error & {
              httpStatus?: number;
            };
            err.httpStatus = res.status;
            throw err;
          }
          return data.streamToken;
        })
        .then((freshToken) => {
          if (webdavPlaySeqRef.current !== seq || !wantsPlaybackRef.current) return;
          track.streamToken = freshToken;
          beginWithToken(freshToken);
        })
        .catch((err) => {
          if (webdavPlaySeqRef.current !== seq) return;
          const httpStatus = (err as { httpStatus?: number } | null)?.httpStatus;
          const isAuthInvalid = httpStatus === 401 || httpStatus === 403;
          if (!isAuthInvalid && wantsPlaybackRef.current) {
            scheduleReconnectRef.current('网络切换或波动，正在重试获取 WebDAV 音频连接…');
            return;
          }
          wantsPlaybackRef.current = false;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          setStatus('error');
          setErrorMessage(
            err instanceof Error ? err.message : 'WebDAV 会话已失效，请重新连接曲库'
          );
        });
    },
    [clearExternalPauseTimer, clearReconnectState, destroyHls, publishProgress, stopAudioElement]
  );

  // Bounded auto-reconnect scheduler (90s window with exponential backoff)
  const scheduleReconnect = useCallback(
    (reason?: string) => {
      if (!wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null) return;

      const now = Date.now();
      if (reconnectWindowStartRef.current === null) {
        reconnectWindowStartRef.current = now;
      }

      const elapsed = now - reconnectWindowStartRef.current;
      if (elapsed >= RECONNECT_WINDOW_MS) {
        const wasOffline = typeof navigator !== 'undefined' && navigator.onLine === false;
        clearReconnectState();
        wantsPlaybackRef.current = false;
        interruptedByNetworkRef.current = true;
        setStatus('error');
        setErrorMessage(
          wasOffline
            ? '网络已离线超过 90 秒，恢复联网后将自动尝试继续收听'
            : reason ||
                '网络中断超过 90 秒，自动重连已暂停；网络切换或恢复后将自动继续收听'
        );
        return;
      }

      const nextAttempt = reconnectAttemptRef.current + 1;
      reconnectAttemptRef.current = nextAttempt;
      const rawDelay =
        RECONNECT_DELAYS_MS[Math.min(nextAttempt - 1, RECONNECT_DELAYS_MS.length - 1)];
      const remaining = Math.max(500, RECONNECT_WINDOW_MS - elapsed);
      const delay = Math.min(rawDelay, remaining);

      setIsReconnecting(true);
      setReconnectAttempt(nextAttempt);
      setReconnectSecondsLeft(Math.ceil(remaining / 1000));
      setStatus('connecting');
      setErrorMessage(`网络波动，正在第 ${nextAttempt} 次自动重连…`);

      if (reconnectTickTimerRef.current === null) {
        reconnectTickTimerRef.current = window.setInterval(() => {
          if (reconnectWindowStartRef.current === null) return;
          const left = Math.max(
            0,
            Math.ceil((RECONNECT_WINDOW_MS - (Date.now() - reconnectWindowStartRef.current)) / 1000)
          );
          setReconnectSecondsLeft(left);
        }, 1000);
      }

      reconnectTimerRef.current = window.setTimeout(() => {
        reconnectTimerRef.current = null;
        if (!wantsPlaybackRef.current) {
          clearReconnectState();
          return;
        }

        if (sourceModeRef.current === 'webdav') {
          const track = currentTrackRef.current;
          const sid = webdavSessionIdRef.current;
          if (track && sid) {
            const activeEl = getActiveAudio();
            const activeTime =
              activeEl && Number.isFinite(activeEl.currentTime) && activeEl.currentTime > 1
                ? activeEl.currentTime
                : 0;
            startWebDavPlayback(
              track,
              sid,
              lastWebDavSeekRef.current || activeTime,
              autoSwitchedForBgRef.current,
              null,
              !track.streamToken || nextAttempt >= 2
            );
          } else {
            clearReconnectState();
          }
          return;
        }

        const station = currentStationRef.current;
        if (!station) {
          clearReconnectState();
          return;
        }

        const rotatedStep = station.fallbackUrl
          ? nextAttempt % 2 === 1
            ? 2
            : 1
          : nextAttempt % 2 === 1
            ? 1
            : 0;
        const rotatedNode: 'auto' | 'primary' = nextAttempt % 2 === 0 ? 'primary' : 'auto';
        startRadioPlayback(
          station,
          rotatedStep,
          true,
          autoSwitchedForBgRef.current,
          null,
          rotatedNode
        );
      }, delay);
    },
    [clearReconnectState, getActiveAudio, startRadioPlayback, startWebDavPlayback]
  );
  scheduleReconnectRef.current = scheduleReconnect;

  const playNextTrackInQueue = useCallback(() => {
    const queue = webdavQueueRef.current;
    const sessionId = webdavSessionIdRef.current;
    if (!sessionId || queue.length === 0) return;
    wantsPlaybackRef.current = true;
    autoSwitchedForBgRef.current = false;
    lastWebDavSeekRef.current = 0;
    clearReconnectState();
    unlockDspSync();
    const active = currentTrackRef.current;
    const idx = active ? queue.findIndex((t) => t.id === active.id) : -1;
    const nextTrack = queue[(idx + 1) % queue.length];
    currentTrackRef.current = nextTrack;
    setCurrentTrack(nextTrack);
    startWebDavPlayback(nextTrack, sessionId, 0);
  }, [clearReconnectState, startWebDavPlayback, unlockDspSync]);

  // Attach audio element listeners to BOTH native & DSP audio elements
  useEffect(() => {
    const nativeAudio = nativeAudioRef.current;
    const dspAudio = dspAudioRef.current;
    if (!nativeAudio || !dspAudio) return;

    const attachListeners = (audio: HTMLAudioElement, channel: AudioChannelMode) => {
      const handlePlaying = () => {
        if (activeChannelRef.current !== channel) return;
        if (externalPauseTimerRef.current !== null) {
          window.clearTimeout(externalPauseTimerRef.current);
          externalPauseTimerRef.current = null;
        }
        wasInterruptedRef.current = false;
        interruptedByNetworkRef.current = false;
        streamStalledEventRef.current = false;
        lastProgressTimeRef.current = Date.now();
        clearReconnectState();
        setStatus('playing');
        setErrorMessage(null);
      };

      const handleWaiting = () => {
        if (activeChannelRef.current !== channel) return;
        if (wantsPlaybackRef.current) {
          if (statusRef.current === 'playing') {
            streamStalledEventRef.current = true;
          }
          setStatus((prev) => (prev === 'playing' || prev === 'connecting' ? 'connecting' : prev));
        }
      };

      const handleStalled = () => {
        if (activeChannelRef.current !== channel) return;
        if (wantsPlaybackRef.current && statusRef.current === 'playing') {
          streamStalledEventRef.current = true;
          lastProgressTimeRef.current = Math.min(
            lastProgressTimeRef.current,
            Date.now() - STALL_TIMEOUT_MS / 2
          );
        }
      };

      const handlePause = () => {
        if (activeChannelRef.current !== channel) return;
        if (!wantsPlaybackRef.current) {
          setStatus((prev) => (prev === 'error' || prev === 'idle' ? prev : 'paused'));
          return;
        }

        // Ignore programmatic .pause() / .load() / HLS manifest waits while still connecting
        if (statusRef.current !== 'playing') {
          return;
        }

        // External pause while playback was expected (iOS phone call / Siri / WeChat voice / AirPods removal)
        if (document.visibilityState === 'hidden') {
          wasInterruptedRef.current = true;
          return;
        }

        clearExternalPauseTimer();
        externalPauseTimerRef.current = window.setTimeout(() => {
          externalPauseTimerRef.current = null;
          if (
            activeChannelRef.current === channel &&
            wantsPlaybackRef.current &&
            statusRef.current === 'playing' &&
            audio.paused &&
            reconnectTimerRef.current === null &&
            document.visibilityState === 'visible' &&
            !wasInterruptedRef.current
          ) {
            const recentlySwitchedNetwork =
              Date.now() - lastNetworkChangeAtRef.current < 6000;
            const networkDropPause =
              audio.error ||
              audio.ended ||
              streamStalledEventRef.current ||
              recentlySwitchedNetwork ||
              (typeof navigator !== 'undefined' && navigator.onLine === false);
            if (networkDropPause) {
              scheduleReconnect('检测到网络切换或波动导致中断，正在自动重连');
              return;
            }
            wantsPlaybackRef.current = false;
            setStatus('paused');
          }
        }, 450);
      };

      const handleTimeUpdate = () => {
        if (activeChannelRef.current !== channel) return;
        const now = Date.now();
        if (Math.abs(audio.currentTime - lastAudioPositionRef.current) > 0.05) {
          lastAudioPositionRef.current = audio.currentTime;
          lastProgressTimeRef.current = now;
          streamStalledEventRef.current = false;
        }
        if (sourceModeRef.current === 'webdav') {
          const curTime = audio.currentTime || 0;
          const dur =
            Number.isFinite(audio.duration) && audio.duration > 0
              ? audio.duration
              : progressSnapshotRef.current.trackDuration;
          publishProgress({ trackCurrentTime: curTime, trackDuration: dur });
          if (curTime > 1) {
            lastWebDavSeekRef.current = curTime;
          }
          if (
            dur > 0 &&
            now - lastPositionSyncAtRef.current >= 2000 &&
            typeof navigator !== 'undefined' &&
            'mediaSession' in navigator &&
            typeof navigator.mediaSession.setPositionState === 'function'
          ) {
            lastPositionSyncAtRef.current = now;
            try {
              navigator.mediaSession.setPositionState({
                duration: dur,
                playbackRate: 1,
                position: Math.min(curTime, dur),
              });
            } catch {
              // Ignore transient position errors
            }
          }
        }
      };

      const applyPendingWebDavSeek = () => {
        if (sourceModeRef.current !== 'webdav') return;
        const seekTarget = pendingWebDavSeekRef.current;
        if (seekTarget <= 1) return;
        const dur = Number.isFinite(audio.duration) && audio.duration > 0 ? audio.duration : 0;
        if (dur > 0 && seekTarget >= dur - 1) {
          pendingWebDavSeekRef.current = 0;
          return;
        }
        try {
          audio.currentTime = seekTarget;
          pendingWebDavSeekRef.current = 0;
        } catch {
          // Will retry on canplay once range seekability is ready
        }
      };

      const handleLoadedMetadata = () => {
        if (activeChannelRef.current !== channel) return;
        if (sourceModeRef.current === 'webdav') {
          if (Number.isFinite(audio.duration) && audio.duration > 0) {
            publishProgress({ trackDuration: audio.duration });
          }
          applyPendingWebDavSeek();
        }
      };

      const handleCanPlay = () => {
        if (activeChannelRef.current !== channel) return;
        applyPendingWebDavSeek();
      };

      const handleEnded = () => {
        if (activeChannelRef.current !== channel) return;
        if (sourceModeRef.current === 'webdav') {
          const dur =
            Number.isFinite(audio.duration) && audio.duration > 0
              ? audio.duration
              : progressSnapshotRef.current.trackDuration;
          const cur = Math.max(audio.currentTime || 0, lastWebDavSeekRef.current || 0);
          const isPrematureDrop = wantsPlaybackRef.current && dur > 5 && cur < dur - 3;
          if (isPrematureDrop) {
            if (cur > 0.5) {
              lastWebDavSeekRef.current = cur;
            }
            scheduleReconnect('个人曲库网络流意外中断，正在自动续播');
            return;
          }
          playNextTrackInQueue();
          return;
        }
        if (wantsPlaybackRef.current) {
          scheduleReconnect('广播信号意外断开，正在尝试自动重连');
        }
      };

      const handleError = () => {
        if (activeChannelRef.current !== channel) return;
        if (sourceModeRef.current === 'webdav') {
          if (channel === 'enhanced' && currentTrackRef.current && webdavSessionIdRef.current) {
            // Fall back to direct WebDAV channel if DSP audio element hits a decode/CORS issue
            startWebDavPlayback(
              currentTrackRef.current,
              webdavSessionIdRef.current,
              lastWebDavSeekRef.current,
              true,
              'fallback'
            );
            return;
          }
          if (wantsPlaybackRef.current) {
            scheduleReconnect('个人曲库网络波动，90秒内自动重连未恢复，请检查网络或重新连接');
          } else {
            setStatus('error');
            setErrorMessage('该 WebDAV 音频文件无法解码或会话已失效，请检查网络或重新连接');
          }
          return;
        }

        const station = currentStationRef.current;
        if (!station) return;

        const step = retryStepRef.current;
        if (reconnectAttemptRef.current === 0 && usedCnRelayRef.current) {
          // If the secondary CN/APAC relay failed on first attempt, fail over to primary node
          // while preserving the user's DSP enhancement preference.
          startRadioPlayback(
            station,
            step === 0 ? 1 : step,
            true,
            autoSwitchedForBgRef.current,
            null,
            'primary'
          );
          return;
        }

        // If enhanced stream fails before reconnect loop, fall back to native direct channel
        if (channel === 'enhanced' && reconnectAttemptRef.current === 0) {
          startRadioPlayback(
            station,
            retryStepRef.current,
            true,
            true,
            'fallback',
            proxyNodeModeRef.current
          );
          return;
        }

        if (
          reconnectAttemptRef.current === 0 &&
          step === 0 &&
          (!station.isCustom || !isPrivateOrLocalStreamUrl(station.streamUrl))
        ) {
          startRadioPlayback(
            station,
            1,
            true,
            channel === 'direct',
            null,
            proxyNodeModeRef.current,
            true
          );
          return;
        }
        if (reconnectAttemptRef.current === 0 && step < 2 && station.fallbackUrl) {
          startRadioPlayback(
            station,
            2,
            true,
            channel === 'direct',
            null,
            proxyNodeModeRef.current
          );
          return;
        }

        if (wantsPlaybackRef.current) {
          scheduleReconnect('当前广播流连接超时或受区域网络波动影响，可切换邻近电台继续收听');
        } else {
          setStatus('error');
          setErrorMessage('当前广播流连接超时或受区域网络限制，可切换邻近电台继续收听');
        }
      };

      audio.addEventListener('playing', handlePlaying);
      audio.addEventListener('waiting', handleWaiting);
      audio.addEventListener('stalled', handleStalled);
      audio.addEventListener('pause', handlePause);
      audio.addEventListener('timeupdate', handleTimeUpdate);
      audio.addEventListener('loadedmetadata', handleLoadedMetadata);
      audio.addEventListener('canplay', handleCanPlay);
      audio.addEventListener('ended', handleEnded);
      audio.addEventListener('error', handleError);

      return () => {
        audio.removeEventListener('playing', handlePlaying);
        audio.removeEventListener('waiting', handleWaiting);
        audio.removeEventListener('stalled', handleStalled);
        audio.removeEventListener('pause', handlePause);
        audio.removeEventListener('timeupdate', handleTimeUpdate);
        audio.removeEventListener('loadedmetadata', handleLoadedMetadata);
        audio.removeEventListener('canplay', handleCanPlay);
        audio.removeEventListener('ended', handleEnded);
        audio.removeEventListener('error', handleError);
      };
    };

    const detachNative = attachListeners(nativeAudio, 'direct');
    const detachDsp = attachListeners(dspAudio, 'enhanced');

    return () => {
      detachNative();
      detachDsp();
    };
  }, [
    clearExternalPauseTimer,
    clearReconnectState,
    playNextTrackInQueue,
    publishProgress,
    scheduleReconnect,
    startRadioPlayback,
    startWebDavPlayback,
  ]);

  // Network stall watchdog + iOS smart foreground/background audio pipeline switching
  useEffect(() => {
    const engine = dspEngineRef.current;

    const performBackgroundNativeHandoff = async () => {
      if (
        !wantsPlaybackRef.current ||
        document.visibilityState !== 'hidden' ||
        activeChannelRef.current !== 'enhanced' ||
        !audioSettingsRef.current.smartIosRouting
      ) {
        return;
      }

      const stateAfterResume = await engine?.resume();
      if (stateAfterResume === 'running') {
        return;
      }

      // iOS suspended AudioContext in background -> switch smoothly to native direct element
      if (!wantsPlaybackRef.current || activeChannelRef.current !== 'enhanced') return;
      autoSwitchedForBgRef.current = true;

      if (sourceModeRef.current === 'webdav' && currentTrackRef.current && webdavSessionIdRef.current) {
        const resumeTime = dspAudioRef.current?.currentTime || lastWebDavSeekRef.current || 0;
        startWebDavPlayback(
          currentTrackRef.current,
          webdavSessionIdRef.current,
          resumeTime,
          true,
          'ios-background'
        );
      } else if (currentStationRef.current) {
        startRadioPlayback(currentStationRef.current, 0, true, true, 'ios-background');
      }
    };

    const scheduleBackgroundCheck = () => {
      if (
        !wantsPlaybackRef.current ||
        activeChannelRef.current !== 'enhanced' ||
        !audioSettingsRef.current.smartIosRouting
      ) {
        return;
      }
      clearBgCheckTimer();
      bgCheckTimerRef.current = window.setTimeout(() => {
        bgCheckTimerRef.current = null;
        void performBackgroundNativeHandoff();
      }, 450);
    };

    engine?.setOnStateChange((ctxState) => {
      if ((ctxState as string) === 'interrupted') {
        wasInterruptedRef.current = true;
      } else if (ctxState === 'running' && wasInterruptedRef.current && wantsPlaybackRef.current) {
        wasInterruptedRef.current = false;
        const audio = getActiveAudio();
        if (audio?.paused) {
          audio.play().catch(() => {});
        }
      }

      if (
        (ctxState === 'suspended' || (ctxState as string) === 'interrupted') &&
        document.visibilityState === 'hidden' &&
        wantsPlaybackRef.current &&
        activeChannelRef.current === 'enhanced' &&
        audioSettingsRef.current.smartIosRouting
      ) {
        scheduleBackgroundCheck();
      }
    });

    const restartStreamOnNetworkRecovery = () => {
      if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = null;
      }
      if (reconnectTickTimerRef.current !== null) {
        window.clearInterval(reconnectTickTimerRef.current);
        reconnectTickTimerRef.current = null;
      }
      reconnectAttemptRef.current = 0;
      reconnectWindowStartRef.current = Date.now();
      setIsReconnecting(false);
      setReconnectAttempt(0);
      setReconnectSecondsLeft(0);

      if (sourceModeRef.current === 'webdav' && currentTrackRef.current && webdavSessionIdRef.current) {
        const activeEl = getActiveAudio();
        const curPos =
          activeEl && Number.isFinite(activeEl.currentTime) && activeEl.currentTime > 1
            ? activeEl.currentTime
            : 0;
        startWebDavPlayback(
          currentTrackRef.current,
          webdavSessionIdRef.current,
          lastWebDavSeekRef.current || curPos,
          autoSwitchedForBgRef.current
        );
      } else if (currentStationRef.current) {
        startRadioPlayback(currentStationRef.current, 0, true, autoSwitchedForBgRef.current);
      }
    };

    const checkPlaybackHealth = () => {
      const audio = getActiveAudio();
      if (!audio || !wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null) return;

      const now = Date.now();
      const stalledDuration = now - lastProgressTimeRef.current;

      // Catch audio elements left paused/ended/errored while playback was still intended
      if (audio.paused && (typeof navigator === 'undefined' || navigator.onLine !== false)) {
        if (audio.error || audio.ended) {
          scheduleReconnect('网络波动导致音频中断，正在自动重连');
          return;
        }
        if (
          streamStalledEventRef.current ||
          now - lastNetworkChangeAtRef.current < 15_000 ||
          wasInterruptedRef.current
        ) {
          wasInterruptedRef.current = false;
          audio.play().catch((err) => {
            if ((err as { name?: string })?.name !== 'NotAllowedError') {
              scheduleReconnect('检测到播放中断，正在重新连接音频流');
            }
          });
          return;
        }
      }

      const station = currentStationRef.current;
      const canFastFailover =
        statusRef.current === 'connecting' &&
        sourceModeRef.current === 'radio' &&
        Boolean(station?.fallbackUrl) &&
        reconnectAttemptRef.current === 0 &&
        retryStepRef.current < 2;

      if (canFastFailover && station && stalledDuration > 12_000) {
        startRadioPlayback(
          station,
          2,
          true,
          autoSwitchedForBgRef.current,
          null,
          proxyNodeModeRef.current
        );
        return;
      }

      if (statusRef.current === 'connecting' && stalledDuration > STALL_TIMEOUT_MS) {
        scheduleReconnect('连接缓冲超时，正在自动重连');
        return;
      }

      // When backgrounded/screen-off, browsers often throttle JS `timeupdate` callbacks while
      // hardware audio keeps streaming cleanly (readyState >= 3). Only trigger a stall reconnect
      // if foregrounded, buffer actually ran dry (readyState < 3), or <audio> fired stalled/waiting.
      if (
        statusRef.current === 'playing' &&
        !audio.paused &&
        stalledDuration > STALL_TIMEOUT_MS &&
        (document.visibilityState === 'visible' ||
          audio.readyState < 3 ||
          streamStalledEventRef.current)
      ) {
        scheduleReconnect('检测到播放卡顿或断流，正在自动重连');
      }
    };

    const watchdogInterval = window.setInterval(checkPlaybackHealth, 4000);

    const schedulePostSwitchProbe = (audioSnapshotTime: number, stage: 1 | 2) => {
      if (networkProbeTimerRef.current !== null) {
        window.clearTimeout(networkProbeTimerRef.current);
      }
      const probeDelayMs = stage === 1 ? 2200 : 4500;
      networkProbeTimerRef.current = window.setTimeout(() => {
        networkProbeTimerRef.current = null;
        if (!wantsPlaybackRef.current) return;
        if (reconnectTimerRef.current !== null) return;
        if (typeof navigator !== 'undefined' && navigator.onLine === false) return;

        const audio = getActiveAudio();
        if (!audio) return;

        const notAdvancing = Math.abs(audio.currentTime - audioSnapshotTime) < 0.05;
        if (
          audio.error ||
          audio.ended ||
          audio.paused ||
          statusRef.current === 'error' ||
          audio.readyState < 3 ||
          (statusRef.current === 'connecting' && notAdvancing) ||
          notAdvancing
        ) {
          restartStreamOnNetworkRecovery();
          return;
        }

        // Still advancing from remaining buffer; verify once more after buffer settles
        if (stage === 1) {
          schedulePostSwitchProbe(audio.currentTime, 2);
        }
      }, probeDelayMs);
    };

    const handleOffline = () => {
      lastNetworkChangeAtRef.current = Date.now();
    };

    const handleNetworkTransition = () => {
      lastNetworkChangeAtRef.current = Date.now();
      if (!wantsPlaybackRef.current && !interruptedByNetworkRef.current) return;
      if (typeof navigator !== 'undefined' && navigator.onLine === false) return;

      if (networkDebounceTimerRef.current !== null) {
        window.clearTimeout(networkDebounceTimerRef.current);
      }
      networkDebounceTimerRef.current = window.setTimeout(() => {
        networkDebounceTimerRef.current = null;
        if (!wantsPlaybackRef.current && !interruptedByNetworkRef.current) return;
        if (typeof navigator !== 'undefined' && navigator.onLine === false) return;

        if (interruptedByNetworkRef.current) {
          interruptedByNetworkRef.current = false;
          wantsPlaybackRef.current = true;
        }

        const activeAudio = getActiveAudio();
        const immediateRecoveryNeeded =
          reconnectTimerRef.current !== null ||
          statusRef.current === 'error' ||
          !activeAudio ||
          activeAudio.paused ||
          activeAudio.ended ||
          Boolean(activeAudio.error) ||
          activeAudio.readyState < 3 ||
          (statusRef.current === 'connecting' &&
            Date.now() - lastProgressTimeRef.current > 800);

        if (immediateRecoveryNeeded) {
          restartStreamOnNetworkRecovery();
          return;
        }

        // Playing from existing buffer over possibly dead old socket: probe without disrupting healthy streams
        if (hlsRef.current) {
          try {
            hlsRef.current.startLoad();
          } catch {
            // Ignore if HLS instance is tearing down
          }
        }
        schedulePostSwitchProbe(activeAudio.currentTime, 1);
      }, 350);
    };

    const resumePlaybackOnForeground = () => {
      clearBgCheckTimer();
      // Enforce expired sleep timer immediately on wake before touching audio
      if (syncSleepTimer()) return;
      if (statusRef.current === 'playing' && sourceModeRef.current === 'radio') {
        syncListeningElapsed();
      }
      if (!wantsPlaybackRef.current) {
        if (
          interruptedByNetworkRef.current &&
          (typeof navigator === 'undefined' || navigator.onLine !== false)
        ) {
          interruptedByNetworkRef.current = false;
          wantsPlaybackRef.current = true;
          restartStreamOnNetworkRecovery();
        }
        return;
      }
      ensurePlaybackAudioSession();

      // Returned to foreground: restore DSP enhancement if it was stepped down for iOS background
      if (autoSwitchedForBgRef.current && wantsDspProcessing(audioSettingsRef.current)) {
        autoSwitchedForBgRef.current = false;
        wasInterruptedRef.current = false;
        const dspAudio = dspAudioRef.current;
        if (dspAudio) {
          engine?.unlockSync(dspAudio);
        }
        if (sourceModeRef.current === 'webdav' && currentTrackRef.current && webdavSessionIdRef.current) {
          const resumeTime = nativeAudioRef.current?.currentTime || lastWebDavSeekRef.current || 0;
          startWebDavPlayback(currentTrackRef.current, webdavSessionIdRef.current, resumeTime, false);
          return;
        }
        if (currentStationRef.current) {
          startRadioPlayback(currentStationRef.current, 0, true, false);
          return;
        }
      }

      if (activeChannelRef.current === 'enhanced' && dspAudioRef.current) {
        void engine?.resume();
      }

      const audio = getActiveAudio();
      if (!audio) return;

      if (audio.error || audio.ended) {
        wasInterruptedRef.current = false;
        scheduleReconnect('熄屏或中断期间信号已断开，正在恢复播放');
      } else if (audio.paused || wasInterruptedRef.current) {
        wasInterruptedRef.current = false;
        audio.play().catch((err) => {
          const name = (err as { name?: string })?.name;
          if (name === 'AbortError') return;
          if (name === 'NotAllowedError') {
            wantsPlaybackRef.current = false;
            clearReconnectState();
            setStatus('paused');
            setErrorMessage('浏览器限制了自动播放，请再次轻点播放按钮');
            return;
          }
          scheduleReconnect('唤醒后正在重新连接音频流');
        });
      } else if (audio.readyState >= 3) {
        // Healthy audio was streaming while JS timeupdate was throttled in background;
        // refresh progress timestamp so watchdog doesn't misfire right on screen wake.
        lastProgressTimeRef.current = Date.now();
        lastAudioPositionRef.current = audio.currentTime;
        streamStalledEventRef.current = false;
      }
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState === 'hidden') {
        scheduleBackgroundCheck();
        return;
      }
      resumePlaybackOnForeground();
    };

    const handlePageShow = () => {
      if (document.visibilityState === 'visible') {
        resumePlaybackOnForeground();
      }
    };

    const connection = getNetworkConnection();
    window.addEventListener('online', handleNetworkTransition);
    window.addEventListener('offline', handleOffline);
    connection?.addEventListener?.('change', handleNetworkTransition);
    window.addEventListener('pageshow', handlePageShow);
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      engine?.setOnStateChange(null);
      clearBgCheckTimer();
      clearNetworkTimers();
      window.clearInterval(watchdogInterval);
      window.removeEventListener('online', handleNetworkTransition);
      window.removeEventListener('offline', handleOffline);
      connection?.removeEventListener?.('change', handleNetworkTransition);
      window.removeEventListener('pageshow', handlePageShow);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [
    clearBgCheckTimer,
    clearNetworkTimers,
    clearReconnectState,
    getActiveAudio,
    scheduleReconnect,
    startRadioPlayback,
    startWebDavPlayback,
    syncListeningElapsed,
    syncSleepTimer,
  ]);

  // Select default station on first load without auto-playing audio
  useEffect(() => {
    if (!currentStation && stations.length > 0) {
      setCurrentStation(stations[0]);
    }
  }, [currentStation, stations]);

  const recordRecent = useCallback((id: string) => {
    setRecentIds((prev) => {
      const next = [id, ...prev.filter((item) => item !== id)].slice(0, 12);
      try {
        localStorage.setItem(RECENT_KEY, JSON.stringify(next));
      } catch {
        // Ignore storage error
      }
      return next;
    });
  }, []);

  const updateAudioSettings = useCallback(
    (patch: Partial<AudioSettings>) => {
      const prev = audioSettingsRef.current;
      const next: AudioSettings = { ...prev, ...patch };
      audioSettingsRef.current = next;
      setAudioSettings(next);
      saveStoredAudioSettings(next);
      syncDspParameters(next);

      const dspAudio = dspAudioRef.current;
      if (dspAudio && wantsDspProcessing(next)) {
        dspEngineRef.current?.unlockSync(dspAudio);
      }

      // Dynamically apply HLS quality cap changes on active stream
      if (
        patch.preferHighQuality !== undefined &&
        patch.preferHighQuality !== prev.preferHighQuality &&
        hlsRef.current &&
        hlsRef.current.levels.length > 1
      ) {
        const hls = hlsRef.current;
        let bestIdx = 0;
        let lowestIdx = 0;
        hls.levels.forEach((lvl, i) => {
          if (lvl.bitrate > hls.levels[bestIdx].bitrate) bestIdx = i;
          if (lvl.bitrate < hls.levels[lowestIdx].bitrate) lowestIdx = i;
        });
        if (next.preferHighQuality) {
          hls.autoLevelCapping = -1;
          hls.nextLevel = bestIdx;
        } else {
          hls.autoLevelCapping = lowestIdx;
          hls.nextLevel = lowestIdx;
        }
      } else if (
        patch.preferHighQuality !== undefined &&
        patch.preferHighQuality !== prev.preferHighQuality &&
        wantsPlaybackRef.current &&
        sourceModeRef.current === 'radio' &&
        currentStationRef.current &&
        currentStationRef.current.fallbackUrl &&
        currentStationRef.current.fallbackBitrate &&
        currentStationRef.current.fallbackBitrate !== currentStationRef.current.bitrate
      ) {
        startRadioPlayback(currentStationRef.current, 0, true, autoSwitchedForBgRef.current);
        return;
      }

      // If user enabled EQ or Boost while actively playing in 'flat' direct mode, hot-promote to DSP
      if (
        wantsPlaybackRef.current &&
        wantsDspProcessing(next) &&
        activeChannelRef.current === 'direct' &&
        !autoSwitchedForBgRef.current
      ) {
        if (sourceModeRef.current === 'webdav' && currentTrackRef.current && webdavSessionIdRef.current) {
          const resumeTime = nativeAudioRef.current?.currentTime || lastWebDavSeekRef.current || 0;
          startWebDavPlayback(currentTrackRef.current, webdavSessionIdRef.current, resumeTime, false);
        } else if (sourceModeRef.current === 'radio' && currentStationRef.current) {
          const st = currentStationRef.current;
          const isNativeOnlyHls = Boolean((st.isHls || st.streamUrl.includes('.m3u8')) && !isMseSupported());
          if (!(isNativeOnlyHls && (next.smartIosRouting || isIosDevice()))) {
            startRadioPlayback(st, 0, true, false);
          }
        }
      }
    },
    [startRadioPlayback, startWebDavPlayback, syncDspParameters]
  );

  const setEqPreset = useCallback(
    (eqPreset: EqPreset) => updateAudioSettings({ eqPreset }),
    [updateAudioSettings]
  );

  const setBoostDb = useCallback(
    (boostDb: BoostDb) => updateAudioSettings({ boostDb }),
    [updateAudioSettings]
  );

  const setPreferHighQuality = useCallback(
    (preferHighQuality: boolean) => updateAudioSettings({ preferHighQuality }),
    [updateAudioSettings]
  );

  const setSmartIosRouting = useCallback(
    (smartIosRouting: boolean) => updateAudioSettings({ smartIosRouting }),
    [updateAudioSettings]
  );

  const updateStreamRouting = useCallback(
    (patch: Partial<StreamRoutingSettings>) => {
      const next: StreamRoutingSettings = {
        ...streamRoutingRef.current,
        ...patch,
      };
      streamRoutingRef.current = next;
      setStreamRoutingState(next);
      saveStoredStreamRouting(next);

      if (
        wantsPlaybackRef.current &&
        sourceModeRef.current === 'radio' &&
        currentStationRef.current
      ) {
        clearReconnectState();
        startRadioPlayback(currentStationRef.current, 0, true, autoSwitchedForBgRef.current);
      }
    },
    [clearReconnectState, startRadioPlayback]
  );

  const playStation = useCallback(
    (station: RadioStation) => {
      autoSwitchedForBgRef.current = false;
      unlockDspSync();
      const activeAudio = getActiveAudio();

      if (sourceMode === 'radio' && currentStation?.id === station.id) {
        if (status === 'playing' || status === 'connecting') {
          wantsPlaybackRef.current = false;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          activeAudio?.pause();
          setStatus('paused');
          setErrorMessage(null);
          return;
        }
        if (
          status === 'paused' &&
          activeAudio &&
          !activeAudio.error &&
          !activeAudio.ended &&
          activeAudio.readyState >= 2 &&
          (activeAudio.currentSrc || hlsRef.current)
        ) {
          wantsPlaybackRef.current = true;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          setStatus('connecting');
          activeAudio.play().catch(() => startRadioPlayback(station, 0, true));
          return;
        }
      }

      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      setSourceMode('radio');
      setCurrentStation(station);
      resetListeningTimer(false);
      recordRecent(station.id);
      startRadioPlayback(station, 0);
    },
    [
      clearReconnectState,
      currentStation,
      getActiveAudio,
      recordRecent,
      resetListeningTimer,
      sourceMode,
      startRadioPlayback,
      status,
      unlockDspSync,
    ]
  );

  const playWebDavTrack = useCallback(
    (track: WebDavTrack, queue: WebDavTrack[], sessionId: string) => {
      autoSwitchedForBgRef.current = false;
      unlockDspSync();
      const activeAudio = getActiveAudio();

      if (
        sourceMode === 'webdav' &&
        currentTrack?.id === track.id &&
        webdavSessionId === sessionId
      ) {
        if (status === 'playing' || status === 'connecting') {
          wantsPlaybackRef.current = false;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          activeAudio?.pause();
          setStatus('paused');
          setErrorMessage(null);
          return;
        }
        if (status === 'paused' && activeAudio?.src) {
          wantsPlaybackRef.current = true;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          setStatus('connecting');
          activeAudio
            .play()
            .catch(() => startWebDavPlayback(track, sessionId, lastWebDavSeekRef.current));
          return;
        }
      }

      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      lastWebDavSeekRef.current = 0;
      clearReconnectState();
      sourceModeRef.current = 'webdav';
      currentTrackRef.current = track;
      webdavQueueRef.current = queue.length > 0 ? queue : [track];
      webdavSessionIdRef.current = sessionId;
      setSourceMode('webdav');
      setCurrentTrack(track);
      setWebdavQueue(queue.length > 0 ? queue : [track]);
      setWebdavSessionId(sessionId);
      startWebDavPlayback(track, sessionId, 0);
    },
    [
      clearReconnectState,
      currentTrack,
      getActiveAudio,
      sourceMode,
      startWebDavPlayback,
      status,
      unlockDspSync,
      webdavSessionId,
    ]
  );

  const clearWebDavPlayback = useCallback(() => {
    wantsPlaybackRef.current = false;
    interruptedByNetworkRef.current = false;
    autoSwitchedForBgRef.current = false;
    clearReconnectState();
    if (sourceMode === 'webdav') {
      stopAudioElement(nativeAudioRef.current);
      stopAudioElement(dspAudioRef.current);
      setStatus('idle');
      sourceModeRef.current = 'radio';
      setSourceMode('radio');
    }
    lastWebDavSeekRef.current = 0;
    currentTrackRef.current = null;
    webdavQueueRef.current = [];
    webdavSessionIdRef.current = null;
    setCurrentTrack(null);
    setWebdavQueue([]);
    setWebdavSessionId(null);
    publishProgress({ trackCurrentTime: 0, trackDuration: 0 });
  }, [clearReconnectState, publishProgress, sourceMode, stopAudioElement]);

  const togglePlayPause = useCallback(() => {
    unlockDspSync();
    const activeAudio = getActiveAudio();

    if (sourceMode === 'webdav') {
      if (!currentTrack || !webdavSessionId) return;
      if (status === 'playing' || status === 'connecting') {
        wantsPlaybackRef.current = false;
        interruptedByNetworkRef.current = false;
        clearReconnectState();
        activeAudio?.pause();
        setStatus('paused');
        setErrorMessage(null);
      } else if (status === 'paused' && activeAudio?.src) {
        wantsPlaybackRef.current = true;
        interruptedByNetworkRef.current = false;
        clearReconnectState();
        setStatus('connecting');
        activeAudio
          .play()
          .catch(() => startWebDavPlayback(currentTrack, webdavSessionId, lastWebDavSeekRef.current));
      } else {
        wantsPlaybackRef.current = true;
        interruptedByNetworkRef.current = false;
        clearReconnectState();
        startWebDavPlayback(currentTrack, webdavSessionId, lastWebDavSeekRef.current);
      }
      return;
    }

    if (!currentStation) return;
    if (status === 'playing' || status === 'connecting') {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      activeAudio?.pause();
      setStatus('paused');
      setErrorMessage(null);
    } else if (
      status === 'paused' &&
      activeAudio &&
      !activeAudio.error &&
      !activeAudio.ended &&
      activeAudio.readyState >= 2 &&
      (activeAudio.currentSrc || hlsRef.current)
    ) {
      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      setStatus('connecting');
      activeAudio.play().catch(() => startRadioPlayback(currentStation, 0, true));
    } else {
      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      resetListeningTimer(false);
      recordRecent(currentStation.id);
      startRadioPlayback(currentStation, 0, true);
    }
  }, [
    clearReconnectState,
    currentStation,
    currentTrack,
    getActiveAudio,
    recordRecent,
    resetListeningTimer,
    sourceMode,
    startRadioPlayback,
    startWebDavPlayback,
    status,
    unlockDspSync,
    webdavSessionId,
  ]);

  const pauseForExternalMedia = useCallback(() => {
    const activeAudio = getActiveAudio();
    if (status === 'playing' || status === 'connecting' || isReconnecting) {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      activeAudio?.pause();
      setStatus('paused');
      setErrorMessage(null);
    }
  }, [clearReconnectState, getActiveAudio, isReconnecting, status]);

  const handleStationsRemoved = useCallback(
    (removedIds: string[], fallbackStation: RadioStation | null) => {
      if (removedIds.length === 0) return;
      const removedSet = new Set(removedIds);
      setFavorites((prev) => {
        const next = prev.filter((id) => !removedSet.has(id));
        if (next.length === prev.length) return prev;
        try {
          localStorage.setItem(FAVORITES_KEY, JSON.stringify(next));
        } catch {
          // Ignore storage error
        }
        return next;
      });
      setRecentIds((prev) => {
        const next = prev.filter((id) => !removedSet.has(id));
        if (next.length === prev.length) return prev;
        try {
          localStorage.setItem(RECENT_KEY, JSON.stringify(next));
        } catch {
          // Ignore storage error
        }
        return next;
      });

      if (currentStationRef.current && removedSet.has(currentStationRef.current.id)) {
        if (sourceModeRef.current === 'radio') {
          wantsPlaybackRef.current = false;
          interruptedByNetworkRef.current = false;
          clearReconnectState();
          destroyHls();
          stopAudioElement(nativeAudioRef.current);
          stopAudioElement(dspAudioRef.current);
          setStatus('idle');
          setErrorMessage(null);
        }
        setCurrentStation(fallbackStation);
      }
    },
    [clearReconnectState, destroyHls, stopAudioElement]
  );

  const playNext = useCallback(() => {
    autoSwitchedForBgRef.current = false;
    unlockDspSync();
    if (sourceMode === 'webdav' && webdavQueue.length > 0 && webdavSessionId) {
      playNextTrackInQueue();
      return;
    }
    if (stations.length === 0) return;
    wantsPlaybackRef.current = true;
    interruptedByNetworkRef.current = false;
    clearReconnectState();
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : -1;
    const next = stations[(idx + 1) % stations.length];
    setCurrentStation(next);
    resetListeningTimer(false);
    recordRecent(next.id);
    startRadioPlayback(next, 0);
  }, [
    clearReconnectState,
    currentStation,
    playNextTrackInQueue,
    recordRecent,
    resetListeningTimer,
    sourceMode,
    startRadioPlayback,
    stations,
    unlockDspSync,
    webdavQueue.length,
    webdavSessionId,
  ]);

  const playPrev = useCallback(() => {
    autoSwitchedForBgRef.current = false;
    unlockDspSync();
    if (sourceMode === 'webdav' && webdavQueue.length > 0 && webdavSessionId) {
      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      const idx = currentTrack ? webdavQueue.findIndex((t) => t.id === currentTrack.id) : 0;
      const prevTrack = webdavQueue[(idx - 1 + webdavQueue.length) % webdavQueue.length];
      setCurrentTrack(prevTrack);
      startWebDavPlayback(prevTrack, webdavSessionId, 0);
      return;
    }
    if (stations.length === 0) return;
    wantsPlaybackRef.current = true;
    interruptedByNetworkRef.current = false;
    clearReconnectState();
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : 0;
    const prev = stations[(idx - 1 + stations.length) % stations.length];
    setCurrentStation(prev);
    resetListeningTimer(false);
    recordRecent(prev.id);
    startRadioPlayback(prev, 0);
  }, [
    clearReconnectState,
    currentStation,
    currentTrack,
    recordRecent,
    resetListeningTimer,
    sourceMode,
    startRadioPlayback,
    startWebDavPlayback,
    stations,
    unlockDspSync,
    webdavQueue,
    webdavSessionId,
  ]);

  const playRandom = useCallback(() => {
    if (stations.length === 0) return;
    autoSwitchedForBgRef.current = false;
    unlockDspSync();
    wantsPlaybackRef.current = true;
    interruptedByNetworkRef.current = false;
    clearReconnectState();
    setSourceMode('radio');
    const pool = stations.filter((s) => s.id !== currentStation?.id);
    const list = pool.length > 0 ? pool : stations;
    const chosen = list[Math.floor(Math.random() * list.length)];
    setCurrentStation(chosen);
    resetListeningTimer(false);
    recordRecent(chosen.id);
    startRadioPlayback(chosen, 0);
  }, [
    clearReconnectState,
    currentStation,
    recordRecent,
    resetListeningTimer,
    startRadioPlayback,
    stations,
    unlockDspSync,
  ]);

  const seekTrack = useCallback(
    (seconds: number) => {
      const audio = getActiveAudio();
      if (sourceMode !== 'webdav' || !audio) return;
      const dur = progressSnapshotRef.current.trackDuration;
      const clamped = Math.max(0, Math.min(seconds, dur || seconds));
      audio.currentTime = clamped;
      lastWebDavSeekRef.current = clamped;
      publishProgress({ trackCurrentTime: clamped });
      if (
        dur > 0 &&
        typeof navigator !== 'undefined' &&
        'mediaSession' in navigator &&
        typeof navigator.mediaSession.setPositionState === 'function'
      ) {
        try {
          navigator.mediaSession.setPositionState({
            duration: dur,
            playbackRate: 1,
            position: Math.min(clamped, dur),
          });
        } catch {
          // Ignore transient position errors
        }
      }
    },
    [getActiveAudio, publishProgress, sourceMode]
  );

  const toggleFavorite = useCallback((stationId: string) => {
    setFavorites((prev) => {
      const next = prev.includes(stationId)
        ? prev.filter((id) => id !== stationId)
        : [stationId, ...prev];
      try {
        localStorage.setItem(FAVORITES_KEY, JSON.stringify(next));
      } catch {
        // Ignore storage error
      }
      return next;
    });
  }, []);

  const setVolume = useCallback((val: number) => {
    const clamped = Math.min(1, Math.max(0, val));
    setVolumeState(clamped);
    if (clamped > 0) setIsMuted(false);
  }, []);

  const toggleMute = useCallback(() => {
    setIsMuted((prev) => !prev);
  }, []);

  const setSleepTimer = useCallback((minutes: number | null) => {
    if (minutes === null) {
      sleepTargetAtRef.current = null;
      setSleepTimerActive(false);
      setSleepSecondsLeft(null);
      return;
    }
    const clampedSeconds = Math.max(60, Math.round(minutes * 60));
    sleepTargetAtRef.current = Date.now() + clampedSeconds * 1000;
    setSleepTimerActive(true);
    setSleepSecondsLeft(clampedSeconds);
  }, []);

  const openAirPlayPicker = useCallback(() => {
    const audio = getActiveAudio() || nativeAudioRef.current;
    if (!audio) return;
    const picker = (audio as unknown as { webkitShowPlaybackTargetPicker?: () => void })
      .webkitShowPlaybackTargetPicker;
    if (typeof picker === 'function') {
      try {
        picker.call(audio);
      } catch {
        // Ignore picker errors
      }
    }
  }, [getActiveAudio]);

  // Sync Media Session API metadata & playback state for lock-screen & Bluetooth controls
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;
    const icon192 = toAbsoluteMediaUrl('/pwa-192x192.png') || '/pwa-192x192.png';
    const icon512 = toAbsoluteMediaUrl('/pwa-512x512.png') || '/pwa-512x512.png';

    if (sourceMode === 'webdav' && currentTrack) {
      ms.metadata = new MediaMetadata({
        title: currentTrack.title,
        artist: currentTrack.artist || '个人 WebDAV 曲库',
        album: `星海调频 · 个人曲库 (${currentTrack.extension})`,
        artwork: [
          { src: icon192, sizes: '192x192', type: 'image/png' },
          { src: icon512, sizes: '512x512', type: 'image/png' },
        ],
      });
    } else if (currentStation) {
      const stationCover = toAbsoluteMediaUrl(resolveStationArtworkUrl(currentStation));
      const artworkList = stationCover
        ? [
            { src: stationCover, sizes: '800x600', type: inferImageMimeType(stationCover) },
            { src: icon512, sizes: '512x512', type: 'image/png' },
          ]
        : [
            { src: icon192, sizes: '192x192', type: 'image/png' },
            { src: icon512, sizes: '512x512', type: 'image/png' },
          ];
      ms.metadata = new MediaMetadata({
        title: currentStation.name,
        artist: `${currentStation.frequency} · ${currentStation.city}`,
        album: currentStation.currentProgram || '星海调频 · 全球华语音乐电台',
        artwork: artworkList,
      });
    }

    ms.playbackState =
      status === 'playing' || status === 'connecting'
        ? 'playing'
        : status === 'paused'
          ? 'paused'
          : 'none';
  }, [currentStation, currentTrack, sourceMode, status]);

  const togglePlayPauseRef = useRef(togglePlayPause);
  togglePlayPauseRef.current = togglePlayPause;
  const playNextRef = useRef(playNext);
  playNextRef.current = playNext;
  const playPrevRef = useRef(playPrev);
  playPrevRef.current = playPrev;
  const seekTrackRef = useRef(seekTrack);
  seekTrackRef.current = seekTrack;

  // Register lock-screen / notification bar / Bluetooth control handlers
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;

    const safeSetHandler = (
      action: MediaSessionAction,
      handler: MediaSessionActionHandler | null
    ) => {
      try {
        ms.setActionHandler(action, handler);
      } catch {
        // Browser may not support a specific action
      }
    };

    safeSetHandler('play', () => {
      if (statusRef.current !== 'playing') togglePlayPauseRef.current();
    });
    safeSetHandler('pause', () => {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      if (statusRef.current === 'playing' || statusRef.current === 'connecting') {
        getActiveAudio()?.pause();
        setStatus('paused');
      }
    });
    safeSetHandler('stop', () => {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      getActiveAudio()?.pause();
      setStatus('paused');
    });
    safeSetHandler('previoustrack', () => playPrevRef.current());
    safeSetHandler('nexttrack', () => playNextRef.current());

    if (sourceMode === 'webdav') {
      safeSetHandler('seekto', (details) => {
        if (typeof details.seekTime === 'number') {
          seekTrackRef.current(details.seekTime);
        }
      });
      safeSetHandler('seekbackward', (details) => {
        seekTrackRef.current(
          Math.max(0, progressSnapshotRef.current.trackCurrentTime - (details.seekOffset || 10))
        );
      });
      safeSetHandler('seekforward', (details) => {
        seekTrackRef.current(
          progressSnapshotRef.current.trackCurrentTime + (details.seekOffset || 10)
        );
      });
    } else {
      safeSetHandler('seekto', null);
      safeSetHandler('seekbackward', null);
      safeSetHandler('seekforward', null);
    }

    return () => {
      safeSetHandler('play', null);
      safeSetHandler('pause', null);
      safeSetHandler('stop', null);
      safeSetHandler('previoustrack', null);
      safeSetHandler('nexttrack', null);
      safeSetHandler('seekto', null);
      safeSetHandler('seekbackward', null);
      safeSetHandler('seekforward', null);
    };
  }, [clearReconnectState, getActiveAudio, sourceMode]);

  const effectiveCnProxyOrigin = resolveEffectiveCnProxyOrigin(
    streamRouting,
    serverRoutingConfig
  );

  return {
    sourceMode,
    currentStation,
    currentTrack,
    subscribeProgress,
    getProgressSnapshot,
    status,
    errorMessage,
    isReconnecting,
    reconnectAttempt,
    reconnectSecondsLeft,
    volume,
    isMuted,
    favorites,
    recentIds,
    sleepSecondsLeft,
    audioSettings,
    streamRouting,
    effectiveCnProxyOrigin,
    channelMode,
    directReason,
    activeStreamQuality,
    airplayAvailable,
    airplayActive,
    openAirPlayPicker,
    setEqPreset,
    setBoostDb,
    setPreferHighQuality,
    setSmartIosRouting,
    updateStreamRouting,
    playStation,
    playWebDavTrack,
    clearWebDavPlayback,
    pauseForExternalMedia,
    handleStationsRemoved,
    togglePlayPause,
    playNext,
    playPrev,
    playRandom,
    seekTrack,
    toggleFavorite,
    setVolume,
    toggleMute,
    setSleepTimer,
  };
}
