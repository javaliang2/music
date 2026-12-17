import { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from 'react';
import type Hls from 'hls.js';
import {
  Airplay,
  FileUp,
  Maximize2,
  Minimize2,
  Pause,
  Play,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  Tv,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { CURATED_TV_CHANNELS } from '../data/tvChannelSeeds.ts';
import type { TvCategory, TvChannel, TvM3uSubscription } from '../types/tv.ts';
import {
  createCustomTvChannel,
  defaultSubscriptionName,
  isValidStreamUrl,
  loadCustomTvChannels,
  loadLastTvChannelId,
  loadTvSubscriptions,
  normalizeStreamUrl,
  parseM3uText,
  saveCustomTvChannels,
  saveLastTvChannelId,
  saveTvSubscriptions,
  subscriptionIdForUrl,
} from '../utils/m3uParser.ts';

type TvFilterCategory = 'all' | TvCategory;
type TvPlaybackState = 'idle' | 'connecting' | 'playing' | 'paused' | 'error';

interface TvSectionProps {
  externalAudioPlaying: boolean;
  onBeforePlayTv: () => void;
}

const TV_CATEGORIES: { id: TvFilterCategory; label: string }[] = [
  { id: 'all', label: '全部频道' },
  { id: '央媒海外', label: '央媒海外' },
  { id: '内地公开', label: '内地公开' },
  { id: '台湾公共', label: '台湾公共' },
  { id: '新马国际', label: '新马国际' },
  { id: '自定义源', label: '自定义源' },
];

const SUBSCRIPTION_INTERVAL_OPTIONS = [
  { hours: 1, label: '每1小时' },
  { hours: 2, label: '每2小时' },
  { hours: 4, label: '每4小时' },
  { hours: 12, label: '每12小时' },
  { hours: 0, label: '仅手动' },
];

function formatRelativeUpdateTime(timestampMs: number): string {
  if (!timestampMs) return '尚未拉取';
  const diffMs = Math.max(0, Date.now() - timestampMs);
  const mins = Math.floor(diffMs / 60_000);
  if (mins < 1) return '刚刚更新';
  if (mins < 60) return `${mins} 分钟前更新`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours} 小时前更新`;
  return `${Math.floor(hours / 24)} 天前更新`;
}

function getIntervalLabel(hours: number): string {
  return (
    SUBSCRIPTION_INTERVAL_OPTIONS.find((opt) => opt.hours === hours)?.label ||
    (hours <= 0 ? '仅手动' : `每${hours}小时`)
  );
}

function getNextIntervalHours(currentHours: number): number {
  const idx = SUBSCRIPTION_INTERVAL_OPTIONS.findIndex((opt) => opt.hours === currentHours);
  if (idx < 0) return 2;
  return SUBSCRIPTION_INTERVAL_OPTIONS[(idx + 1) % SUBSCRIPTION_INTERVAL_OPTIONS.length].hours;
}

const TV_RECONNECT_WINDOW_MS = 90_000;
const TV_RECONNECT_DELAYS_MS = [1500, 3000, 5000, 8000, 12000, 15000];
const TV_STALL_TIMEOUT_MS = 18_000;

interface NetworkInformationLike {
  addEventListener?: (type: 'change', listener: () => void) => void;
  removeEventListener?: (type: 'change', listener: () => void) => void;
}

function getTvNetworkConnection(): NetworkInformationLike | null {
  if (typeof navigator === 'undefined') return null;
  const nav = navigator as unknown as {
    connection?: NetworkInformationLike;
    mozConnection?: NetworkInformationLike;
    webkitConnection?: NetworkInformationLike;
  };
  return nav.connection || nav.mozConnection || nav.webkitConnection || null;
}

function isTvMixedHttpBlocked(url: string): boolean {
  return (
    typeof window !== 'undefined' &&
    window.location.protocol === 'https:' &&
    url.startsWith('http://')
  );
}

function isPrivateOrLocalTvHost(rawUrl: string): boolean {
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

export function TvSection({ externalAudioPlaying, onBeforePlayTv }: TvSectionProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);
  const playSeqRef = useRef<number>(0);

  const [customChannels, setCustomChannels] = useState<TvChannel[]>(() =>
    loadCustomTvChannels()
  );
  const [subscriptions, setSubscriptions] = useState<TvM3uSubscription[]>(() =>
    loadTvSubscriptions()
  );
  const [refreshingSubIds, setRefreshingSubIds] = useState<string[]>([]);
  const subscriptionsRef = useRef<TvM3uSubscription[]>(subscriptions);
  const refreshingSubIdsRef = useRef<Set<string>>(new Set());
  subscriptionsRef.current = subscriptions;

  const allChannels = useMemo(
    () => [...customChannels, ...CURATED_TV_CHANNELS],
    [customChannels]
  );

  const [activeChannel, setActiveChannel] = useState<TvChannel>(() => {
    const savedId = loadLastTvChannelId();
    const initialList = [...loadCustomTvChannels(), ...CURATED_TV_CHANNELS];
    return (
      initialList.find((c) => c.id === savedId) ||
      CURATED_TV_CHANNELS[0]
    );
  });

  const [categoryFilter, setCategoryFilter] = useState<TvFilterCategory>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const deferredSearch = useDeferredValue(searchQuery);
  const [playbackState, setPlaybackState] = useState<TvPlaybackState>('idle');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isMuted, setIsMuted] = useState(false);
  const [volume, setVolume] = useState(0.85);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [isNativeVideoFullscreen, setIsNativeVideoFullscreen] = useState(false);
  const [isTheaterFullscreen, setIsTheaterFullscreen] = useState(false);
  const [airplaySupported, setAirplaySupported] = useState(false);

  const wantsPlaybackRef = useRef(false);
  const interruptedByNetworkRef = useRef(false);
  const playbackStateRef = useRef<TvPlaybackState>('idle');
  playbackStateRef.current = playbackState;
  const activeChannelRef = useRef<TvChannel>(activeChannel);
  activeChannelRef.current = activeChannel;
  const isMutedRef = useRef(isMuted);
  isMutedRef.current = isMuted;
  const volumeRef = useRef(volume);
  volumeRef.current = volume;
  const reconnectWindowStartRef = useRef<number | null>(null);
  const reconnectAttemptRef = useRef(0);
  const reconnectTimerRef = useRef<number | null>(null);
  const networkDebounceTimerRef = useRef<number | null>(null);
  const networkProbeTimerRef = useRef<number | null>(null);
  const fullscreenResumeTimersRef = useRef<number[]>([]);
  const isFullscreenRef = useRef(false);
  const isNativeVideoFullscreenRef = useRef(false);
  const wasTheaterFullscreenRef = useRef(false);
  const fullscreenExitGraceUntilRef = useRef(0);
  const fullscreenGraceRetriesRef = useRef(0);
  const lastNetworkChangeAtRef = useRef(0);
  const lastProgressTimeRef = useRef(0);
  const lastVideoTimeRef = useRef(0);
  const stalledEventRef = useRef(false);
  const hlsRecoverCountRef = useRef(0);
  const tvProxyUsedRef = useRef(false);

  const fullscreenActive = isFullscreen || isNativeVideoFullscreen || isTheaterFullscreen;

  // Custom source importer UI state
  const [importOpen, setImportOpen] = useState(false);
  const [importMode, setImportMode] = useState<'sub' | 'single' | 'm3u'>('sub');
  const [singleName, setSingleName] = useState('');
  const [singleUrl, setSingleUrl] = useState('');
  const [subName, setSubName] = useState('');
  const [subUrl, setSubUrl] = useState('');
  const [subIntervalHours, setSubIntervalHours] = useState(2);
  const [m3uText, setM3uText] = useState('');
  const [importNotice, setImportNotice] = useState<{
    type: 'ok' | 'err';
    text: string;
  } | null>(null);

  const filteredChannels = useMemo(() => {
    const q = deferredSearch.trim().toLowerCase();
    return allChannels.filter((ch) => {
      if (categoryFilter !== 'all' && ch.category !== categoryFilter) return false;
      if (!q) return true;
      const haystack = `${ch.name} ${ch.subtitle} ${ch.category} ${ch.region} ${ch.language}`.toLowerCase();
      return haystack.includes(q);
    });
  }, [allChannels, categoryFilter, deferredSearch]);

  const clearFullscreenResumeTimers = useCallback(() => {
    if (fullscreenResumeTimersRef.current.length > 0) {
      fullscreenResumeTimersRef.current.forEach((id) => window.clearTimeout(id));
      fullscreenResumeTimersRef.current = [];
    }
  }, []);

  const clearReconnectState = useCallback(() => {
    if (reconnectTimerRef.current !== null) {
      window.clearTimeout(reconnectTimerRef.current);
      reconnectTimerRef.current = null;
    }
    if (networkDebounceTimerRef.current !== null) {
      window.clearTimeout(networkDebounceTimerRef.current);
      networkDebounceTimerRef.current = null;
    }
    if (networkProbeTimerRef.current !== null) {
      window.clearTimeout(networkProbeTimerRef.current);
      networkProbeTimerRef.current = null;
    }
    clearFullscreenResumeTimers();
    reconnectWindowStartRef.current = null;
    reconnectAttemptRef.current = 0;
  }, [clearFullscreenResumeTimers]);

  const destroyHls = useCallback(() => {
    if (hlsRef.current) {
      try {
        hlsRef.current.destroy();
      } catch {
        // Ignore cleanup errors
      }
      hlsRef.current = null;
    }
  }, []);

  const stopVideoElement = useCallback(() => {
    destroyHls();
    const video = videoRef.current;
    if (!video) return;
    try {
      video.pause();
      video.removeAttribute('src');
      video.load();
    } catch {
      // Ignore media element reset errors
    }
  }, [destroyHls]);

  useEffect(() => {
    return () => {
      playSeqRef.current += 1;
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      stopVideoElement();
    };
  }, [clearReconnectState, stopVideoElement]);

  // Keep mute / volume synced to video element
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;
    video.muted = isMuted;
    video.volume = isMuted ? 0 : volume;
  }, [isMuted, volume]);

  // Pause TV automatically if user resumes radio/WebDAV audio elsewhere
  useEffect(() => {
    if (!externalAudioPlaying) return;
    if (playbackState === 'playing' || playbackState === 'connecting' || wantsPlaybackRef.current) {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      playSeqRef.current += 1;
      const video = videoRef.current;
      if (video && !video.paused) {
        video.pause();
      }
      setPlaybackState('paused');
    }
  }, [clearReconnectState, externalAudioPlaying, playbackState]);

  const startChannelPlaybackRef = useRef<
    (channel: TvChannel, preserveReconnectWindow?: boolean, forceProxy?: boolean) => Promise<void>
  >(async () => {});
  const scheduleTvReconnectRef = useRef<(reason?: string) => void>(() => {});

  const resumeTvAfterFullscreenExit = useCallback((resetGrace = true) => {
    if (!wantsPlaybackRef.current) return;
    if (resetGrace) {
      fullscreenExitGraceUntilRef.current = Date.now() + 2000;
      fullscreenGraceRetriesRef.current = 0;
    }
    clearFullscreenResumeTimers();

    const tryResume = (isFinalAttempt: boolean) => {
      const video = videoRef.current;
      if (!video || !wantsPlaybackRef.current) return;

      if (video.error || video.ended) {
        clearFullscreenResumeTimers();
        void startChannelPlaybackRef.current(
          activeChannelRef.current,
          true,
          tvProxyUsedRef.current
        );
        return;
      }

      video.muted = isMutedRef.current;
      video.volume = isMutedRef.current ? 0 : volumeRef.current;

      if (hlsRef.current) {
        try {
          hlsRef.current.startLoad();
        } catch {
          // Ignore HLS reload errors during fullscreen transition
        }
      }

      if (!video.paused) {
        setPlaybackState((prev) =>
          prev === 'error' || prev === 'idle'
            ? prev
            : video.readyState >= 2
              ? 'playing'
              : 'connecting'
        );
        return;
      }

      setPlaybackState('connecting');
      video
        .play()
        .then(() => {
          lastProgressTimeRef.current = Date.now();
          stalledEventRef.current = false;
          setPlaybackState('playing');
          setErrorMsg(null);
        })
        .catch((err) => {
          const name = (err as { name?: string })?.name;
          if (name === 'AbortError') return;
          if (isFinalAttempt) {
            if (name === 'NotAllowedError') {
              wantsPlaybackRef.current = false;
              clearReconnectState();
              setPlaybackState('paused');
              return;
            }
            scheduleTvReconnectRef.current('退出全屏后正在重新连接直播流…');
          }
        });
    };

    tryResume(false);
    fullscreenResumeTimersRef.current.push(
      window.setTimeout(() => tryResume(false), 140),
      window.setTimeout(() => tryResume(true), 460)
    );
  }, [clearFullscreenResumeTimers, clearReconnectState]);

  // Track browser + iOS native video fullscreen state and resume automatically on exit
  useEffect(() => {
    const doc = document as Document & { webkitFullscreenElement?: Element | null };
    const video = videoRef.current;

    const onFsChange = () => {
      const nextFs = Boolean(doc.fullscreenElement || doc.webkitFullscreenElement);
      const exitedFs = isFullscreenRef.current && !nextFs;
      isFullscreenRef.current = nextFs;
      setIsFullscreen(nextFs);
      if (exitedFs && wantsPlaybackRef.current) {
        resumeTvAfterFullscreenExit();
      }
    };

    const onNativeBeginFullscreen = () => {
      isNativeVideoFullscreenRef.current = true;
      setIsNativeVideoFullscreen(true);
    };

    const onNativeEndFullscreen = () => {
      isNativeVideoFullscreenRef.current = false;
      setIsNativeVideoFullscreen(false);
      if (wantsPlaybackRef.current) {
        resumeTvAfterFullscreenExit();
      }
    };

    document.addEventListener('fullscreenchange', onFsChange);
    document.addEventListener('webkitfullscreenchange', onFsChange);
    video?.addEventListener('webkitbeginfullscreen', onNativeBeginFullscreen);
    video?.addEventListener('webkitendfullscreen', onNativeEndFullscreen);
    return () => {
      document.removeEventListener('fullscreenchange', onFsChange);
      document.removeEventListener('webkitfullscreenchange', onFsChange);
      video?.removeEventListener('webkitbeginfullscreen', onNativeBeginFullscreen);
      video?.removeEventListener('webkitendfullscreen', onNativeEndFullscreen);
    };
  }, [resumeTvAfterFullscreenExit]);

  useEffect(() => {
    const exitedTheater = wasTheaterFullscreenRef.current && !isTheaterFullscreen;
    wasTheaterFullscreenRef.current = isTheaterFullscreen;
    if (exitedTheater && wantsPlaybackRef.current) {
      resumeTvAfterFullscreenExit();
    }
  }, [isTheaterFullscreen, resumeTvAfterFullscreenExit]);

  useEffect(() => {
    if (!isTheaterFullscreen) return;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setIsTheaterFullscreen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = prevOverflow;
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [isTheaterFullscreen]);

  // Detect iOS/Safari AirPlay support on the video element
  useEffect(() => {
    const video = videoRef.current as
      | (HTMLVideoElement & { webkitShowPlaybackTargetPicker?: () => void })
      | null;
    if (!video) return;
    setAirplaySupported(typeof video.webkitShowPlaybackTargetPicker === 'function');
  }, []);

  const startChannelPlayback = useCallback(
    async (channel: TvChannel, preserveReconnectWindow = false, forceProxy = false) => {
      const seq = ++playSeqRef.current;
      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      if (!preserveReconnectWindow) {
        clearReconnectState();
      } else if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = null;
      }
      hlsRecoverCountRef.current = 0;
      stalledEventRef.current = false;
      lastProgressTimeRef.current = Date.now();
      onBeforePlayTv();
      setActiveChannel(channel);
      saveLastTvChannelId(channel.id);
      setErrorMsg(null);
      setPlaybackState('connecting');

      const video = videoRef.current;
      if (!video) return;

      stopVideoElement();
      video.muted = isMuted;
      video.volume = isMuted ? 0 : volume;

      const streamUrl = channel.streamUrl;
      const isMixedHttp = isTvMixedHttpBlocked(streamUrl);
      const isPrivateHost = isPrivateOrLocalTvHost(streamUrl);

      if (isMixedHttp && isPrivateHost) {
        tvProxyUsedRef.current = false;
        wantsPlaybackRef.current = false;
        clearReconnectState();
        setPlaybackState('error');
        setErrorMsg('局域网内网 HTTP 源无法在 HTTPS 页面或公网中转，请使用 Android 端或在局域网以 HTTP 访问');
        return;
      }

      const looksLikeHls =
        streamUrl.toLowerCase().includes('.m3u8') ||
        channel.resolution === 'HLS';
      const nativeHlsPlayable =
        video.canPlayType('application/vnd.apple.mpegurl') !== '' ||
        video.canPlayType('application/x-mpegURL') !== '';

      const canRelayPublic = !isPrivateHost;
      const shouldUseProxy = canRelayPublic && (isMixedHttp || forceProxy);
      tvProxyUsedRef.current = shouldUseProxy;
      const playbackTarget = shouldUseProxy
        ? `${looksLikeHls ? '/api/custom/hls' : '/api/custom/stream'}?u=${encodeURIComponent(streamUrl)}`
        : streamUrl;

      try {
        if (looksLikeHls && !nativeHlsPlayable) {
          const mod = await import('hls.js');
          if (seq !== playSeqRef.current) return;
          const HlsCtor = mod.default;
          if (!HlsCtor.isSupported()) {
            throw new Error('当前浏览器不支持 HLS 视频解码');
          }
          const hls = new HlsCtor({
            enableWorker: true,
            lowLatencyMode: true,
            backBufferLength: 30,
            maxBufferLength: 20,
            manifestLoadingTimeOut: 12000,
            manifestLoadingMaxRetry: 4,
            manifestLoadingRetryDelay: 1200,
            fragLoadingTimeOut: 15000,
            fragLoadingMaxRetry: 5,
            fragLoadingRetryDelay: 1200,
            levelLoadingTimeOut: 12000,
            levelLoadingMaxRetry: 3,
            levelLoadingRetryDelay: 1200,
          });
          hlsRef.current = hls;

          hls.on(HlsCtor.Events.ERROR, (_evt, data) => {
            if (seq !== playSeqRef.current) return;
            if (!data.fatal) return;
            if (data.type === HlsCtor.ErrorTypes.MEDIA_ERROR && hlsRecoverCountRef.current < 2) {
              hlsRecoverCountRef.current += 1;
              hls.recoverMediaError();
              return;
            }
            if (data.type === HlsCtor.ErrorTypes.NETWORK_ERROR) {
              if (!tvProxyUsedRef.current && canRelayPublic) {
                hls.destroy();
                hlsRef.current = null;
                void startChannelPlayback(channel, preserveReconnectWindow, true);
                return;
              }
              if (hlsRecoverCountRef.current < 1) {
                hlsRecoverCountRef.current += 1;
                hls.startLoad();
                return;
              }
              hls.destroy();
              hlsRef.current = null;
              if (wantsPlaybackRef.current) {
                scheduleTvReconnectRef.current('视频流网络中断，正在自动重连...');
                return;
              }
              wantsPlaybackRef.current = false;
              clearReconnectState();
              setPlaybackState('error');
              setErrorMsg('视频流网络中断、存在地区访问限制或源站暂不可达');
              return;
            }
            wantsPlaybackRef.current = false;
            clearReconnectState();
            setPlaybackState('error');
            setErrorMsg('视频流解码失败（可能为浏览器不支持的 HEVC/特殊编码）');
            hls.destroy();
            hlsRef.current = null;
          });

          hls.on(HlsCtor.Events.MANIFEST_PARSED, () => {
            if (seq !== playSeqRef.current || !wantsPlaybackRef.current) return;
            video.play().catch((err) => {
              if (seq !== playSeqRef.current) return;
              const name = (err as { name?: string })?.name;
              if (name === 'AbortError') return;
              if (name === 'NotAllowedError') {
                wantsPlaybackRef.current = false;
                clearReconnectState();
                setPlaybackState('paused');
                return;
              }
              if (!wantsPlaybackRef.current) {
                setPlaybackState('paused');
              }
            });
          });

          hls.loadSource(playbackTarget);
          hls.attachMedia(video);
          return;
        }

        // Native HLS (Safari / iOS) or direct MP4/media URL (relayed when HTTP/proxy)
        video.src = playbackTarget;
        video.load();
        await video.play();
      } catch (err) {
        if (seq !== playSeqRef.current) return;
        const name = (err as { name?: string })?.name;
        if (name === 'AbortError') return;
        if (name === 'NotAllowedError') {
          wantsPlaybackRef.current = false;
          clearReconnectState();
          setPlaybackState('paused');
          return;
        }
        if (!tvProxyUsedRef.current && canRelayPublic) {
          void startChannelPlayback(channel, preserveReconnectWindow, true);
          return;
        }
        if (wantsPlaybackRef.current) {
          scheduleTvReconnectRef.current('视频连接波动，正在自动重连...');
          return;
        }
        wantsPlaybackRef.current = false;
        clearReconnectState();
        setPlaybackState('error');
        setErrorMsg('当前频道暂不可播，请切换其他频道或重试');
      }
    },
    [clearReconnectState, isMuted, onBeforePlayTv, stopVideoElement, volume]
  );
  startChannelPlaybackRef.current = startChannelPlayback;

  const scheduleTvReconnect = useCallback(
    (reason?: string) => {
      if (!wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null) return;

      const channel = activeChannelRef.current;
      if (!channel || (isTvMixedHttpBlocked(channel.streamUrl) && isPrivateOrLocalTvHost(channel.streamUrl))) {
        wantsPlaybackRef.current = false;
        clearReconnectState();
        setPlaybackState('error');
        setErrorMsg(reason || '当前频道暂不可播');
        return;
      }

      const now = Date.now();
      if (reconnectWindowStartRef.current === null) {
        reconnectWindowStartRef.current = now;
      }
      const elapsed = now - reconnectWindowStartRef.current;
      if (elapsed >= TV_RECONNECT_WINDOW_MS) {
        clearReconnectState();
        wantsPlaybackRef.current = false;
        interruptedByNetworkRef.current = true;
        setPlaybackState('error');
        setErrorMsg('网络中断超过 90 秒，恢复联网或切换网络后将自动继续播放');
        return;
      }

      const nextAttempt = reconnectAttemptRef.current + 1;
      reconnectAttemptRef.current = nextAttempt;
      const rawDelay =
        TV_RECONNECT_DELAYS_MS[Math.min(nextAttempt - 1, TV_RECONNECT_DELAYS_MS.length - 1)];
      const remaining = Math.max(500, TV_RECONNECT_WINDOW_MS - elapsed);
      const delay = Math.min(rawDelay, remaining);

      setPlaybackState('connecting');
      setErrorMsg(reason || `网络波动，正在第 ${nextAttempt} 次自动重连…`);

      reconnectTimerRef.current = window.setTimeout(() => {
        reconnectTimerRef.current = null;
        if (!wantsPlaybackRef.current) {
          clearReconnectState();
          return;
        }
        void startChannelPlayback(activeChannelRef.current, true, tvProxyUsedRef.current);
      }, delay);
    },
    [clearReconnectState, startChannelPlayback]
  );
  scheduleTvReconnectRef.current = scheduleTvReconnect;

  // TV network-switch / stall watchdog recovery
  useEffect(() => {
    const restartTvOnNetworkRecovery = () => {
      if (reconnectTimerRef.current !== null) {
        window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = null;
      }
      reconnectAttemptRef.current = 0;
      reconnectWindowStartRef.current = Date.now();
      void startChannelPlayback(activeChannelRef.current, false);
    };

    const schedulePostSwitchProbe = (videoSnapshotTime: number, stage: 1 | 2) => {
      if (networkProbeTimerRef.current !== null) {
        window.clearTimeout(networkProbeTimerRef.current);
      }
      const probeDelayMs = stage === 1 ? 2200 : 4500;
      networkProbeTimerRef.current = window.setTimeout(() => {
        networkProbeTimerRef.current = null;
        if (!wantsPlaybackRef.current || reconnectTimerRef.current !== null) return;
        if (typeof navigator !== 'undefined' && navigator.onLine === false) return;
        const video = videoRef.current;
        if (!video) return;

        const notAdvancing = Math.abs(video.currentTime - videoSnapshotTime) < 0.05;
        if (
          video.error ||
          video.ended ||
          video.paused ||
          playbackStateRef.current === 'error' ||
          video.readyState < 3 ||
          notAdvancing
        ) {
          restartTvOnNetworkRecovery();
          return;
        }
        if (stage === 1) {
          schedulePostSwitchProbe(video.currentTime, 2);
        }
      }, probeDelayMs);
    };

    const checkTvHealth = () => {
      const video = videoRef.current;
      if (!video || !wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null) return;

      const now = Date.now();
      const stalledDuration = now - lastProgressTimeRef.current;

      if (video.paused && (typeof navigator === 'undefined' || navigator.onLine !== false)) {
        if (video.error || video.ended) {
          scheduleTvReconnect('直播信号中断，正在自动重连…');
          return;
        }
        if (stalledEventRef.current || now - lastNetworkChangeAtRef.current < 15_000) {
          video.play().catch((err) => {
            const name = (err as { name?: string })?.name;
            if (name === 'NotAllowedError') {
              wantsPlaybackRef.current = false;
              clearReconnectState();
              setPlaybackState('paused');
              return;
            }
            if (name !== 'AbortError') {
              scheduleTvReconnect('检测到电视信号中断，正在自动重连…');
            }
          });
          return;
        }
      }

      if (playbackStateRef.current === 'connecting' && stalledDuration > TV_STALL_TIMEOUT_MS) {
        scheduleTvReconnect('直播缓冲超时，正在自动重连…');
        return;
      }

      if (
        playbackStateRef.current === 'playing' &&
        !video.paused &&
        stalledDuration > TV_STALL_TIMEOUT_MS &&
        (document.visibilityState === 'visible' || video.readyState < 3 || stalledEventRef.current)
      ) {
        scheduleTvReconnect('检测到电视画面卡顿或断流，正在自动重连…');
      }
    };

    const watchdog = window.setInterval(checkTvHealth, 4000);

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

        const video = videoRef.current;
        const immediateNeeded =
          reconnectTimerRef.current !== null ||
          playbackStateRef.current === 'error' ||
          !video ||
          video.paused ||
          video.ended ||
          Boolean(video.error) ||
          video.readyState < 3 ||
          (playbackStateRef.current === 'connecting' &&
            Date.now() - lastProgressTimeRef.current > 800);

        if (immediateNeeded) {
          restartTvOnNetworkRecovery();
          return;
        }

        if (hlsRef.current) {
          try {
            hlsRef.current.startLoad();
          } catch {
            // Ignore HLS reload errors
          }
        }
        schedulePostSwitchProbe(video.currentTime, 1);
      }, 350);
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState !== 'visible') return;
      if (
        interruptedByNetworkRef.current &&
        (typeof navigator === 'undefined' || navigator.onLine !== false)
      ) {
        interruptedByNetworkRef.current = false;
        wantsPlaybackRef.current = true;
        restartTvOnNetworkRecovery();
      }
    };

    const conn = getTvNetworkConnection();
    window.addEventListener('online', handleNetworkTransition);
    window.addEventListener('offline', handleOffline);
    conn?.addEventListener?.('change', handleNetworkTransition);
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      window.clearInterval(watchdog);
      window.removeEventListener('online', handleNetworkTransition);
      window.removeEventListener('offline', handleOffline);
      conn?.removeEventListener?.('change', handleNetworkTransition);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [clearReconnectState, scheduleTvReconnect, startChannelPlayback]);

  const handleTogglePlayPause = useCallback(() => {
    const video = videoRef.current;
    if (!video) return;

    if (playbackState === 'playing' || playbackState === 'connecting') {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      playSeqRef.current += 1;
      video.pause();
      setPlaybackState('paused');
      return;
    }

    if (
      playbackState === 'paused' &&
      !video.error &&
      !video.ended &&
      (video.currentSrc || hlsRef.current)
    ) {
      wantsPlaybackRef.current = true;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      onBeforePlayTv();
      setPlaybackState('connecting');
      video.play().catch(() => {
        void startChannelPlayback(activeChannel);
      });
      return;
    }

    void startChannelPlayback(activeChannel);
  }, [activeChannel, clearReconnectState, onBeforePlayTv, playbackState, startChannelPlayback]);

  const scrollToPlayer = useCallback(() => {
    if (isFullscreen || isTheaterFullscreen) return;
    requestAnimationFrame(() => {
      stageRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    });
  }, [isFullscreen, isTheaterFullscreen]);

  const handleSelectChannelFromList = useCallback(
    (channel: TvChannel) => {
      scrollToPlayer();
      void startChannelPlayback(channel);
    },
    [scrollToPlayer, startChannelPlayback]
  );

  const handleToggleFullscreen = useCallback(async () => {
    const stage = stageRef.current as
      | (HTMLDivElement & { webkitRequestFullscreen?: () => Promise<void> | void })
      | null;
    const video = videoRef.current as
      | (HTMLVideoElement & {
          webkitEnterFullscreen?: () => void;
        })
      | null;
    const doc = document as Document & {
      webkitFullscreenElement?: Element | null;
      webkitExitFullscreen?: () => Promise<void> | void;
    };

    if (isTheaterFullscreen) {
      setIsTheaterFullscreen(false);
      if (wantsPlaybackRef.current) {
        resumeTvAfterFullscreenExit();
      }
      return;
    }

    if (doc.fullscreenElement || doc.webkitFullscreenElement) {
      if (typeof doc.exitFullscreen === 'function') {
        await doc.exitFullscreen().catch(() => {});
      } else if (typeof doc.webkitExitFullscreen === 'function') {
        await Promise.resolve(doc.webkitExitFullscreen()).catch(() => {});
      }
      if (wantsPlaybackRef.current) {
        resumeTvAfterFullscreenExit();
      }
      return;
    }

    if (stage && typeof stage.requestFullscreen === 'function') {
      try {
        await stage.requestFullscreen();
        return;
      } catch {
        // Fallback to WebKit / theater fullscreen
      }
    } else if (stage && typeof stage.webkitRequestFullscreen === 'function') {
      try {
        await Promise.resolve(stage.webkitRequestFullscreen());
        return;
      } catch {
        // Fallback to iOS / theater fullscreen
      }
    }

    if (
      video &&
      typeof video.webkitEnterFullscreen === 'function' &&
      video.readyState >= 1
    ) {
      try {
        video.webkitEnterFullscreen();
        return;
      } catch {
        // Fallback to in-app theater fullscreen
      }
    }

    setIsTheaterFullscreen(true);
  }, [isTheaterFullscreen, resumeTvAfterFullscreenExit]);

  const handleOpenAirPlay = useCallback(() => {
    const video = videoRef.current as
      | (HTMLVideoElement & { webkitShowPlaybackTargetPicker?: () => void })
      | null;
    video?.webkitShowPlaybackTargetPicker?.();
  }, []);

  const handleAddSingleSource = (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValidStreamUrl(singleUrl)) {
      setImportNotice({ type: 'err', text: '请输入有效的 http:// 或 https:// 直播流地址' });
      return;
    }
    const channel = createCustomTvChannel(singleName, singleUrl);
    if (!channel) {
      setImportNotice({ type: 'err', text: '直播地址格式无效' });
      return;
    }
    const next = [
      channel,
      ...customChannels.filter((c) => c.streamUrl !== channel.streamUrl),
    ];
    setCustomChannels(next);
    saveCustomTvChannels(next);
    setSingleName('');
    setSingleUrl('');
    setCategoryFilter('自定义源');
    setImportNotice({ type: 'ok', text: `已添加频道「${channel.name}」` });
    scrollToPlayer();
    void startChannelPlayback(channel);
  };

  const handleImportM3uText = () => {
    const parsed = parseM3uText(m3uText);
    if (parsed.length === 0) {
      setImportNotice({
        type: 'err',
        text: '未识别到有效直播地址，请确认包含 http(s):// 的 .m3u / .m3u8 链接',
      });
      return;
    }
    const existingUrls = new Set(customChannels.map((c) => c.streamUrl));
    const added = parsed.filter((c) => !existingUrls.has(c.streamUrl));
    const next = [...added, ...customChannels];
    setCustomChannels(next);
    saveCustomTvChannels(next);
    setM3uText('');
    setCategoryFilter('自定义源');
    setImportNotice({
      type: 'ok',
      text:
        added.length > 0
          ? `成功导入 ${added.length} 个自定义频道`
          : `列表中 ${parsed.length} 个地址已存在，未重复导入`,
    });
  };

  const handleUploadM3uFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const content = await file.text();
      const parsed = parseM3uText(content);
      if (parsed.length === 0) {
        setImportNotice({ type: 'err', text: '所选文件中未找到有效 http(s) 直播地址' });
        return;
      }
      const existingUrls = new Set(customChannels.map((c) => c.streamUrl));
      const added = parsed.filter((c) => !existingUrls.has(c.streamUrl));
      const next = [...added, ...customChannels];
      setCustomChannels(next);
      saveCustomTvChannels(next);
      setCategoryFilter('自定义源');
      setImportNotice({
        type: 'ok',
        text: `已从「${file.name}」导入 ${added.length} 个频道`,
      });
    } catch {
      setImportNotice({ type: 'err', text: '读取 M3U 文件失败，请检查文件格式' });
    }
  };

  const handleDeleteCustomChannel = (channelId: string) => {
    const next = customChannels.filter((c) => c.id !== channelId);
    setCustomChannels(next);
    saveCustomTvChannels(next);
    if (activeChannel.id === channelId) {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      stopVideoElement();
      setPlaybackState('idle');
      setActiveChannel(next[0] || CURATED_TV_CHANNELS[0]);
    }
  };

  const handleClearCustomChannels = () => {
    const subOnly = customChannels.filter((c) => Boolean(c.subscriptionId));
    setCustomChannels(subOnly);
    saveCustomTvChannels(subOnly);
    if (activeChannel.isCustom && !activeChannel.subscriptionId) {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      stopVideoElement();
      setPlaybackState('idle');
      setActiveChannel(subOnly[0] || CURATED_TV_CHANNELS[0]);
    }
    setImportNotice({ type: 'ok', text: '已清空手添自定义频道（保留订阅源）' });
  };

  const refreshSubscription = useCallback(
    async (sub: TvM3uSubscription, quiet = false): Promise<boolean> => {
      if (refreshingSubIdsRef.current.has(sub.id)) return false;
      refreshingSubIdsRef.current.add(sub.id);
      setRefreshingSubIds(Array.from(refreshingSubIdsRef.current));

      try {
        const res = await fetch('/api/tv/fetch-m3u', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ url: sub.url }),
        });
        const data = await res.json().catch(() => null);
        if (!res.ok || !data || typeof data.text !== 'string') {
          throw new Error(data?.error || `服务器返回 HTTP ${res.status}`);
        }

        const parsed = parseM3uText(data.text, {
          subscriptionId: sub.id,
          subscriptionName: sub.name,
          sourceUrl: sub.url,
        });
        if (parsed.length === 0) {
          throw new Error('未在订阅地址中解析到有效 http(s) 直播流');
        }

        const now = Date.now();
        setCustomChannels((prev) => {
          const manual = prev.filter((c) => !c.subscriptionId);
          const others = prev.filter((c) => c.subscriptionId && c.subscriptionId !== sub.id);
          const next = [...manual, ...parsed, ...others];
          saveCustomTvChannels(next);
          return next;
        });

        setActiveChannel((prev) => {
          if (prev.subscriptionId !== sub.id) return prev;
          return (
            parsed.find((c) => c.id === prev.id) ||
            parsed.find((c) => c.name === prev.name) ||
            parsed[0] ||
            prev
          );
        });

        setSubscriptions((prev) => {
          const next = prev.map((item) =>
            item.id === sub.id
              ? { ...item, lastUpdatedAt: now, channelCount: parsed.length, lastError: null }
              : item
          );
          subscriptionsRef.current = next;
          saveTvSubscriptions(next);
          return next;
        });

        if (!quiet) {
          const httpCount = parsed.filter((c) => c.streamUrl.startsWith('http://')).length;
          const isHttpsPage =
            typeof window !== 'undefined' && window.location.protocol === 'https:';
          const mixedHint =
            isHttpsPage && httpCount > 0
              ? `（其中 ${httpCount} 路为 http:// 流，公网流将自动中转播放；内网 IP 请用安卓端）`
              : '';
          setImportNotice({
            type: 'ok',
            text: `已更新「${sub.name}」，共 ${parsed.length} 个频道${mixedHint}`,
          });
        }
        return true;
      } catch (err) {
        const msg = err instanceof Error ? err.message : '拉取订阅失败';
        setSubscriptions((prev) => {
          const next = prev.map((item) =>
            item.id === sub.id ? { ...item, lastError: msg } : item
          );
          subscriptionsRef.current = next;
          saveTvSubscriptions(next);
          return next;
        });
        if (!quiet) {
          setImportNotice({ type: 'err', text: `更新「${sub.name}」失败：${msg}` });
        }
        return false;
      } finally {
        refreshingSubIdsRef.current.delete(sub.id);
        setRefreshingSubIds(Array.from(refreshingSubIdsRef.current));
      }
    },
    []
  );

  // Auto-refresh due M3U subscriptions when opening TV theater
  useEffect(() => {
    const now = Date.now();
    const due = subscriptionsRef.current.filter((sub) => {
      if (sub.refreshIntervalHours <= 0) return false;
      const intervalMs = sub.refreshIntervalHours * 3_600_000;
      return !sub.lastUpdatedAt || now - sub.lastUpdatedAt >= intervalMs;
    });
    due.forEach((sub) => {
      void refreshSubscription(sub, true);
    });
  }, [refreshSubscription]);

  const handleAddSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    const normalizedUrl = normalizeStreamUrl(subUrl);
    if (!normalizedUrl) {
      setImportNotice({ type: 'err', text: '请输入有效的 http:// 或 https:// 订阅地址' });
      return;
    }
    const id = subscriptionIdForUrl(normalizedUrl);
    const cleanName = (subName.trim() || defaultSubscriptionName(normalizedUrl)).slice(0, 40);
    const existing = subscriptionsRef.current.find((s) => s.id === id);
    const upserted: TvM3uSubscription = {
      id,
      name: cleanName,
      url: normalizedUrl,
      refreshIntervalHours: subIntervalHours,
      lastUpdatedAt: existing?.lastUpdatedAt || 0,
      channelCount: existing?.channelCount || 0,
      lastError: null,
    };
    const nextSubs = [upserted, ...subscriptionsRef.current.filter((s) => s.id !== id)];
    subscriptionsRef.current = nextSubs;
    setSubscriptions(nextSubs);
    saveTvSubscriptions(nextSubs);

    const ok = await refreshSubscription(upserted, false);
    if (ok) {
      setSubName('');
      setSubUrl('');
      setCategoryFilter('自定义源');
    }
  };

  const handleRefreshAllSubscriptions = async () => {
    const list = subscriptionsRef.current;
    if (list.length === 0) return;
    if (list.length === 1) {
      const ok = await refreshSubscription(list[0], false);
      if (ok) setCategoryFilter('自定义源');
      return;
    }
    const results = await Promise.all(list.map((sub) => refreshSubscription(sub, true)));
    const okCount = results.filter(Boolean).length;
    setImportNotice({
      type: okCount > 0 ? 'ok' : 'err',
      text: `已同步 ${okCount}/${list.length} 个 M3U 订阅源`,
    });
    if (okCount > 0) setCategoryFilter('自定义源');
  };

  const handleCycleSubInterval = (subId: string) => {
    setSubscriptions((prev) => {
      const next = prev.map((s) =>
        s.id === subId
          ? { ...s, refreshIntervalHours: getNextIntervalHours(s.refreshIntervalHours) }
          : s
      );
      subscriptionsRef.current = next;
      saveTvSubscriptions(next);
      return next;
    });
  };

  const handleDeleteSubscription = (subId: string) => {
    const target = subscriptionsRef.current.find((s) => s.id === subId);
    const nextSubs = subscriptionsRef.current.filter((s) => s.id !== subId);
    subscriptionsRef.current = nextSubs;
    setSubscriptions(nextSubs);
    saveTvSubscriptions(nextSubs);

    const nextChannels = customChannels.filter((c) => c.subscriptionId !== subId);
    setCustomChannels(nextChannels);
    saveCustomTvChannels(nextChannels);

    if (activeChannel.subscriptionId === subId) {
      wantsPlaybackRef.current = false;
      interruptedByNetworkRef.current = false;
      clearReconnectState();
      stopVideoElement();
      setPlaybackState('idle');
      setActiveChannel(nextChannels[0] || CURATED_TV_CHANNELS[0]);
    }
    if (target) {
      setImportNotice({ type: 'ok', text: `已移除订阅「${target.name}」及其频道` });
    }
  };

  const statusText =
    playbackState === 'playing'
      ? '直播中'
      : playbackState === 'connecting'
        ? '缓冲中'
        : playbackState === 'paused'
          ? '已暂停'
          : playbackState === 'error'
            ? '播放失败'
            : '待播放';

  return (
    <section aria-label="华语电视直播" className="w-full min-w-0 space-y-6 pt-4 pb-8 md:pt-7">
      {/* Page Title & Quick Action */}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <div className="text-xs font-medium text-[#5A606D] dark:text-[#9CA3AF]">
            <span>华语电视直播</span>
            <span aria-hidden="true" className="mx-1.5">·</span>
            <span className="tabular-nums">{allChannels.length} 个频道</span>
            <span aria-hidden="true" className="mx-1.5">·</span>
            <span>客户端直连省流</span>
          </div>
          <h1 className="font-serif-editorial mt-1.5 text-[clamp(1.35rem,2.1vw,1.95rem)] font-bold tracking-tight text-[#18191C] text-balance dark:text-[#F5F2EB]">
            公共电视与自定义 M3U 剧场
          </h1>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {subscriptions.length > 0 && (
            <button
              type="button"
              disabled={refreshingSubIds.length > 0}
              onClick={() => void handleRefreshAllSubscriptions()}
              className="ios-glass-control flex min-h-[44px] items-center gap-2 rounded-full px-4 py-2 text-xs font-semibold text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 disabled:opacity-60 dark:text-[#F5F2EB]"
            >
              <RefreshCw
                className={`h-4 w-4 text-[#E13B2B] ${refreshingSubIds.length > 0 ? 'animate-spin' : ''}`}
                aria-hidden="true"
              />
              <span>{refreshingSubIds.length > 0 ? '订阅更新中...' : '更新订阅'}</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => {
              setImportOpen((prev) => !prev);
              setImportNotice(null);
            }}
            className="ios-glass-control flex min-h-[44px] items-center gap-2 rounded-full px-4 py-2 text-xs font-semibold text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
          >
            {importOpen ? (
              <>
                <X className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                <span>收起导入面板</span>
              </>
            ) : (
              <>
                <Plus className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                <span>添加 / 导入直播源</span>
              </>
            )}
          </button>
        </div>
      </div>

      {!importOpen && importNotice && (
        <div className="ios-glass-card flex items-center justify-between gap-3 rounded-2xl px-4 py-3">
          <p
            className={`text-xs font-medium ${
              importNotice.type === 'ok'
                ? 'text-[#0F766E] dark:text-[#5EEAD4]'
                : 'text-[#DC2626] dark:text-[#F87171]'
            }`}
          >
            {importNotice.text}
          </p>
          <button
            type="button"
            onClick={() => setImportNotice(null)}
            aria-label="关闭提示"
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#5A606D] hover:bg-black/5 dark:text-[#9CA3AF] dark:hover:bg-white/10"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      )}

      {/* Collapsible Custom M3U Subscription / Stream Importer */}
      {importOpen && (
        <div className="ios-glass-card rounded-[28px] p-4 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-black/[0.06] pb-3.5 dark:border-white/[0.08]">
            <div>
              <h2 className="text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                导入个人电视直播源与 M3U 订阅
              </h2>
              <p className="mt-0.5 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                配置保存在本地；远程订阅会在每次拉取时覆盖替换旧失效链接。
              </p>
            </div>
            <div className="ios-glass-inset flex items-center gap-1 overflow-x-auto rounded-full p-1">
              <button
                type="button"
                onClick={() => {
                  setImportMode('sub');
                  setImportNotice(null);
                }}
                className={`min-h-[36px] rounded-full px-3.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                  importMode === 'sub'
                    ? 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                    : 'text-[#5A606D] dark:text-[#9CA3AF]'
                }`}
              >
                M3U 订阅
              </button>
              <button
                type="button"
                onClick={() => {
                  setImportMode('single');
                  setImportNotice(null);
                }}
                className={`min-h-[36px] rounded-full px-3.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                  importMode === 'single'
                    ? 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                    : 'text-[#5A606D] dark:text-[#9CA3AF]'
                }`}
              >
                单条地址
              </button>
              <button
                type="button"
                onClick={() => {
                  setImportMode('m3u');
                  setImportNotice(null);
                }}
                className={`min-h-[36px] rounded-full px-3.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                  importMode === 'm3u'
                    ? 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                    : 'text-[#5A606D] dark:text-[#9CA3AF]'
                }`}
              >
                M3U 文本 / 文件
              </button>
            </div>
          </div>

          {importMode === 'sub' ? (
            <div className="mt-4 space-y-4">
              <form onSubmit={(e) => void handleAddSubscription(e)} className="grid grid-cols-1 gap-3 sm:grid-cols-[1fr_1.6fr_auto]">
                <input
                  type="text"
                  value={subName}
                  onChange={(e) => setSubName(e.target.value)}
                  placeholder="订阅名称（可选，如 常用电视源）"
                  aria-label="订阅名称"
                  className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/70 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
                />
                <input
                  type="url"
                  value={subUrl}
                  onChange={(e) => setSubUrl(e.target.value)}
                  placeholder="自动更新的 M3U 订阅链接（http(s)://...）"
                  aria-label="M3U 订阅链接"
                  required
                  className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/70 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
                />
                <button
                  type="submit"
                  className="ios-glass-btn-primary min-h-[44px] rounded-2xl px-5 text-sm font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-95"
                >
                  保存并拉取
                </button>
              </form>

              <div className="flex flex-wrap items-center gap-2">
                <span className="text-xs text-[#5A606D] dark:text-[#9CA3AF]">自动更新频率：</span>
                {SUBSCRIPTION_INTERVAL_OPTIONS.map((opt) => (
                  <button
                    key={opt.hours}
                    type="button"
                    onClick={() => setSubIntervalHours(opt.hours)}
                    className={`min-h-[34px] rounded-full px-3 text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                      subIntervalHours === opt.hours
                        ? 'ios-glass-btn-primary text-white'
                        : 'ios-glass-control text-[#3F4554] dark:text-[#C4CCD9]'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>

              {subscriptions.length > 0 && (
                <div className="space-y-2 border-t border-black/[0.06] pt-3.5 dark:border-white/[0.08]">
                  <div className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                    已保存订阅 ({subscriptions.length})
                  </div>
                  {subscriptions.map((sub) => {
                    const isBusy = refreshingSubIds.includes(sub.id);
                    return (
                      <div
                        key={sub.id}
                        className="ios-glass-inset flex flex-wrap items-center justify-between gap-2 rounded-2xl px-3.5 py-2.5"
                      >
                        <div className="min-w-0 flex-1">
                          <div className="truncate text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                            {sub.name}
                          </div>
                          <div className="mt-0.5 truncate text-[11px] text-[#5A606D] dark:text-[#9CA3AF]">
                            {sub.channelCount} 个频道 · {formatRelativeUpdateTime(sub.lastUpdatedAt)}
                          </div>
                          {sub.lastError && (
                            <div className="mt-0.5 truncate text-[11px] text-[#DC2626] dark:text-[#F87171]">
                              上次失败：{sub.lastError}
                            </div>
                          )}
                        </div>
                        <div className="flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => handleCycleSubInterval(sub.id)}
                            className="ios-glass-control min-h-[36px] rounded-full px-3 text-[11px] font-medium text-[#18191C] whitespace-nowrap shrink-0 dark:text-[#F5F2EB]"
                          >
                            {getIntervalLabel(sub.refreshIntervalHours)}
                          </button>
                          <button
                            type="button"
                            disabled={isBusy}
                            onClick={() => void refreshSubscription(sub, false)}
                            aria-label={`刷新 ${sub.name}`}
                            className="flex h-9 w-9 items-center justify-center rounded-full text-[#E13B2B] hover:bg-[#E13B2B]/10 disabled:opacity-50"
                          >
                            <RefreshCw className={`h-4 w-4 ${isBusy ? 'animate-spin' : ''}`} aria-hidden="true" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleDeleteSubscription(sub.id)}
                            aria-label={`删除 ${sub.name}`}
                            className="flex h-9 w-9 items-center justify-center rounded-full text-[#5A606D] hover:bg-[#DC2626]/10 hover:text-[#DC2626] dark:text-[#9CA3AF] dark:hover:text-[#F87171]"
                          >
                            <Trash2 className="h-4 w-4" aria-hidden="true" />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          ) : importMode === 'single' ? (
            <form onSubmit={handleAddSingleSource} className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-[1fr_1.6fr_auto]">
              <input
                type="text"
                value={singleName}
                onChange={(e) => setSingleName(e.target.value)}
                placeholder="频道名称（可选，如 CCTV-13）"
                aria-label="频道名称"
                className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/70 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
              />
              <input
                type="url"
                value={singleUrl}
                onChange={(e) => setSingleUrl(e.target.value)}
                placeholder="直播流地址（https://.../playlist.m3u8）"
                aria-label="直播流地址"
                required
                className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/70 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
              />
              <button
                type="submit"
                className="ios-glass-btn-primary min-h-[44px] rounded-2xl px-5 text-sm font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-95"
              >
                添加并播放
              </button>
            </form>
          ) : (
            <div className="mt-4 space-y-3">
              <textarea
                rows={4}
                value={m3uText}
                onChange={(e) => setM3uText(e.target.value)}
                placeholder={'粘贴 #EXTM3U 文本或每行一个 .m3u8 地址，例如：\n#EXTINF:-1,央视新闻\nhttps://example.com/live.m3u8'}
                aria-label="粘贴 M3U 播放列表内容"
                className="w-full rounded-2xl border border-black/10 bg-white/70 p-3.5 font-mono text-xs leading-relaxed text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
              />
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex flex-wrap items-center gap-2.5">
                  <button
                    type="button"
                    onClick={handleImportM3uText}
                    className="ios-glass-btn-primary min-h-[44px] rounded-full px-5 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-95"
                  >
                    解析并导入列表
                  </button>
                  <label className="ios-glass-control flex min-h-[44px] cursor-pointer items-center gap-2 rounded-full px-4 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 dark:text-[#F5F2EB]">
                    <FileUp className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                    <span>选择 .m3u / .m3u8 文件</span>
                    <input
                      type="file"
                      accept=".m3u,.m3u8,.txt,audio/x-mpegurl,application/vnd.apple.mpegurl"
                      onChange={handleUploadM3uFile}
                      className="sr-only"
                    />
                  </label>
                </div>

                {customChannels.some((c) => !c.subscriptionId) && (
                  <button
                    type="button"
                    onClick={handleClearCustomChannels}
                    className="flex min-h-[44px] items-center gap-1.5 rounded-full px-3 text-xs font-medium text-[#DC2626] hover:bg-[#DC2626]/10 whitespace-nowrap shrink-0 dark:text-[#F87171]"
                  >
                    <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>
                      清空手添源 ({customChannels.filter((c) => !c.subscriptionId).length})
                    </span>
                  </button>
                )}
              </div>
            </div>
          )}

          {importNotice && (
            <p
              className={`mt-3 text-xs font-medium ${
                importNotice.type === 'ok'
                  ? 'text-[#0F766E] dark:text-[#5EEAD4]'
                  : 'text-[#DC2626] dark:text-[#F87171]'
              }`}
            >
              {importNotice.text}
            </p>
          )}
        </div>
      )}

      {/* Main Split Theater + Channel Directory */}
      <div className="grid w-full min-w-0 grid-cols-1 gap-5 lg:grid-cols-[minmax(0,1.55fr)_minmax(330px,1fr)] xl:grid-cols-[minmax(0,1.65fr)_minmax(380px,1fr)] lg:items-start">
        {/* Left: Adaptive 16:9 Video Theater + Channel Details */}
        <div className="w-full min-w-0 space-y-4">
          <div
            ref={stageRef}
            className={
              isTheaterFullscreen
                ? 'fixed inset-0 z-[100] flex flex-col justify-between bg-black pt-[env(safe-area-inset-top)] pb-[env(safe-area-inset-bottom)]'
                : isFullscreen
                  ? 'flex h-full w-full flex-col justify-between bg-black'
                  : 'relative mx-auto w-full scroll-mt-16 overflow-hidden rounded-[28px] border border-black/10 bg-[#0B0D12] shadow-lg md:scroll-mt-24 dark:border-white/10'
            }
          >
            <div
              className={
                fullscreenActive
                  ? 'relative flex min-h-0 w-full flex-1 items-center justify-center bg-black'
                  : 'relative aspect-video max-h-[min(66dvh,560px)] w-full bg-black'
              }
            >
              <video
                ref={videoRef}
                playsInline
                x-webkit-airplay="allow"
                onClick={handleTogglePlayPause}
                onWaiting={() => {
                  if (wantsPlaybackRef.current) {
                    if (playbackState === 'playing') {
                      stalledEventRef.current = true;
                    }
                    if (playbackState === 'playing' || playbackState === 'connecting') {
                      setPlaybackState('connecting');
                    }
                  }
                }}
                onStalled={() => {
                  if (wantsPlaybackRef.current && playbackState === 'playing') {
                    stalledEventRef.current = true;
                  }
                }}
                onTimeUpdate={(e) => {
                  const vid = e.currentTarget;
                  if (Math.abs(vid.currentTime - lastVideoTimeRef.current) > 0.05) {
                    lastVideoTimeRef.current = vid.currentTime;
                    lastProgressTimeRef.current = Date.now();
                    stalledEventRef.current = false;
                  }
                }}
                onPlaying={() => {
                  lastProgressTimeRef.current = Date.now();
                  interruptedByNetworkRef.current = false;
                  stalledEventRef.current = false;
                  clearReconnectState();
                  setPlaybackState('playing');
                  setErrorMsg(null);
                }}
                onPause={(e) => {
                  if (!wantsPlaybackRef.current) {
                    setPlaybackState((prev) => (prev === 'idle' || prev === 'error' ? prev : 'paused'));
                    return;
                  }
                  const vid = e.currentTarget;
                  if (isNativeVideoFullscreenRef.current) {
                    return;
                  }
                  if (
                    Date.now() < fullscreenExitGraceUntilRef.current &&
                    fullscreenGraceRetriesRef.current < 2
                  ) {
                    fullscreenGraceRetriesRef.current += 1;
                    resumeTvAfterFullscreenExit(false);
                    return;
                  }
                  const networkPaused =
                    vid.error ||
                    vid.ended ||
                    stalledEventRef.current ||
                    Date.now() - lastNetworkChangeAtRef.current < 6000 ||
                    (typeof navigator !== 'undefined' && navigator.onLine === false);
                  if (networkPaused) {
                    scheduleTvReconnect('网络切换或波动导致中断，正在自动重连…');
                    return;
                  }
                  setPlaybackState((prev) => (prev === 'idle' || prev === 'error' ? prev : 'paused'));
                }}
                onEnded={() => {
                  if (wantsPlaybackRef.current) {
                    scheduleTvReconnect('直播信号意外断开，正在自动重连…');
                    return;
                  }
                  setPlaybackState('paused');
                }}
                onError={() => {
                  const mixedPrivate =
                    isTvMixedHttpBlocked(activeChannel.streamUrl) &&
                    isPrivateOrLocalTvHost(activeChannel.streamUrl);
                  if (!tvProxyUsedRef.current && !isPrivateOrLocalTvHost(activeChannel.streamUrl) && wantsPlaybackRef.current) {
                    void startChannelPlayback(activeChannel, true, true);
                    return;
                  }
                  if (wantsPlaybackRef.current && !mixedPrivate) {
                    scheduleTvReconnect('视频流连接中断，正在自动重连…');
                    return;
                  }
                  wantsPlaybackRef.current = false;
                  clearReconnectState();
                  setPlaybackState('error');
                  setErrorMsg(
                    mixedPrivate
                      ? '局域网内网 HTTP 源无法在 HTTPS 页面或公网中转，请使用 Android 端或在局域网以 HTTP 访问'
                      : '视频加载失败，可能是直播流暂时离线或浏览器不兼容当前格式'
                  );
                }}
                className="h-full w-full cursor-pointer object-contain"
              />

              {/* Idle / Connecting / Error Overlay */}
              {playbackState !== 'playing' && (
                <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center bg-gradient-to-t from-black/80 via-black/45 to-black/30 p-6 text-center text-[#F5F2EB]">
                  {playbackState === 'connecting' ? (
                    <>
                      <RefreshCw className="h-8 w-8 animate-spin text-[#E13B2B]" aria-hidden="true" />
                      <p className="mt-3 text-sm font-medium">正在连接「{activeChannel.name}」...</p>
                    </>
                  ) : playbackState === 'error' ? (
                    <>
                      <Tv className="h-8 w-8 text-[#F87171]" aria-hidden="true" />
                      <p className="mt-3 text-sm font-semibold">无法播放此频道</p>
                      <p className="mt-1.5 max-w-md text-xs leading-relaxed text-white/75">
                        {errorMsg || '请尝试重试或切换其他公开频道'}
                      </p>
                      <button
                        type="button"
                        onClick={() => void startChannelPlayback(activeChannel)}
                        className="pointer-events-auto ios-glass-btn-primary mt-4 min-h-[44px] rounded-full px-5 text-xs font-semibold text-white"
                      >
                        重新连接
                      </button>
                    </>
                  ) : (
                    <>
                      <button
                        type="button"
                        onClick={() => void startChannelPlayback(activeChannel)}
                        aria-label={`播放 ${activeChannel.name}`}
                        className="pointer-events-auto flex h-16 w-16 items-center justify-center rounded-full bg-[#E13B2B] text-white shadow-xl transition-transform hover:scale-105 active:scale-95"
                      >
                        <Play className="ml-0.5 h-7 w-7 fill-current" aria-hidden="true" />
                      </button>
                      <p className="mt-3 text-sm font-semibold">{activeChannel.name}</p>
                      <p className="mt-1 text-xs text-white/75">{activeChannel.subtitle}</p>
                    </>
                  )}
                </div>
              )}
            </div>

            {/* Theater Control Strip */}
            <div className="flex items-center justify-between gap-2 border-t border-white/10 bg-[#12151C]/95 px-2.5 py-2 text-[#F5F2EB] sm:px-4">
              <div className="flex min-w-0 items-center gap-1">
                <button
                  type="button"
                  onClick={handleTogglePlayPause}
                  aria-label={
                    playbackState === 'playing' || playbackState === 'connecting'
                      ? '暂停电视播放'
                      : '开始电视播放'
                  }
                  className="flex h-11 w-11 items-center justify-center rounded-full text-[#F5F2EB] transition-colors hover:bg-white/10"
                >
                  {playbackState === 'playing' || playbackState === 'connecting' ? (
                    <Pause className="h-5 w-5" aria-hidden="true" />
                  ) : (
                    <Play className="ml-0.5 h-5 w-5" aria-hidden="true" />
                  )}
                </button>

                <button
                  type="button"
                  onClick={() => void startChannelPlayback(activeChannel)}
                  aria-label="刷新直播流"
                  title="刷新直播流"
                  className="flex h-11 w-11 items-center justify-center rounded-full text-white/80 transition-colors hover:bg-white/10 hover:text-white"
                >
                  <RefreshCw className="h-4 w-4" aria-hidden="true" />
                </button>

                <span className="ml-1 text-xs font-medium text-white/85 whitespace-nowrap">
                  {statusText}
                </span>
              </div>

              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => setIsMuted((prev) => !prev)}
                  aria-label={isMuted ? '取消静音' : '静音'}
                  className="flex h-11 w-11 items-center justify-center rounded-full text-white/85 transition-colors hover:bg-white/10"
                >
                  {isMuted || volume === 0 ? (
                    <VolumeX className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                  ) : (
                    <Volume2 className="h-4 w-4" aria-hidden="true" />
                  )}
                </button>
                <input
                  type="range"
                  min={0}
                  max={1}
                  step={0.05}
                  value={isMuted ? 0 : volume}
                  onChange={(e) => {
                    const next = parseFloat(e.target.value);
                    setVolume(next);
                    if (next > 0 && isMuted) setIsMuted(false);
                  }}
                  aria-label="电视音量"
                  className="studio-slider hidden w-20 sm:block"
                />

                {airplaySupported && (
                  <button
                    type="button"
                    onClick={handleOpenAirPlay}
                    aria-label="隔空投屏 (AirPlay)"
                    title="隔空投屏 (AirPlay)"
                    className="flex h-11 w-11 items-center justify-center rounded-full text-white/85 transition-colors hover:bg-white/10"
                  >
                    <Airplay className="h-4 w-4" aria-hidden="true" />
                  </button>
                )}

                <button
                  type="button"
                  onClick={() => void handleToggleFullscreen()}
                  aria-label={fullscreenActive ? '退出全屏' : '全屏观看'}
                  title={fullscreenActive ? '退出全屏' : '全屏观看'}
                  className="flex min-h-[44px] items-center gap-1.5 rounded-full bg-white/10 px-3 text-xs font-medium text-white whitespace-nowrap shrink-0 transition-colors hover:bg-white/20 active:scale-95"
                >
                  {fullscreenActive ? (
                    <>
                      <Minimize2 className="h-4 w-4 shrink-0" aria-hidden="true" />
                      <span>退出</span>
                    </>
                  ) : (
                    <>
                      <Maximize2 className="h-4 w-4 shrink-0" aria-hidden="true" />
                      <span>全屏</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>

          {/* Active Channel Editorial Info Card */}
          <div className="ios-glass-card rounded-[24px] p-5">
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs font-medium text-[#5A606D] dark:text-[#9CA3AF]">
              <span>{activeChannel.category}</span>
              <span aria-hidden="true">·</span>
              <span>{activeChannel.region}</span>
              <span aria-hidden="true">·</span>
              <span>{activeChannel.language}</span>
              {activeChannel.resolution && (
                <>
                  <span aria-hidden="true">·</span>
                  <span className="font-mono-tuner">{activeChannel.resolution}</span>
                </>
              )}
            </div>
            <h2 className="mt-1.5 text-lg font-bold text-[#18191C] dark:text-[#F5F2EB]">
              {activeChannel.name}
            </h2>
            <p className="mt-1 text-sm leading-relaxed text-[#3F4554] dark:text-[#C4CCD9]">
              {activeChannel.description || activeChannel.subtitle}
            </p>
          </div>
        </div>

        {/* Right: Channel Search, Category Tabs & Scrollable Directory */}
        <div className="ios-glass-card w-full min-w-0 rounded-[28px] p-4 sm:p-5">
          <div className="relative">
            <Search
              className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#5A606D] dark:text-[#9CA3AF]"
              aria-hidden="true"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="搜索电视频道、地区或语言..."
              aria-label="搜索电视频道"
              className="min-h-[44px] w-full rounded-2xl border border-black/10 bg-white/70 pr-3.5 pl-10 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
            />
          </div>

          {/* Interactive Category Filter Tabs */}
          <div
            role="tablist"
            aria-label="电视频道分类"
            className="no-scrollbar mt-3 flex items-center gap-1.5 overflow-x-auto pb-1"
          >
            {TV_CATEGORIES.map((tab) => {
              const selected = categoryFilter === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  role="tab"
                  aria-selected={selected}
                  onClick={() => setCategoryFilter(tab.id)}
                  className={`min-h-[38px] rounded-full px-3.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                    selected
                      ? 'ios-glass-btn-primary text-white'
                      : 'ios-glass-control text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          {/* Channel Rows */}
          <div className="mt-3 grid max-h-[clamp(320px,56dvh,640px)] grid-cols-1 gap-1.5 overflow-y-auto pr-1 sm:grid-cols-2 lg:grid-cols-1">
            {filteredChannels.length === 0 ? (
              <div className="py-10 text-center text-sm text-[#5A606D] dark:text-[#9CA3AF]">
                {categoryFilter === '自定义源'
                  ? '还没有自定义频道，点击上方「添加 / 导入直播源」即可加入。'
                  : '没有匹配的电视频道，换个关键词试试。'}
              </div>
            ) : (
              filteredChannels.map((ch) => {
                const isSelected = ch.id === activeChannel.id;
                const isLiveNow = isSelected && playbackState === 'playing';
                return (
                  <div
                    key={ch.id}
                    className={`station-row-cv flex items-center justify-between gap-2 rounded-2xl px-3 py-2 transition-colors ${
                      isSelected
                        ? 'bg-[#E13B2B]/12 dark:bg-[#E13B2B]/18'
                        : 'hover:bg-black/[0.04] dark:hover:bg-white/[0.05]'
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => handleSelectChannelFromList(ch)}
                      className="flex min-h-[44px] min-w-0 flex-1 items-center gap-3 text-left"
                    >
                      <span
                        className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${
                          isSelected
                            ? 'bg-[#E13B2B] text-white'
                            : 'ios-glass-inset text-[#3F4554] dark:text-[#C4CCD9]'
                        }`}
                      >
                        <Tv className="h-4 w-4" aria-hidden="true" />
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                          {ch.name}
                        </span>
                        <span className="mt-0.5 block truncate text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                          {ch.category} · {ch.region}
                          {ch.resolution ? ` · ${ch.resolution}` : ''}
                          {isLiveNow ? ' · 正在播放' : ''}
                        </span>
                      </span>
                    </button>

                    {ch.isCustom && (
                      <button
                        type="button"
                        onClick={() => handleDeleteCustomChannel(ch.id)}
                        aria-label={`删除 ${ch.name}`}
                        className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-[#5A606D] hover:bg-[#DC2626]/10 hover:text-[#DC2626] dark:text-[#9CA3AF] dark:hover:text-[#F87171]"
                      >
                        <Trash2 className="h-4 w-4" aria-hidden="true" />
                      </button>
                    )}
                  </div>
                );
              })
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
