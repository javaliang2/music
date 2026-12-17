import { useEffect, useRef, useState } from 'react';
import {
  Airplay,
  AlertCircle,
  CalendarClock,
  Check,
  ChevronDown,
  Disc3,
  Heart,
  Loader2,
  Moon,
  Pause,
  Play,
  Shuffle,
  SkipBack,
  SkipForward,
  SlidersHorizontal,
  Volume2,
  VolumeX,
} from 'lucide-react';
import { resolveStationArtworkUrl } from '../data/stationArtwork.ts';
import type {
  ActiveStreamQuality,
  AudioSourceMode,
  DirectChannelReason,
  GetProgressSnapshotFn,
  SubscribeProgressFn,
} from '../hooks/useRadioPlayer.ts';
import { usePlaybackProgress } from '../hooks/useRadioPlayer.ts';
import type {
  AudioChannelMode,
  AudioSettings,
  BoostDb,
  EqPreset,
  PlaybackStatus,
  RadioStation,
} from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';
import {
  BOOST_OPTIONS,
  EQ_PRESET_CONFIGS,
  EQ_PRESET_ORDER,
  isIosDevice,
} from '../utils/audioDsp.ts';
import { FmDialScale } from './FmDialScale.tsx';
import { SpectrumVisualizer } from './SpectrumVisualizer.tsx';
import { StationArtwork } from './StationArtwork.tsx';

interface NowPlayingSheetProps {
  isOpen: boolean;
  sourceMode: AudioSourceMode;
  station: RadioStation | null;
  stations: RadioStation[];
  track: WebDavTrack | null;
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
  status: PlaybackStatus;
  errorMessage: string | null;
  isReconnecting: boolean;
  reconnectAttempt: number;
  reconnectSecondsLeft: number;
  volume: number;
  isMuted: boolean;
  isFavorite: boolean;
  sleepSecondsLeft: number | null;
  audioSettings: AudioSettings;
  channelMode: AudioChannelMode;
  directReason: DirectChannelReason;
  activeStreamQuality: ActiveStreamQuality | null;
  airplayAvailable?: boolean;
  airplayActive?: boolean;
  onEqPresetChange: (preset: EqPreset) => void;
  onBoostDbChange: (db: BoostDb) => void;
  onPreferHighQualityChange: (enabled: boolean) => void;
  onSmartIosRoutingChange: (enabled: boolean) => void;
  onClose: () => void;
  onTogglePlayPause: () => void;
  onPrev: () => void;
  onNext: () => void;
  onRandom: () => void;
  onSelectStation: (station: RadioStation) => void;
  onSeekTrack: (seconds: number) => void;
  onVolumeChange: (val: number) => void;
  onToggleMute: () => void;
  onToggleFavorite: (id: string) => void;
  onSetSleepTimer: (minutes: number | null) => void;
  onOpenDetail: () => void;
  onOpenAirPlay?: () => void;
}

