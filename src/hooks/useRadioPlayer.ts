import { useCallback, useEffect, useRef, useState } from 'react';
import Hls from 'hls.js';
import { STATION_ARTWORK_MAP } from '../data/stationArtwork.ts';
import type { PlaybackStatus, RadioStation } from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';

const FAVORITES_KEY = 'soundisle_favorites_v1';
const RECENT_KEY = 'soundisle_recent_v1';
const VOLUME_KEY = 'soundisle_volume_v1';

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

  // Initialize single audio element once
  useEffect(() => {
    const audio = new Audio();
    audio.preload = 'none';
    audio.volume = volume;
    audioRef.current = audio;

    return () => {
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
      audio.pause();
      audio.removeAttribute('src');
      audio.load();
    };
  }, []);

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
  }, [sleepSecondsLeft]);

  const destroyHls = useCallback(() => {
    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }
  }, []);

  const startRadioPlayback = useCallback(
    (station: RadioStation, attempt = 0) => {
      const audio = audioRef.current;
      if (!audio) return;

      destroyHls();
      retryStepRef.current = attempt;
      setErrorMessage(null);
      setStatus('connecting');

      const useProxy =
        attempt === 1 || station.requiresProxy || station.streamUrl.startsWith('http://');
      const rawTarget =
        attempt === 2 && station.fallbackUrl
          ? station.fallbackUrl
          : useProxy && !station.isHls && !station.streamUrl.includes('.m3u8')
            ? `/api/stream?id=${encodeURIComponent(station.id)}`
            : station.streamUrl;

      const isHlsStream = station.isHls || rawTarget.includes('.m3u8');

      audio.pause();
      audio.removeAttribute('src');

      if (isHlsStream && Hls.isSupported()) {
        const hls = new Hls({
          enableWorker: true,
          lowLatencyMode: true,
          manifestLoadingTimeOut: 9000,
          fragLoadingTimeOut: 9000,
        });
        hlsRef.current = hls;

        hls.on(Hls.Events.MANIFEST_PARSED, () => {
          audio.play().catch(() => {
            setStatus('paused');
          });
        });

        hls.on(Hls.Events.ERROR, (_event, data) => {
          if (data.fatal) {
            if (attempt < 2 && station.fallbackUrl) {
              startRadioPlayback(station, 2);
            } else {
              destroyHls();
              setStatus('error');
              setErrorMessage('该台当前 HLS 信号暂无响应，请重试或切换其他电台');
            }
          }
        });

        hls.loadSource(rawTarget);
        hls.attachMedia(audio);
      } else {
        audio.src = rawTarget;
        audio.load();
        audio.play().catch(() => {
          // Handled by audio event listeners
        });
      }
    },
    [destroyHls]
  );

  const startWebDavPlayback = useCallback(
    (track: WebDavTrack, sessionId: string) => {
      const audio = audioRef.current;
      if (!audio) return;

      destroyHls();
      setErrorMessage(null);
      setStatus('connecting');
      setTrackCurrentTime(0);
      setTrackDuration(0);

      const streamUrl = `/api/webdav/stream?session=${encodeURIComponent(
        sessionId
      )}&path=${encodeURIComponent(track.path)}`;

      audio.pause();
      audio.src = streamUrl;
      audio.load();
      audio.play().catch(() => {
        // Handled by event listeners
      });
    },
    [destroyHls]
  );

  const playNextTrackInQueue = useCallback(() => {
    if (!webdavSessionId || webdavQueue.length === 0) return;
    const idx = currentTrack ? webdavQueue.findIndex((t) => t.id === currentTrack.id) : -1;
    const nextTrack = webdavQueue[(idx + 1) % webdavQueue.length];
    setCurrentTrack(nextTrack);
    startWebDavPlayback(nextTrack, webdavSessionId);
  }, [currentTrack, startWebDavPlayback, webdavQueue, webdavSessionId]);

  // Attach audio element listeners
  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;

    const handlePlaying = () => {
      setStatus('playing');
      setErrorMessage(null);
    };

    const handleWaiting = () => {
      setStatus((prev) => (prev === 'playing' || prev === 'connecting' ? 'connecting' : prev));
    };

    const handlePause = () => {
      setStatus((prev) => (prev === 'error' || prev === 'idle' ? prev : 'paused'));
    };

    const handleTimeUpdate = () => {
      if (sourceMode === 'webdav') {
        setTrackCurrentTime(audio.currentTime || 0);
        if (Number.isFinite(audio.duration) && audio.duration > 0) {
          setTrackDuration(audio.duration);
        }
      }
    };

    const handleLoadedMetadata = () => {
      if (sourceMode === 'webdav' && Number.isFinite(audio.duration)) {
        setTrackDuration(audio.duration);
      }
    };

    const handleEnded = () => {
      if (sourceMode === 'webdav') {
        playNextTrackInQueue();
      }
    };

    const handleError = () => {
      if (sourceMode === 'webdav') {
        setStatus('error');
        setErrorMessage('该 WebDAV 音频文件无法解码或会话已失效，请检查网络或重新连接');
        return;
      }
      if (!currentStation) return;
      const step = retryStepRef.current;
      if (step === 0 && !currentStation.isHls && !currentStation.streamUrl.includes('.m3u8')) {
        startRadioPlayback(currentStation, 1);
        return;
      }
      if (step < 2 && currentStation.fallbackUrl) {
        startRadioPlayback(currentStation, 2);
        return;
      }
      setStatus('error');
      setErrorMessage('当前广播流连接超时或受区域网络限制，可切换邻近电台继续收听');
    };

    audio.addEventListener('playing', handlePlaying);
    audio.addEventListener('waiting', handleWaiting);
    audio.addEventListener('pause', handlePause);
    audio.addEventListener('timeupdate', handleTimeUpdate);
    audio.addEventListener('loadedmetadata', handleLoadedMetadata);
    audio.addEventListener('ended', handleEnded);
    audio.addEventListener('error', handleError);

    return () => {
      audio.removeEventListener('playing', handlePlaying);
      audio.removeEventListener('waiting', handleWaiting);
      audio.removeEventListener('pause', handlePause);
      audio.removeEventListener('timeupdate', handleTimeUpdate);
      audio.removeEventListener('loadedmetadata', handleLoadedMetadata);
      audio.removeEventListener('ended', handleEnded);
      audio.removeEventListener('error', handleError);
    };
  }, [currentStation, playNextTrackInQueue, sourceMode, startRadioPlayback]);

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
          audioRef.current?.pause();
          setStatus('paused');
          return;
        }
        if (status === 'paused' && audioRef.current?.src) {
          setStatus('connecting');
          audioRef.current.play().catch(() => startRadioPlayback(station, 0));
          return;
        }
      }

      setSourceMode('radio');
      setCurrentStation(station);
      setElapsedSeconds(0);
      recordRecent(station.id);
      startRadioPlayback(station, 0);
    },
    [currentStation, recordRecent, sourceMode, startRadioPlayback, status]
  );

  const playWebDavTrack = useCallback(
    (track: WebDavTrack, queue: WebDavTrack[], sessionId: string) => {
      if (
        sourceMode === 'webdav' &&
        currentTrack?.id === track.id &&
        webdavSessionId === sessionId
      ) {
        if (status === 'playing' || status === 'connecting') {
          audioRef.current?.pause();
          setStatus('paused');
          return;
        }
        if (status === 'paused' && audioRef.current?.src) {
          setStatus('connecting');
          audioRef.current.play().catch(() => startWebDavPlayback(track, sessionId));
          return;
        }
      }

      setSourceMode('webdav');
      setCurrentTrack(track);
      setWebdavQueue(queue);
      setWebdavSessionId(sessionId);
      startWebDavPlayback(track, sessionId);
    },
    [currentTrack, sourceMode, startWebDavPlayback, status, webdavSessionId]
  );

  const clearWebDavPlayback = useCallback(() => {
    if (sourceMode === 'webdav') {
      audioRef.current?.pause();
      audioRef.current?.removeAttribute('src');
      setStatus('idle');
      setSourceMode('radio');
    }
    setCurrentTrack(null);
    setWebdavQueue([]);
    setWebdavSessionId(null);
    setTrackCurrentTime(0);
    setTrackDuration(0);
  }, [sourceMode]);

  const togglePlayPause = useCallback(() => {
    if (sourceMode === 'webdav') {
      if (!currentTrack || !webdavSessionId) return;
      if (status === 'playing' || status === 'connecting') {
        audioRef.current?.pause();
        setStatus('paused');
      } else if (status === 'paused' && audioRef.current?.src) {
        setStatus('connecting');
        audioRef.current.play().catch(() => startWebDavPlayback(currentTrack, webdavSessionId));
      } else {
        startWebDavPlayback(currentTrack, webdavSessionId);
      }
      return;
    }

    if (!currentStation) return;
    if (status === 'playing' || status === 'connecting') {
      audioRef.current?.pause();
      setStatus('paused');
    } else if (status === 'paused' && (audioRef.current?.src || hlsRef.current)) {
      setStatus('connecting');
      audioRef.current?.play().catch(() => startRadioPlayback(currentStation, 0));
    } else {
      setElapsedSeconds(0);
      recordRecent(currentStation.id);
      startRadioPlayback(currentStation, 0);
    }
  }, [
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
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : -1;
    const next = stations[(idx + 1) % stations.length];
    setCurrentStation(next);
    setElapsedSeconds(0);
    recordRecent(next.id);
    startRadioPlayback(next, 0);
  }, [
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
      const idx = currentTrack ? webdavQueue.findIndex((t) => t.id === currentTrack.id) : 0;
      const prevTrack = webdavQueue[(idx - 1 + webdavQueue.length) % webdavQueue.length];
      setCurrentTrack(prevTrack);
      startWebDavPlayback(prevTrack, webdavSessionId);
      return;
    }
    if (stations.length === 0) return;
    setSourceMode('radio');
    const idx = currentStation ? stations.findIndex((s) => s.id === currentStation.id) : 0;
    const prev = stations[(idx - 1 + stations.length) % stations.length];
    setCurrentStation(prev);
    setElapsedSeconds(0);
    recordRecent(prev.id);
    startRadioPlayback(prev, 0);
  }, [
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
    setSourceMode('radio');
    const pool = stations.filter((s) => s.id !== currentStation?.id);
    const list = pool.length > 0 ? pool : stations;
    const chosen = list[Math.floor(Math.random() * list.length)];
    setCurrentStation(chosen);
    setElapsedSeconds(0);
    recordRecent(chosen.id);
    startRadioPlayback(chosen, 0);
  }, [currentStation, recordRecent, startRadioPlayback, stations]);

  const seekTrack = useCallback(
    (seconds: number) => {
      if (sourceMode !== 'webdav' || !audioRef.current) return;
      const clamped = Math.max(0, Math.min(seconds, trackDuration || seconds));
      audioRef.current.currentTime = clamped;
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
        album: `声屿调频 · 个人曲库 (${currentTrack.extension})`,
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
        album: currentStation.currentProgram || '声屿调频 · 华语音乐电台',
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

  // Register lock-screen / notification bar control handlers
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
      if (status === 'playing' || status === 'connecting') togglePlayPause();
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
      safeSetHandler('previoustrack', null);
      safeSetHandler('nexttrack', null);
      safeSetHandler('seekto', null);
      safeSetHandler('seekbackward', null);
      safeSetHandler('seekforward', null);
    };
  }, [playNext, playPrev, seekTrack, sourceMode, status, togglePlayPause, trackCurrentTime]);

  return {
    sourceMode,
    currentStation,
    currentTrack,
    trackCurrentTime,
    trackDuration,
    status,
    errorMessage,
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
