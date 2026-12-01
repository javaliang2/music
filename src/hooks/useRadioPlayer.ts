import { useCallback, useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import { STATION_ARTWORK_MAP } from '../data/stationArtwork.ts';
import type { PlaybackStatus, RadioStation } from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';

const FAVORITES_KEY = 'soundisle_favorites_v1';
const RECENT_KEY = 'soundisle_recent_v1';
const VOLUME_KEY = 'soundisle_volume_v1';

const RECONNECT_WINDOW_MS = 90_000;
const RECONNECT_DELAYS_MS = [1500, 3000, 5000, 8000, 12000, 15000];
const STALL_TIMEOUT_MS = 14_000;

export type AudioSourceMode = 'radio' | 'webdav';

function readStoredIds(key: string): string[] {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((item): item is string => typeof item === 'string') : [];
  } catch {
    return [];
  }
}

export function useRadioPlayer(stations: RadioStation[]) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);
  const retryStepRef = useRef<number>(0);
  const hlsInPlaceRecoveryRef = useRef<number>(0);

  // Playback intent & bounded reconnect tracking
  const wantsPlaybackRef = useRef<boolean>(false);
  const reconnectWindowStartRef = useRef<number | null>(null);
  const reconnectAttemptRef = useRef<number>(0);
  const reconnectTimerRef = useRef<number | null>(null);
  const reconnectTickTimerRef = useRef<number | null>(null);
  const lastProgressTimeRef = useRef<number>(0);
  const lastAudioPositionRef = useRef<number>(0);
  const lastWebDavSeekRef = useRef<number>(0);

  const [sourceMode, setSourceMode] = useState<AudioSourceMode>('radio');
  const [currentStation, setCurrentStation] = useState<RadioStation | null>(null);

  // WebDAV track state
  const [currentTrack, setCurrentTrack] = useState<WebDavTrack | null>(null);
  const [webdavQueue, setWebdavQueue] = useState<WebDavTrack[]>([]);
  const [webdavSessionId, setWebdavSessionId] = useState<string | null>(null);
  const [trackCurrentTime, setTrackCurrentTime] = useState(0);
  const [trackDuration, setTrackDuration] = useState(0);

  const [status, setStatus] = useState<PlaybackStatus>('idle');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isReconnecting, setIsReconnecting] = useState(false);
  const [reconnectAttempt, setReconnectAttempt] = useState(0);
  const [reconnectSecondsLeft, setReconnectSecondsLeft] = useState(0);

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
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [sleepSecondsLeft, setSleepSecondsLeft] = useState<number | null>(null);

  // Refs synced to latest values for async timers & event handlers
  const statusRef = useRef(status);
  statusRef.current = status;
  const sourceModeRef = useRef(sourceMode);
  sourceModeRef.current = sourceMode;
  const currentStationRef = useRef(currentStation);
  currentStationRef.current = currentStation;
  const currentTrackRef = useRef(currentTrack);
  currentTrackRef.current = currentTrack;
  const webdavSessionIdRef = useRef(webdavSessionId);
  webdavSessionIdRef.current = webdavSessionId;

  const clearReconnectState = useCallback(() => {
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
  }, []);

  const destroyHls = useCallback(() => {
    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }
  }, []);

  // Mount a single DOM-attached <audio> element for higher Android/iOS background persistence
  useEffect(() => {
    const audio = document.createElement('audio');
    audio.preload = 'none';
    audio.setAttribute('playsinline', '');
    audio.setAttribute('webkit-playsinline', '');
    audio.setAttribute('x-webkit-airplay', 'allow');
    audio.style.display = 'none';
    audio.volume = volume;
    document.body.appendChild(audio);
    audioRef.current = audio;

    // Declare playback audio session on supported mobile WebKit browsers
    try {
      const nav = navigator as unknown as { audioSession?: { type: string } };
      if (nav.audioSession) {
        nav.audioSession.type = 'playback';
      }
    } catch {
      // Ignore if AudioSession API is unavailable
    }

    return () => {
      clearReconnectState();
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
      audio.pause();
      audio.removeAttribute('src');
      audio.load();
      audio.remove();
    };
  }, [clearReconnectState]);

  // Sync volume & mute
  useEffect(() => {
    if (audioRef.current) {
      audioRef.current.volume = isMuted ? 0 : volume;
    }
    try {
      localStorage.setItem(VOLUME_KEY, String(volume));
    } catch {
      // Ignore storage quota errors
    }
  }, [volume, isMuted]);

  // Real listening timer (for radio mode)
  useEffect(() => {
    if (status !== 'playing' || sourceMode !== 'radio') return;
    const interval = window.setInterval(() => {
      setElapsedSeconds((prev) => prev + 1);
    }, 1000);
    return () => window.clearInterval(interval);
  }, [status, sourceMode]);

  // Sleep timer countdown
  useEffect(() => {
    if (sleepSecondsLeft === null) return;
    if (sleepSecondsLeft <= 0) {
      wantsPlaybackRef.current = false;
      clearReconnectState();
      if (audioRef.current) {
        audioRef.current.pause();
      }
      setStatus('paused');
      setSleepSecondsLeft(null);
      return;
    }
    const timer = window.setInterval(() => {
      setSleepSecondsLeft((prev) => (prev !== null ? Math.max(0, prev - 1) : null));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [clearReconnectState, sleepSecondsLeft]);

  const startRadioPlayback = useCallback(
    (station: RadioStation, attempt = 0, cacheBust = false) => {
      const audio = audioRef.current;
      if (!audio) return;

      destroyHls();
      retryStepRef.current = attempt;
      hlsInPlaceRecoveryRef.current = 0;
      lastProgressTimeRef.current = Date.now();
      setErrorMessage(null);
      setStatus('connecting');

      const useProxy =
        attempt === 1 || station.requiresProxy || station.streamUrl.startsWith('http://');
      const isHlsStream = station.isHls || station.streamUrl.includes('.m3u8');

      let rawTarget: string;
      if (attempt === 2 && station.fallbackUrl) {
        rawTarget = station.fallbackUrl;
      } else if (useProxy && !isHlsStream) {
        rawTarget = `/api/stream?id=${encodeURIComponent(station.id)}${cacheBust ? `&t=${Date.now()}` : ''}`;
      } else {
        rawTarget = station.streamUrl;
      }

      const targetIsHls = isHlsStream || rawTarget.includes('.m3u8');

      audio.pause();
      audio.removeAttribute('src');

      if (targetIsHls && Hls.isSupported()) {
        const hls = new Hls({
          enableWorker: true,
          lowLatencyMode: false,
          maxBufferLength: 30,
          maxMaxBufferLength: 60,
          backBufferLength: 24,
          manifestLoadingTimeOut: 12000,
          manifestLoadingMaxRetry: 4,
          manifestLoadingRetryDelay: 1200,
          fragLoadingTimeOut: 12000,
          fragLoadingMaxRetry: 5,
          fragLoadingRetryDelay: 1200,
          levelLoadingTimeOut: 12000,
          levelLoadingMaxRetry: 3,
          levelLoadingRetryDelay: 1200,
        });
        hlsRef.current = hls;

        hls.on(Hls.Events.MANIFEST_PARSED, () => {
          if (!wantsPlaybackRef.current) return;
          audio.play().catch(() => {
            if (!wantsPlaybackRef.current) setStatus('paused');
          });
        });

        hls.on(Hls.Events.ERROR, (_event, data) => {
          if (!data.fatal) return;

          if (data.type === Hls.ErrorTypes.MEDIA_ERROR && hlsInPlaceRecoveryRef.current < 2) {
            hlsInPlaceRecoveryRef.current += 1;
            hls.recoverMediaError();
            return;
          }

          if (data.type === Hls.ErrorTypes.NETWORK_ERROR && hlsInPlaceRecoveryRef.current < 2) {
            hlsInPlaceRecoveryRef.current += 1;
            hls.startLoad();
            return;
          }

          if (attempt < 2 && station.fallbackUrl) {
            startRadioPlayback(station, 2, true);
            return;
          }

          destroyHls();
          if (wantsPlaybackRef.current) {
            audio.dispatchEvent(new Event('error'));
          } else {
            setStatus('error');
            setErrorMessage('该台当前 HLS 信号暂无响应，请重试或切换其他电台');
          }
        });

        hls.loadSource(rawTarget);
        hls.attachMedia(audio);
      } else {
        audio.src = rawTarget;
        audio.load();
        audio.play().catch(() => {
          // Handled by audio listeners or reconnect watchdog
        });
      }
    },
    [destroyHls]
  );

  const startWebDavPlayback = useCallback(
    (track: WebDavTrack, sessionId: string, resumeAtSeconds = 0) => {
      const audio = audioRef.current;
      if (!audio) return;

      destroyHls();
      lastProgressTimeRef.current = Date.now();
      lastWebDavSeekRef.current = resumeAtSeconds > 1 ? resumeAtSeconds : 0;
      setErrorMessage(null);
      setStatus('connecting');
      if (resumeAtSeconds <= 1) {
        setTrackCurrentTime(0);
        setTrackDuration(0);
      }

      const streamUrl = `/api/webdav/stream?session=${encodeURIComponent(
        sessionId
      )}&path=${encodeURIComponent(track.path)}`;

      audio.pause();
      audio.src = streamUrl;
      audio.load();
      audio.play().catch(() => {
        // Handled by audio event listeners
      });
    },
    [destroyHls]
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
        clearReconnectState();
        wantsPlaybackRef.current = false;
        setStatus('error');
        setErrorMessage(
          reason ||
            '网络中断超过 90 秒，自动重连已暂停；网络恢复后可点击播放继续收听'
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
            startWebDavPlayback(track, sid, lastWebDavSeekRef.current || audioRef.current?.currentTime || 0);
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

        // Rotate between direct / proxy / fallback across attempts
        const rotatedStep =
          station.fallbackUrl && nextAttempt % 3 === 0
            ? 2
            : nextAttempt % 2 === 1
              ? 1
              : 0;
        startRadioPlayback(station, rotatedStep, true);
      }, delay);
    },
    [clearReconnectState, startRadioPlayback, startWebDavPlayback]
  );

  const playNextTrackInQueue = useCallback(() => {
    if (!webdavSessionId || webdavQueue.length === 0) return;
    wantsPlaybackRef.current = true;
    clearReconnectState();
    const idx = currentTrack ? webdavQueue.findIndex((t) => t.id === currentTrack.id) : -1;
    const nextTrack = webdavQueue[(idx + 1) % webdavQueue.length];
    setCurrentTrack(nextTrack);
    startWebDavPlayback(nextTrack, webdavSessionId, 0);
  }, [clearReconnectState, currentTrack, startWebDavPlayback, webdavQueue, webdavSessionId]);

  // Attach audio element listeners
  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;

    const handlePlaying = () => {
      lastProgressTimeRef.current = Date.now();
      clearReconnectState();
      setStatus('playing');
      setErrorMessage(null);
    };

    const handleWaiting = () => {
      if (wantsPlaybackRef.current) {
        setStatus((prev) => (prev === 'playing' || prev === 'connecting' ? 'connecting' : prev));
      }
    };

    const handleStalled = () => {
      if (wantsPlaybackRef.current && statusRef.current === 'playing') {
        lastProgressTimeRef.current = Math.min(
          lastProgressTimeRef.current,
          Date.now() - STALL_TIMEOUT_MS / 2
        );
      }
    };

    const handlePause = () => {
      if (!wantsPlaybackRef.current) {
        setStatus((prev) => (prev === 'error' || prev === 'idle' ? prev : 'paused'));
      }
    };

    const handleTimeUpdate = () => {
      if (Math.abs(audio.currentTime - lastAudioPositionRef.current) > 0.05) {
        lastAudioPositionRef.current = audio.currentTime;
        lastProgressTimeRef.current = Date.now();
      }
      if (sourceModeRef.current === 'webdav') {
        setTrackCurrentTime(audio.currentTime || 0);
        if (audio.currentTime > 1) {
          lastWebDavSeekRef.current = audio.currentTime;
        }
        if (Number.isFinite(audio.duration) && audio.duration > 0) {
          setTrackDuration(audio.duration);
        }
      }
    };

    const handleLoadedMetadata = () => {
      if (sourceModeRef.current === 'webdav') {
        if (Number.isFinite(audio.duration)) {
          setTrackDuration(audio.duration);
        }
        if (lastWebDavSeekRef.current > 1 && Number.isFinite(audio.duration) && lastWebDavSeekRef.current < audio.duration - 1) {
          try {
            audio.currentTime = lastWebDavSeekRef.current;
          } catch {
            // Ignore seek before buffer ready
          }
        }
      }
    };

    const handleEnded = () => {
      if (sourceModeRef.current === 'webdav') {
        playNextTrackInQueue();
        return;
      }
      // Live radio HTTP streams sometimes close cleanly on upstream drop -> auto-reconnect!
      if (wantsPlaybackRef.current) {
        scheduleReconnect('广播信号意外断开，正在尝试自动重连');
      }
    };

    const handleError = () => {
      if (sourceModeRef.current === 'webdav') {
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
      if (
        reconnectAttemptRef.current === 0 &&
        step === 0 &&
        !station.isHls &&
        !station.streamUrl.includes('.m3u8')
      ) {
        startRadioPlayback(station, 1, true);
        return;
      }
      if (reconnectAttemptRef.current === 0 && step < 2 && station.fallbackUrl) {
        startRadioPlayback(station, 2, true);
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
    audio.addEventListener('ended', handleEnded);
    audio.addEventListener('error', handleError);

    return () => {
      audio.removeEventListener('playing', handlePlaying);
      audio.removeEventListener('waiting', handleWaiting);
      audio.removeEventListener('stalled', handleStalled);
      audio.removeEventListener('pause', handlePause);
      audio.removeEventListener('timeupdate', handleTimeUpdate);
      audio.removeEventListener('loadedmetadata', handleLoadedMetadata);
      audio.removeEventListener('ended', handleEnded);
      audio.removeEventListener('error', handleError);
    };
  }, [clearReconnectState, playNextTrackInQueue, scheduleReconnect, startRadioPlayback]);

  // Network stall watchdog + screen-off / online recovery
  useEffect(() => {
    const checkPlaybackHealth = () => {
      const audio = audioRef.current;
      if (!audio || !wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null) return;

      const now = Date.now();
      const stalledDuration = now - lastProgressTimeRef.current;

      if (statusRef.current === 'connecting' && stalledDuration > STALL_TIMEOUT_MS) {
        scheduleReconnect('连接缓冲超时，正在自动重连');
        return;
      }

      if (statusRef.current === 'playing' && !audio.paused && stalledDuration > STALL_TIMEOUT_MS) {
        scheduleReconnect('检测到播放卡顿或断流，正在自动重连');
      }
    };

    const watchdogInterval = window.setInterval(checkPlaybackHealth, 4000);

    const handleOnline = () => {
      if (!wantsPlaybackRef.current) return;
      if (reconnectTimerRef.current !== null || statusRef.current === 'error' || audioRef.current?.paused) {
        if (reconnectTimerRef.current !== null) {
          window.clearTimeout(reconnectTimerRef.current);
          reconnectTimerRef.current = null;
        }
        reconnectWindowStartRef.current = Date.now();
        if (sourceModeRef.current === 'webdav' && currentTrackRef.current && webdavSessionIdRef.current) {
          startWebDavPlayback(
            currentTrackRef.current,
            webdavSessionIdRef.current,
            lastWebDavSeekRef.current
          );
        } else if (currentStationRef.current) {
          startRadioPlayback(currentStationRef.current, 0, true);
        }
      }
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState !== 'visible') return;
      const audio = audioRef.current;
      if (!audio || !wantsPlaybackRef.current) return;

      // Re-assert playback state on screen wake if OS paused or stalled the stream
      if (audio.error || audio.ended) {
        scheduleReconnect('熄屏期间信号已断开，正在恢复播放');
      } else if (audio.paused) {
        audio.play().catch(() => {
          scheduleReconnect('唤醒后正在重新连接音频流');
        });
      }
    };

    window.addEventListener('online', handleOnline);
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      window.clearInterval(watchdogInterval);
      window.removeEventListener('online', handleOnline);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [scheduleReconnect, startRadioPlayback, startWebDavPlayback]);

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

  const playStation = useCallback(
    (station: RadioStation) => {
      if (sourceMode === 'radio' && currentStation?.id === station.id) {
        if (status === 'playing' || status === 'connecting') {
          wantsPlaybackRef.current = false;
          clearReconnectState();
          audioRef.current?.pause();
          setStatus('paused');
          setErrorMessage(null);
          return;
        }
        if (status === 'paused' && audioRef.current?.src) {
          wantsPlaybackRef.current = true;
          clearReconnectState();
          setStatus('connecting');
          audioRef.current.play().catch(() => startRadioPlayback(station, 0, true));
          return;
        }
      }

      wantsPlaybackRef.current = true;
      clearReconnectState();
      setSourceMode('radio');
      setCurrentStation(station);
      setElapsedSeconds(0);
      recordRecent(station.id);
      startRadioPlayback(station, 0);
    },
    [clearReconnectState, currentStation, recordRecent, sourceMode, startRadioPlayback, status]
  );

  const playWebDavTrack = useCallback(
    (track: WebDavTrack, queue: WebDavTrack[], sessionId: string) => {
      if (
        sourceMode === 'webdav' &&
        currentTrack?.id === track.id &&
        webdavSessionId === sessionId
      ) {
        if (status === 'playing' || status === 'connecting') {
          wantsPlaybackRef.current = false;
          clearReconnectState();
          audioRef.current?.pause();
          setStatus('paused');
          setErrorMessage(null);
          return;
        }
        if (status === 'paused' && audioRef.current?.src) {
          wantsPlaybackRef.current = true;
          clearReconnectState();
          setStatus('connecting');
          audioRef.current
            .play()
            .catch(() => startWebDavPlayback(track, sessionId, lastWebDavSeekRef.current));
          return;
        }
      }

      wantsPlaybackRef.current = true;
      clearReconnectState();
      setSourceMode('webdav');
      setCurrentTrack(track);
      setWebdavQueue(queue);
      setWebdavSessionId(sessionId);
      startWebDavPlayback(track, sessionId, 0);
    },
    [clearReconnectState, currentTrack, sourceMode, startWebDavPlayback, status, webdavSessionId]
  );

  const clearWebDavPlayback = useCallback(() => {
    wantsPlaybackRef.current = false;
    clearReconnectState();
    if (sourceMode === 'webdav') {
      audioRef.current?.pause();
      audioRef.current?.removeAttribute('src');
      setStatus('idle');
      setSourceMode('radio');
    }
    lastWebDavSeekRef.current = 0;
    setCurrentTrack(null);
    setWebdavQueue([]);
    setWebdavSessionId(null);
    setTrackCurrentTime(0);
    setTrackDuration(0);
  }, [clearReconnectState, sourceMode]);

  const togglePlayPause = useCallback(() => {
    if (sourceMode === 'webdav') {
      if (!currentTrack || !webdavSessionId) return;
      if (status === 'playing' || status === 'connecting') {
        wantsPlaybackRef.current = false;
        clearReconnectState();
        audioRef.current?.pause();
        setStatus('paused');
        setErrorMessage(null);
      } else if (status === 'paused' && audioRef.current?.src) {
        wantsPlaybackRef.current = true;
        clearReconnectState();
        setStatus('connecting');
        audioRef.current
          .play()
          .catch(() => startWebDavPlayback(currentTrack, webdavSessionId, lastWebDavSeekRef.current));
      } else {
        wantsPlaybackRef.current = true;
        clearReconnectState();
        startWebDavPlayback(currentTrack, webdavSessionId, lastWebDavSeekRef.current);
      }
      return;
    }

    if (!currentStation) return;
    if (status === 'playing' || status === 'connecting') {
      wantsPlaybackRef.current = false;
      clearReconnectState();
      audioRef.current?.pause();
      setStatus('paused');
      setErrorMessage(null);
    } else if (status === 'paused' && (audioRef.current?.src || hlsRef.current)) {
      wantsPlaybackRef.current = true;
      clearReconnectState();
      setStatus('connecting');
      audioRef.current?.play().catch(() => startRadioPlayback(currentStation, 0, true));
    } else {
      wantsPlaybackRef.current = true;
      clearReconnectState();
      setElapsedSeconds(0);
      recordRecent(currentStation.id);
      startRadioPlayback(currentStation, 0, true);
    }
  }, [
    clearReconnectState,
    currentStation,
    currentTrack,
    recordRecent,
    sourceMode,
    startRadioPlayback,
    startWebDavPlayback,
    status,
    webdavSessionId,
  ]);

  const playNext = useCallback(() => {
    if (sourceMode === 'webdav' && webdavQueue.length > 0 && webdavSessionId) {
      playNextTrackInQueue();
      return;
    }
    if (stations.length === 0) return;
    wantsPlaybackRef.current = true;
    clearReconnectState();
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : -1;
    const next = stations[(idx + 1) % stations.length];
    setCurrentStation(next);
    setElapsedSeconds(0);
    recordRecent(next.id);
    startRadioPlayback(next, 0);
  }, [
    clearReconnectState,
    currentStation,
    playNextTrackInQueue,
    recordRecent,
    sourceMode,
    startRadioPlayback,
    stations,
    webdavQueue.length,
    webdavSessionId,
  ]);

  const playPrev = useCallback(() => {
    if (sourceMode === 'webdav' && webdavQueue.length > 0 && webdavSessionId) {
      wantsPlaybackRef.current = true;
      clearReconnectState();
      const idx = currentTrack ? webdavQueue.findIndex((t) => t.id === currentTrack.id) : 0;
      const prevTrack = webdavQueue[(idx - 1 + webdavQueue.length) % webdavQueue.length];
      setCurrentTrack(prevTrack);
      startWebDavPlayback(prevTrack, webdavSessionId, 0);
      return;
    }
    if (stations.length === 0) return;
    wantsPlaybackRef.current = true;
    clearReconnectState();
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : 0;
    const prev = stations[(idx - 1 + stations.length) % stations.length];
    setCurrentStation(prev);
    setElapsedSeconds(0);
    recordRecent(prev.id);
    startRadioPlayback(prev, 0);
  }, [
    clearReconnectState,
    currentStation,
    currentTrack,
    recordRecent,
    sourceMode,
    startRadioPlayback,
    startWebDavPlayback,
    stations,
    webdavQueue,
    webdavSessionId,
  ]);

  const playRandom = useCallback(() => {
    if (stations.length === 0) return;
    wantsPlaybackRef.current = true;
    clearReconnectState();
    setSourceMode('radio');
    const pool = stations.filter((s) => s.id !== currentStation?.id);
    const list = pool.length > 0 ? pool : stations;
    const chosen = list[Math.floor(Math.random() * list.length)];
    setCurrentStation(chosen);
    setElapsedSeconds(0);
    recordRecent(chosen.id);
    startRadioPlayback(chosen, 0);
  }, [clearReconnectState, currentStation, recordRecent, startRadioPlayback, stations]);

  const seekTrack = useCallback(
    (seconds: number) => {
      if (sourceMode !== 'webdav' || !audioRef.current) return;
      const clamped = Math.max(0, Math.min(seconds, trackDuration || seconds));
      audioRef.current.currentTime = clamped;
      lastWebDavSeekRef.current = clamped;
      setTrackCurrentTime(clamped);
    },
    [sourceMode, trackDuration]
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
    setSleepSecondsLeft(minutes === null ? null : minutes * 60);
  }, []);

  // Sync Media Session API metadata & playback state for Android lock-screen & Bluetooth controls
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;

    if (sourceMode === 'webdav' && currentTrack) {
      ms.metadata = new MediaMetadata({
        title: currentTrack.title,
        artist: currentTrack.artist || '个人 WebDAV 曲库',
        album: `星海调频 · 个人曲库 (${currentTrack.extension})`,
        artwork: [
          { src: '/pwa-192x192.png', sizes: '192x192', type: 'image/png' },
          { src: '/pwa-512x512.png', sizes: '512x512', type: 'image/png' },
        ],
      });
    } else if (currentStation) {
      const stationCover =
        currentStation.artworkKey && STATION_ARTWORK_MAP[currentStation.artworkKey]
          ? STATION_ARTWORK_MAP[currentStation.artworkKey]
          : null;
      const artworkList = stationCover
        ? [
            { src: stationCover, sizes: '800x600', type: 'image/jpeg' },
            { src: '/pwa-512x512.png', sizes: '512x512', type: 'image/png' },
          ]
        : [
            { src: '/pwa-192x192.png', sizes: '192x192', type: 'image/png' },
            { src: '/pwa-512x512.png', sizes: '512x512', type: 'image/png' },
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

  // Sync seek position state for WebDAV tracks
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;
    if (typeof ms.setPositionState !== 'function') return;

    if (sourceMode === 'webdav' && Number.isFinite(trackDuration) && trackDuration > 0) {
      try {
        ms.setPositionState({
          duration: trackDuration,
          playbackRate: 1,
          position: Math.min(trackCurrentTime, trackDuration),
        });
      } catch {
        // Ignore transient position errors
      }
    }
  }, [sourceMode, trackCurrentTime, trackDuration]);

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
      if (status !== 'playing') togglePlayPause();
    });
    safeSetHandler('pause', () => {
      wantsPlaybackRef.current = false;
      clearReconnectState();
      if (status === 'playing' || status === 'connecting') {
        audioRef.current?.pause();
        setStatus('paused');
      }
    });
    safeSetHandler('stop', () => {
      wantsPlaybackRef.current = false;
      clearReconnectState();
      audioRef.current?.pause();
      setStatus('paused');
    });
    safeSetHandler('previoustrack', () => playPrev());
    safeSetHandler('nexttrack', () => playNext());

    if (sourceMode === 'webdav') {
      safeSetHandler('seekto', (details) => {
        if (typeof details.seekTime === 'number') {
          seekTrack(details.seekTime);
        }
      });
      safeSetHandler('seekbackward', (details) => {
        seekTrack(Math.max(0, trackCurrentTime - (details.seekOffset || 10)));
      });
      safeSetHandler('seekforward', (details) => {
        seekTrack(trackCurrentTime + (details.seekOffset || 10));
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
  }, [
    clearReconnectState,
    playNext,
    playPrev,
    seekTrack,
    sourceMode,
    status,
    togglePlayPause,
    trackCurrentTime,
  ]);

  return {
    sourceMode,
    currentStation,
    currentTrack,
    trackCurrentTime,
    trackDuration,
    status,
    errorMessage,
    isReconnecting,
    reconnectAttempt,
    reconnectSecondsLeft,
    volume,
    isMuted,
    favorites,
    recentIds,
    elapsedSeconds,
    sleepSecondsLeft,
    playStation,
    playWebDavTrack,
    clearWebDavPlayback,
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