function formatDuration(sec: number): string {
  const safe = Number.isFinite(sec) && sec > 0 ? Math.floor(sec) : 0;
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function ElapsedListeningTag({
  subscribeProgress,
  getProgressSnapshot,
}: {
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
}) {
  const { elapsedSeconds } = usePlaybackProgress(subscribeProgress, getProgressSnapshot);
  return (
    <>
      <span aria-hidden="true">·</span>
      <span className="font-mono-tuner text-[#E13B2B]">已听 {formatDuration(elapsedSeconds)}</span>
    </>
  );
}

interface TrackProgressScrubberProps {
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
  extension: string;
  onSeek: (seconds: number) => void;
}

function TrackProgressScrubber({
  subscribeProgress,
  getProgressSnapshot,
  extension,
  onSeek,
}: TrackProgressScrubberProps) {
  const { trackCurrentTime: currentTime, trackDuration: duration } = usePlaybackProgress(
    subscribeProgress,
    getProgressSnapshot
  );
  const trackRef = useRef<HTMLDivElement | null>(null);
  const [scrubSeconds, setScrubSeconds] = useState<number | null>(null);
  const [isScrubbing, setIsScrubbing] = useState(false);

  const safeDuration = Number.isFinite(duration) && duration > 0 ? duration : 0;
  const displayTime =
    scrubSeconds !== null
      ? Math.min(safeDuration, Math.max(0, scrubSeconds))
      : Math.min(safeDuration || currentTime, Math.max(0, currentTime));
  const progressPct =
    safeDuration > 0 ? Math.min(100, Math.max(0, (displayTime / safeDuration) * 100)) : 0;
  const remaining = safeDuration > 0 ? Math.max(0, safeDuration - displayTime) : 0;

  const computeTimeFromClientX = (clientX: number): number => {
    const el = trackRef.current;
    if (!el || safeDuration <= 0) return 0;
    const rect = el.getBoundingClientRect();
    const ratio = Math.min(1, Math.max(0, (clientX - rect.left) / Math.max(1, rect.width)));
    return ratio * safeDuration;
  };

  return (
    <div className="select-none">
      <div
        ref={trackRef}
        role="slider"
        tabIndex={safeDuration > 0 ? 0 : -1}
        aria-label="拖动调节播放进度"
        aria-valuemin={0}
        aria-valuemax={Math.round(safeDuration)}
        aria-valuenow={Math.round(displayTime)}
        onPointerDown={(e) => {
          if (safeDuration <= 0) return;
          e.currentTarget.setPointerCapture(e.pointerId);
          setIsScrubbing(true);
          setScrubSeconds(computeTimeFromClientX(e.clientX));
        }}
        onPointerMove={(e) => {
          if (!isScrubbing || safeDuration <= 0) return;
          setScrubSeconds(computeTimeFromClientX(e.clientX));
        }}
        onPointerUp={(e) => {
          if (!isScrubbing) return;
          const target = computeTimeFromClientX(e.clientX);
          setIsScrubbing(false);
          setScrubSeconds(null);
          onSeek(target);
        }}
        onPointerCancel={() => {
          setIsScrubbing(false);
          setScrubSeconds(null);
        }}
        onKeyDown={(e) => {
          if (safeDuration <= 0) return;
          if (e.key === 'ArrowRight') {
            e.preventDefault();
            onSeek(Math.min(safeDuration, displayTime + 5));
          } else if (e.key === 'ArrowLeft') {
            e.preventDefault();
            onSeek(Math.max(0, displayTime - 5));
          }
        }}
        className={`group relative flex h-8 w-full touch-none items-center ${
          safeDuration > 0 ? 'cursor-pointer' : 'cursor-default opacity-60'
        }`}
      >
        <div
          className={`relative w-full overflow-hidden rounded-full bg-black/12 transition-[height] duration-150 dark:bg-white/15 ${
            isScrubbing ? 'h-2.5' : 'h-1.5 group-hover:h-2'
          }`}
        >
          <div
            className="h-full rounded-full bg-gradient-to-r from-[#FF6B5B] to-[#E13B2B] transition-[width] duration-75"
            style={{ width: `${progressPct}%` }}
          />
        </div>
        {safeDuration > 0 && (
          <div
            className={`pointer-events-none absolute top-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-[#E13B2B] bg-white shadow-md transition-transform duration-150 dark:bg-[#F8FAFC] ${
              isScrubbing ? 'h-4.5 w-4.5 scale-110' : 'h-3.5 w-3.5 group-hover:scale-110'
            }`}
            style={{ left: `${progressPct}%` }}
          />
        )}
      </div>

      <div className="font-mono-tuner mt-0.5 flex items-center justify-between text-[11px] tabular-nums text-[#5A606D] dark:text-[#9CA3AF]">
        <span className={isScrubbing ? 'font-semibold text-[#E13B2B]' : ''}>
          {formatDuration(displayTime)}
        </span>
        <span className="ios-glass-inset rounded-md px-2 py-0.5 text-[10px] font-semibold tracking-wider text-[#374151] dark:text-[#CBD5E1]">
          {extension || 'AUDIO'}
        </span>
        <span>
          {safeDuration > 0
            ? `-${formatDuration(remaining)} / ${formatDuration(safeDuration)}`
            : '--:--'}
        </span>
      </div>
    </div>
  );
}

export function NowPlayingSheet({
  isOpen,
  sourceMode,
  station,
  stations,
  track,
  subscribeProgress,
  getProgressSnapshot,
  status,
  errorMessage,
  isReconnecting,
  reconnectAttempt,
  reconnectSecondsLeft,
  volume,
  isMuted,
  isFavorite,
  sleepSecondsLeft,
  audioSettings,
  channelMode,
  directReason,
  activeStreamQuality,
  airplayAvailable = false,
  airplayActive = false,
  onEqPresetChange,
  onBoostDbChange,
  onPreferHighQualityChange,
  onSmartIosRoutingChange,
  onClose,
  onTogglePlayPause,
  onPrev,
  onNext,
  onRandom,
  onSelectStation,
  onSeekTrack,
  onVolumeChange,
  onToggleMute,
  onToggleFavorite,
  onSetSleepTimer,
  onOpenDetail,
  onOpenAirPlay,
}: NowPlayingSheetProps) {
  const [controlsDrawerOpen, setControlsDrawerOpen] = useState(false);
  const [customSleepOpen, setCustomSleepOpen] = useState(false);
  const [customMinutes, setCustomMinutes] = useState('25');
  const dragOffsetYRef = useRef(0);
  const touchStartYRef = useRef<number | null>(null);
  const touchStartXRef = useRef<number | null>(null);
  const sheetScrollRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!isOpen) {
      dragOffsetYRef.current = 0;
      if (sheetScrollRef.current) {
        sheetScrollRef.current.style.transform = '';
        sheetScrollRef.current.style.transition = '';
      }
      return;
    }
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKey);
    return () => {
      document.body.style.overflow = prevOverflow;
      window.removeEventListener('keydown', handleKey);
    };
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const isWebDav = sourceMode === 'webdav' && track !== null;
  if (!isWebDav && !station) return null;

  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';
  const isError = status === 'error';

  const displayCodec = activeStreamQuality?.codec || station?.codec;
  const displayBitrate = activeStreamQuality?.bitrate || station?.bitrate;
  const ambientImg = !isWebDav && station ? resolveStationArtworkUrl(station) : undefined;

  const channelSummary =
    channelMode === 'enhanced'
      ? `${EQ_PRESET_CONFIGS[audioSettings.eqPreset].label}${
          audioSettings.boostDb > 0 ? ` +${audioSettings.boostDb}dB` : ''
        }`
      : directReason === 'ios-hls'
        ? '原生直出'
        : directReason === 'ios-background'
          ? '省电直出'
          : directReason === 'fallback'
            ? '备用直连'
            : '原声直出';

  const isIosHardwareVolumeOnly = isIosDevice() && channelMode === 'direct';
  const displayVolumePct = Math.round((isMuted ? 0 : volume) * 100);
  const sleepSummary =
    sleepSecondsLeft !== null ? `定时 ${Math.ceil(sleepSecondsLeft / 60)}m` : null;
  const drawerSummary = [
    isMuted
      ? '静音'
      : isIosHardwareVolumeOnly
        ? '物理音量'
        : displayVolumePct === 0
          ? '静音'
          : `${displayVolumePct}%`,
    EQ_PRESET_CONFIGS[audioSettings.eqPreset].label,
    sleepSummary,
  ]
    .filter(Boolean)
    .join(' · ');

  const activeSleepMinutesGuess =
    sleepSecondsLeft !== null ? Math.ceil(sleepSecondsLeft / 60) : null;
  const isCustomSleepActive =
    sleepSecondsLeft !== null &&
    activeSleepMinutesGuess !== null &&
    ![15, 30, 45, 60].includes(activeSleepMinutesGuess);

  const applyCustomSleep = () => {
    const parsed = parseInt(customMinutes, 10);
    if (Number.isFinite(parsed) && parsed > 0) {
      onSetSleepTimer(Math.min(240, Math.max(1, parsed)));
      setCustomSleepOpen(false);
    }
  };

  const applyDragTransform = (offsetY: number, dragging: boolean) => {
    const el = sheetScrollRef.current;
    if (!el) return;
    el.style.transition = dragging ? 'none' : 'transform 220ms cubic-bezier(0.16, 1, 0.3, 1)';
    el.style.transform = offsetY > 0 ? `translate3d(0, ${offsetY}px, 0)` : '';
  };

  const handleTouchStart = (e: React.TouchEvent) => {
    touchStartYRef.current = e.touches[0].clientY;
    touchStartXRef.current = e.touches[0].clientX;
    dragOffsetYRef.current = 0;
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (touchStartYRef.current === null) return;
    const delta = e.touches[0].clientY - touchStartYRef.current;
    if (delta > 0) {
      dragOffsetYRef.current = delta;
      applyDragTransform(delta, true);
    }
  };

  const handleHeroTouchStart = (e: React.TouchEvent) => {
    const target = e.target as HTMLElement | null;
    if (
      target?.closest('button, input, [role="slider"]') ||
      (sheetScrollRef.current && sheetScrollRef.current.scrollTop > 4)
    ) {
      return;
    }
    touchStartYRef.current = e.touches[0].clientY;
    touchStartXRef.current = e.touches[0].clientX;
    dragOffsetYRef.current = 0;
  };

  const handleHeroTouchMove = (e: React.TouchEvent) => {
    if (touchStartYRef.current === null || touchStartXRef.current === null) return;
    const dy = e.touches[0].clientY - touchStartYRef.current;
    const dx = Math.abs(e.touches[0].clientX - touchStartXRef.current);
    if (dy > 14 && dy > dx * 1.4 && (!sheetScrollRef.current || sheetScrollRef.current.scrollTop <= 4)) {
      dragOffsetYRef.current = dy;
      applyDragTransform(dy, true);
    }
  };

  const handleTouchEnd = () => {
    const offset = dragOffsetYRef.current;
    dragOffsetYRef.current = 0;
    applyDragTransform(0, false);
    if (offset > 96) {
      onClose();
    }
    touchStartYRef.current = null;
    touchStartXRef.current = null;
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="正在播放控制面板"
      className="fixed inset-0 z-50 flex flex-col justify-end bg-black/55 dark:bg-black/75 md:items-center md:justify-center md:p-6"
      onClick={onClose}
    >
      <div
        ref={sheetScrollRef}
        className="ios-glass-sheet animate-sheet-up no-scrollbar relative isolate flex h-[100dvh] w-full flex-col justify-between overflow-y-auto px-5 pt-[max(0.75rem,env(safe-area-inset-top))] pb-[calc(env(safe-area-inset-bottom)+1.25rem)] text-[#18191C] dark:text-[#F5F2EB] md:h-auto md:max-h-[90dvh] md:max-w-xl md:rounded-[34px] md:border md:px-7 md:py-6"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Apple Liquid Glass diffused ambient refraction layer behind frosted glass */}
        <div
          aria-hidden="true"
          className="eco-ambient-hide pointer-events-none absolute inset-x-0 -top-24 -z-10 h-96 overflow-hidden opacity-40 dark:opacity-35"
        >
          {ambientImg ? (
            <img
              src={ambientImg}
              alt=""
              decoding="async"
              referrerPolicy="no-referrer"
              className="h-full w-full scale-115 object-cover blur-2xl"
            />
          ) : (
            <div className="mx-auto h-72 w-72 rounded-full bg-[#E13B2B]/35 blur-2xl" />
          )}
        </div>

        {/* Swipe-down gesture zone: Drag Handle + Sheet Header */}
        <div
          onTouchStart={handleTouchStart}
          onTouchMove={handleTouchMove}
          onTouchEnd={handleTouchEnd}
          className="shrink-0 touch-none select-none"
        >
          <div className="mx-auto mb-1.5 h-1.5 w-10 shrink-0 rounded-full bg-black/15 dark:bg-white/25 md:hidden" />

          <div className="flex items-center justify-between gap-3 py-1">
            <button
              type="button"
              onClick={onClose}
              aria-label="收起播放器"
              className="ios-glass-control flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#D1D5DB] dark:hover:text-[#F5F2EB]"
            >
              <ChevronDown className="h-5 w-5" />
            </button>

            <div className="text-center">
              <div className="text-[11px] font-medium text-[#5A606D] dark:text-[#9CA3AF]">
                {isWebDav ? '个人 WebDAV 曲库' : station?.regionLabel}
              </div>
              <div className="font-mono-tuner text-xs font-semibold text-[#E13B2B]">
                {isWebDav ? track?.extension : station?.frequency}
              </div>
            </div>

            {isWebDav ? (
              <div className="h-11 w-11" aria-hidden="true" />
            ) : (
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onOpenDetail();
                }}
                aria-label="查看电台节目单"
                className="ios-glass-control flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#D1D5DB] dark:hover:text-[#F5F2EB]"
              >
                <CalendarClock className="h-5 w-5" />
              </button>
            )}
          </div>
        </div>

        {/* Center Hero Stage (also supports pull-down to dismiss when unscrolled) */}
        <div
          onTouchStart={handleHeroTouchStart}
          onTouchMove={handleHeroTouchMove}
          onTouchEnd={handleTouchEnd}
          className="my-auto flex w-full flex-col justify-center py-4"
        >
          {/* Cover Artwork Stage */}
          <div className="mx-auto w-full max-w-[min(62vw,34dvh,260px)] sm:max-w-[min(50vw,36dvh,300px)]">
            {isWebDav ? (
              <div className="ios-glass-card flex aspect-square w-full flex-col items-center justify-center rounded-[28px] p-5 sm:p-6">
                <div className="ios-glass-control flex h-24 w-24 items-center justify-center rounded-full sm:h-32 sm:w-32">
                  <Disc3
                    className={`h-12 w-12 text-[#E13B2B] sm:h-16 sm:w-16 ${isPlaying ? 'animate-spin' : ''}`}
                    style={{ animationDuration: '8s' }}
                  />
                </div>
                <span className="font-mono-tuner mt-3 text-xs text-[#5A606D] dark:text-[#9CA3AF] sm:mt-4">
                  {track?.extension} 无损 / 云端直连
                </span>
              </div>
            ) : (
              station && (
                <div className="aspect-[4/3] w-full overflow-hidden rounded-[28px] border border-white/75 shadow-[0_22px_48px_-16px_rgba(15,23,42,0.28)] dark:border-white/18 dark:shadow-[0_24px_54px_-14px_rgba(0,0,0,0.82)]">
                  <StationArtwork station={station} className="h-full w-full" />
                </div>
              )
            )}
          </div>

          {/* Title & Metadata */}
          <div className="mt-6 flex items-start justify-between gap-3">
            <div className="min-w-0 flex-1">
              <h2 className="font-serif-editorial truncate text-xl font-bold text-[#18191C] dark:text-[#F5F2EB] sm:text-2xl">
                {isWebDav ? track?.title : station?.name}
              </h2>
              <div className="mt-1 flex flex-wrap items-center gap-1.5 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                <span>{isWebDav ? track?.artist : station?.city}</span>
                <span aria-hidden="true">·</span>
                <span>
                  {isWebDav
                    ? '私人云盘音频'
                    : `${station?.genreLabel} · ${displayCodec} ${displayBitrate}k`}
                </span>
                {!isWebDav && isPlaying && (
                  <ElapsedListeningTag
                    subscribeProgress={subscribeProgress}
                    getProgressSnapshot={getProgressSnapshot}
                  />
                )}
              </div>
              {!isWebDav && station && (
                <p className="mt-1.5 truncate text-xs text-[#374151] dark:text-[#D1D5DB]">
                  当前栏目 · {station.currentProgram}
                </p>
              )}
            </div>

            {!isWebDav && station && (
              <button
                type="button"
                onClick={() => onToggleFavorite(station.id)}
                aria-label={isFavorite ? '取消收藏' : '收藏电台'}
                className="ios-glass-control flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-[#5A606D] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
              >
                <Heart
                  className={`h-5 w-5 ${isFavorite ? 'fill-[#E13B2B] text-[#E13B2B]' : ''}`}
                />
              </button>
            )}
          </div>

          {/* Status / Reconnect / Spectrum */}
          <div className="mt-4 flex items-center justify-between gap-3">
            <div className="min-w-0 text-xs">
              {isReconnecting ? (
                <span className="inline-flex items-center gap-1.5 text-[#B45309] dark:text-[#FCD34D]">
                  <Loader2 className="h-3.5 w-3.5 animate-spin shrink-0" />
                  <span className="truncate">
                    网络波动，第 {reconnectAttempt} 次自动重连（剩 {reconnectSecondsLeft}s）
                  </span>
                </span>
              ) : isError && errorMessage ? (
                <span className="inline-flex items-center gap-1.5 text-[#DC2626] dark:text-[#F87171]">
                  <AlertCircle className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">{errorMessage}</span>
                </span>
              ) : (
                <span className="text-[#5A606D] dark:text-[#9CA3AF]">
                  {isConnecting ? '正在建立音频流连接…' : isPlaying ? '信号稳定 · 正在播放' : '点击下方按钮开始播放'}
                </span>
              )}
            </div>
            <SpectrumVisualizer status={status} bars={12} />
          </div>

          {/* Interactive Progress Scrubber (WebDAV) or FM Dial (Radio) */}
          <div className="mt-5">
            {isWebDav ? (
              <TrackProgressScrubber
                subscribeProgress={subscribeProgress}
                getProgressSnapshot={getProgressSnapshot}
                extension={track?.extension || 'AUDIO'}
                onSeek={onSeekTrack}
              />
            ) : (
              <FmDialScale
                stations={stations}
                activeStation={station}
                onSelectStation={onSelectStation}
              />
            )}
          </div>

          {/* Primary Thumb Transport Controls */}
          <div className="mt-7 flex items-center justify-center gap-5 sm:gap-7">
            {!isWebDav ? (
              <button
                type="button"
                onClick={onRandom}
                aria-label="随机漫游电台"
                className="flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
              >
                <Shuffle className="h-5 w-5" />
              </button>
            ) : (
              <div className="h-11 w-11" aria-hidden="true" />
            )}

            <button
              type="button"
              onClick={onPrev}
              aria-label={isWebDav ? '上一首' : '上一台'}
              className="ios-glass-control flex h-12 w-12 items-center justify-center rounded-full text-[#18191C] transition-transform active:scale-95 dark:text-[#F5F2EB]"
            >
              <SkipBack className="h-5 w-5" />
            </button>

            <button
              type="button"
              onClick={onTogglePlayPause}
              aria-label={isPlaying || isConnecting ? '暂停播放' : '开始播放'}
              className="ios-glass-btn-primary flex h-16 w-16 items-center justify-center rounded-full text-white transition-transform active:scale-90 dark:text-[#F5F2EB]"
            >
              {isConnecting ? (
                <Loader2 className="h-7 w-7 animate-spin" />
              ) : isPlaying ? (
                <Pause className="h-7 w-7" />
              ) : (
                <Play className="h-7 w-7 translate-x-0.5" />
              )}
            </button>

            <button
              type="button"
              onClick={onNext}
              aria-label={isWebDav ? '下一首' : '下一台'}
              className="ios-glass-control flex h-12 w-12 items-center justify-center rounded-full text-[#18191C] transition-transform active:scale-95 dark:text-[#F5F2EB]"
            >
              <SkipForward className="h-5 w-5" />
            </button>

            {airplayAvailable && onOpenAirPlay ? (
              <button
                type="button"
                onClick={onOpenAirPlay}
                aria-label="隔空播放 (AirPlay)"
                className={`flex h-11 w-11 items-center justify-center rounded-full transition-colors hover:bg-black/5 dark:hover:bg-white/10 ${
                  airplayActive
                    ? 'text-[#E13B2B]'
                    : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                }`}
              >
                <Airplay className="h-5 w-5" />
              </button>
            ) : (
              <div className="h-11 w-11" aria-hidden="true" />
            )}
          </div>
        </div>

        {/* Single Unified Toggle Button for Volume + Audio EQ + Sleep Timer */}
        <div className="mt-2 shrink-0">
          <button
            type="button"
            onClick={() => setControlsDrawerOpen((prev) => !prev)}
            aria-expanded={controlsDrawerOpen}
            className={`ios-glass-control flex min-h-12 w-full items-center justify-between gap-3 rounded-2xl px-4 py-2.5 text-left transition-all active:scale-[0.99] ${
              controlsDrawerOpen
                ? 'border-[#E13B2B]/45 bg-[#E13B2B]/8 dark:bg-[#E13B2B]/14'
                : ''
            }`}
          >
            <span className="flex items-center gap-2 text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
              <SlidersHorizontal className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
              <span>音量 · 音效 · 定时</span>
            </span>
            <span className="flex min-w-0 items-center gap-2">
              <span className="font-mono-tuner truncate text-[11px] text-[#5A606D] dark:text-[#CBD5E1]">
                {drawerSummary}
              </span>
              <ChevronDown
                className={`h-4 w-4 shrink-0 text-[#5A606D] transition-transform duration-200 dark:text-[#CBD5E1] ${
                  controlsDrawerOpen ? 'rotate-180 text-[#E13B2B]' : ''
                }`}
              />
            </span>
          </button>

          {controlsDrawerOpen && (
            <div className="ios-glass-card mt-3 space-y-4 rounded-2xl p-4">
              {/* Volume Control */}
              <div>
                <div className="mb-1.5 flex items-center justify-between">
                  <span className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                    {isIosHardwareVolumeOnly
                      ? '静音与硬件音量'
                      : isIosDevice()
                        ? '软件增益微调'
                        : '音量调节'}
                  </span>
                  <span className="font-mono-tuner text-xs font-semibold tabular-nums text-[#E13B2B]">
                    {isMuted
                      ? '已静音'
                      : isIosHardwareVolumeOnly
                        ? '使用侧边音量键'
                        : displayVolumePct === 0
                          ? '已静音'
                          : `${displayVolumePct}%`}
                  </span>
                </div>
                <div className="flex items-center gap-2.5">
                  <button
                    type="button"
                    onClick={onToggleMute}
                    aria-label={isMuted || (!isIosHardwareVolumeOnly && volume === 0) ? '取消静音' : '静音'}
                    className={`ios-glass-control flex h-10 w-10 shrink-0 items-center justify-center rounded-xl transition-transform active:scale-90 ${
                      isMuted
                        ? 'border-[#E13B2B]/50 text-[#E13B2B]'
                        : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                    }`}
                  >
                    {isMuted || (!isIosHardwareVolumeOnly && volume === 0) ? (
                      <VolumeX className="h-4 w-4" />
                    ) : (
                      <Volume2 className="h-4 w-4" />
                    )}
                  </button>
                  {isIosHardwareVolumeOnly ? (
                    <div className="ios-glass-inset flex h-10 flex-1 items-center rounded-xl px-3 text-[11px] text-[#5A606D] dark:text-[#CBD5E1]">
                      iOS 直出模式请使用机身侧边音量键调节，左侧可一键静音
                    </div>
                  ) : (
                    <input
                      type="range"
                      min={0}
                      max={1}
                      step={0.02}
                      value={isMuted ? 0 : volume}
                      onChange={(e) => onVolumeChange(parseFloat(e.target.value))}
                      aria-label="音量调节"
                      className="studio-slider flex-1"
                    />
                  )}
                </div>
              </div>

              {/* Audio Quality, EQ Presets & Loudness Boost Controls */}
              <div className="space-y-2.5 border-t border-black/10 pt-3 dark:border-white/10">
                <div className="flex items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                    <SlidersHorizontal className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>音质与响度</span>
                  </span>
                  <span className="font-mono-tuner truncate text-[11px] text-[#5A606D] dark:text-[#9CA3AF]">
                    {channelSummary}
                  </span>
                </div>

                <div
                  role="radiogroup"
                  aria-label="声音风格预设"
                  className="ios-glass-inset grid grid-cols-4 gap-1 rounded-2xl p-1"
                >
                  {EQ_PRESET_ORDER.map((presetId) => {
                    const cfg = EQ_PRESET_CONFIGS[presetId];
                    const active = audioSettings.eqPreset === presetId;
                    return (
                      <button
                        key={presetId}
                        type="button"
                        role="radio"
                        aria-checked={active}
                        onClick={() => onEqPresetChange(presetId)}
                        className={`min-h-10 rounded-xl px-1.5 text-xs font-medium transition-all duration-150 active:scale-95 ${
                          active
                            ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                            : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                        }`}
                      >
                        {cfg.label}
                      </button>
                    );
                  })}
                </div>

                <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                  <div
                    role="radiogroup"
                    aria-label="响度增益档位"
                    className="ios-glass-inset grid flex-1 grid-cols-3 gap-1 rounded-2xl p-1"
                  >
                    {BOOST_OPTIONS.map((opt) => {
                      const active = audioSettings.boostDb === opt.db;
                      return (
                        <button
                          key={opt.db}
                          type="button"
                          role="radio"
                          aria-checked={active}
                          onClick={() => onBoostDbChange(opt.db)}
                          className={`font-mono-tuner min-h-10 rounded-xl px-2 text-xs font-medium tabular-nums transition-all duration-150 active:scale-95 ${
                            active
                              ? 'ios-glass-control font-semibold text-[#18191C] dark:bg-white/20 dark:text-[#F5F2EB]'
                              : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                          }`}
                        >
                          {opt.label}
                        </button>
                      );
                    })}
                  </div>

                  <div className="grid grid-cols-2 gap-2 sm:flex sm:shrink-0">
                    <button
                      type="button"
                      role="switch"
                      aria-checked={audioSettings.preferHighQuality}
                      onClick={() => onPreferHighQualityChange(!audioSettings.preferHighQuality)}
                      className={`flex min-h-10 items-center justify-center gap-1.5 rounded-2xl border px-3 text-xs font-medium whitespace-nowrap transition-all duration-150 active:scale-95 ${
                        audioSettings.preferHighQuality
                          ? 'border-[#E13B2B]/50 bg-[#E13B2B]/12 text-[#B91C1C] dark:border-[#E13B2B]/50 dark:bg-[#E13B2B]/18 dark:text-[#FCA5A5]'
                          : 'ios-glass-control text-[#5A606D] dark:text-[#9CA3AF]'
                      }`}
                    >
                      {audioSettings.preferHighQuality && (
                        <Check className="h-3.5 w-3.5 shrink-0 text-[#E13B2B]" aria-hidden="true" />
                      )}
                      <span>高码率优先</span>
                    </button>

                    <button
                      type="button"
                      role="switch"
                      aria-checked={audioSettings.smartIosRouting}
                      onClick={() => onSmartIosRoutingChange(!audioSettings.smartIosRouting)}
                      className={`flex min-h-10 items-center justify-center gap-1.5 rounded-2xl border px-3 text-xs font-medium whitespace-nowrap transition-all duration-150 active:scale-95 ${
                        audioSettings.smartIosRouting
                          ? 'ios-glass-control font-semibold text-[#18191C] dark:bg-white/15 dark:text-[#F5F2EB]'
                          : 'ios-glass-control opacity-75 text-[#5A606D] dark:text-[#9CA3AF]'
                      }`}
                    >
                      {audioSettings.smartIosRouting && (
                        <Check className="h-3.5 w-3.5 shrink-0 text-[#E13B2B]" aria-hidden="true" />
                      )}
                      <span>后台稳播</span>
                    </button>
                  </div>
                </div>
              </div>

              {/* Sleep Timer with Custom Duration */}
              <div className="space-y-2.5 border-t border-black/10 pt-3 dark:border-white/10">
                <div className="flex items-center justify-between">
                  <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                    <Moon className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>睡眠定时关闭</span>
                  </span>
                  {sleepSecondsLeft !== null && (
                    <span className="font-mono-tuner text-xs font-semibold text-[#E13B2B]">
                      剩余 {formatDuration(sleepSecondsLeft)}
                    </span>
                  )}
                </div>

                <div className="flex flex-wrap gap-2">
                  {[null, 15, 30, 45, 60].map((mins) => {
                    const selected =
                      mins === null
                        ? sleepSecondsLeft === null
                        : sleepSecondsLeft !== null && activeSleepMinutesGuess === mins;
                    return (
                      <button
                        key={mins ?? 'off'}
                        type="button"
                        onClick={() => {
                          setCustomSleepOpen(false);
                          onSetSleepTimer(mins);
                        }}
                        className={`min-h-9 rounded-xl px-3 text-xs font-medium transition-all active:scale-95 ${
                          selected
                            ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                            : 'ios-glass-control text-[#3F4554] dark:text-[#CBD5E1]'
                        }`}
                      >
                        {mins === null ? '关闭' : `${mins} 分钟`}
                      </button>
                    );
                  })}
                  <button
                    type="button"
                    onClick={() => setCustomSleepOpen((prev) => !prev)}
                    className={`min-h-9 rounded-xl px-3 text-xs font-medium transition-all active:scale-95 ${
                      customSleepOpen || isCustomSleepActive
                        ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                        : 'ios-glass-control text-[#3F4554] dark:text-[#CBD5E1]'
                    }`}
                  >
                    {isCustomSleepActive ? `自定义 ${activeSleepMinutesGuess}分` : '自定义'}
                  </button>
                </div>

                {customSleepOpen && (
                  <div className="ios-glass-inset flex items-center gap-2 rounded-2xl p-2">
                    <input
                      type="number"
                      min={1}
                      max={240}
                      inputMode="numeric"
                      value={customMinutes}
                      onChange={(e) => setCustomMinutes(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') applyCustomSleep();
                      }}
                      aria-label="自定义睡眠定时分钟数"
                      placeholder="1-240"
                      className="font-mono-tuner h-9 w-20 rounded-xl border border-black/15 bg-white/85 px-2.5 text-center text-xs font-semibold text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/20 dark:bg-white/10 dark:text-[#F5F2EB]"
                    />
                    <span className="text-xs text-[#3F4554] dark:text-[#CBD5E1]">分钟 (1~240)</span>
                    <button
                      type="button"
                      onClick={applyCustomSleep}
                      className="ios-glass-btn-primary ml-auto min-h-9 rounded-xl px-3.5 text-xs font-semibold text-white transition-transform active:scale-95"
                    >
                      开始定时
                    </button>
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
