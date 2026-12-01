import { useEffect, useState } from 'react';
import {
  AlertCircle,
  CalendarClock,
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
  Volume2,
  VolumeX,
} from 'lucide-react';
import type { AudioSourceMode } from '../hooks/useRadioPlayer.ts';
import type { PlaybackStatus, RadioStation } from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';
import { FmDialScale } from './FmDialScale.tsx';
import { SpectrumVisualizer } from './SpectrumVisualizer.tsx';
import { StationArtwork } from './StationArtwork.tsx';

interface NowPlayingSheetProps {
  isOpen: boolean;
  sourceMode: AudioSourceMode;
  station: RadioStation | null;
  stations: RadioStation[];
  track: WebDavTrack | null;
  trackCurrentTime: number;
  trackDuration: number;
  status: PlaybackStatus;
  errorMessage: string | null;
  isReconnecting: boolean;
  reconnectAttempt: number;
  reconnectSecondsLeft: number;
  volume: number;
  isMuted: boolean;
  isFavorite: boolean;
  elapsedSeconds: number;
  sleepSecondsLeft: number | null;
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
}

function formatDuration(sec: number): string {
  const safe = Number.isFinite(sec) && sec > 0 ? Math.floor(sec) : 0;
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export function NowPlayingSheet({
  isOpen,
  sourceMode,
  station,
  stations,
  track,
  trackCurrentTime,
  trackDuration,
  status,
  errorMessage,
  isReconnecting,
  reconnectAttempt,
  reconnectSecondsLeft,
  volume,
  isMuted,
  isFavorite,
  elapsedSeconds,
  sleepSecondsLeft,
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
}: NowPlayingSheetProps) {
  const [sleepPickerOpen, setSleepPickerOpen] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const isWebDav = sourceMode === 'webdav' && track !== null;
  if (!isWebDav && !station) return null;

  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';
  const isError = status === 'error';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="正在播放控制面板"
      className="fixed inset-0 z-50 flex flex-col justify-end bg-black/55 backdrop-blur-md dark:bg-black/80 md:items-center md:justify-center md:p-6"
      onClick={onClose}
    >
      <div
        className="no-scrollbar flex h-[94dvh] w-full flex-col overflow-y-auto rounded-t-3xl border-t border-black/10 bg-gradient-to-b from-[#FAF9F6] to-[#F4F2EC] px-5 pt-3 pb-[calc(env(safe-area-inset-bottom)+1.5rem)] text-[#18191C] shadow-2xl dark:border-white/15 dark:from-[#12151C] dark:to-[#0B0C0E] dark:text-[#F5F2EB] md:h-auto md:max-h-[90dvh] md:max-w-xl md:rounded-3xl md:border md:px-7 md:py-6"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Drag Handle (mobile) */}
        <div className="mx-auto mb-2 h-1.5 w-10 shrink-0 rounded-full bg-black/15 dark:bg-white/20 md:hidden" />

        {/* Sheet Header */}
        <div className="flex items-center justify-between gap-3 py-1">
          <button
            type="button"
            onClick={onClose}
            aria-label="收起播放器"
            className="flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] hover:bg-black/5 hover:text-[#18191C] dark:text-[#D1D5DB] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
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
              className="flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] hover:bg-black/5 hover:text-[#18191C] dark:text-[#D1D5DB] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
            >
              <CalendarClock className="h-5 w-5" />
            </button>
          )}
        </div>

        {/* Cover Artwork Stage */}
        <div className="mx-auto mt-3 w-full max-w-[272px] sm:max-w-[320px]">
          {isWebDav ? (
            <div className="flex aspect-square w-full flex-col items-center justify-center rounded-3xl border border-black/[0.08] bg-gradient-to-br from-white via-[#F1EFE9] to-[#E6E2D9] p-6 shadow-[0_18px_40px_-14px_rgba(24,25,28,0.18)] dark:border-white/10 dark:from-[#1B1E25] dark:via-[#121419] dark:to-[#0B0C0E] dark:shadow-[0_22px_50px_-12px_rgba(0,0,0,0.75)]">
              <div className="flex h-32 w-32 items-center justify-center rounded-full border border-black/10 bg-white shadow-inner dark:border-white/15 dark:bg-[#0B0C0E]">
                <Disc3
                  className={`h-16 w-16 text-[#E13B2B] ${isPlaying ? 'animate-spin' : ''}`}
                  style={{ animationDuration: '8s' }}
                />
              </div>
              <span className="font-mono-tuner mt-4 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                {track?.extension} 无损 / 云端直连
              </span>
            </div>
          ) : (
            station && (
              <div className="aspect-[4/3] w-full overflow-hidden rounded-3xl border border-black/[0.08] shadow-[0_18px_40px_-14px_rgba(24,25,28,0.22)] dark:border-white/10 dark:shadow-[0_22px_50px_-12px_rgba(0,0,0,0.8)]">
                <StationArtwork station={station} className="h-full w-full" />
              </div>
            )
          )}
        </div>

        {/* Title & Metadata */}
        <div className="mt-5 flex items-start justify-between gap-3">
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
                  : `${station?.genreLabel} · ${station?.codec} ${station?.bitrate}k`}
              </span>
              {!isWebDav && isPlaying && (
                <>
                  <span aria-hidden="true">·</span>
                  <span className="font-mono-tuner text-[#E13B2B]">
                    已听 {formatDuration(elapsedSeconds)}
                  </span>
                </>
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
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full border border-black/10 bg-white text-[#5A606D] hover:text-[#18191C] dark:border-white/10 dark:bg-[#15181E] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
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

        {/* Interactive Progress (WebDAV) or FM Dial (Radio) */}
        <div className="mt-4">
          {isWebDav ? (
            <div>
              <input
                type="range"
                min={0}
                max={trackDuration > 0 ? trackDuration : 100}
                step={1}
                value={trackDuration > 0 ? Math.min(trackCurrentTime, trackDuration) : 0}
                onChange={(e) => onSeekTrack(parseFloat(e.target.value))}
                disabled={trackDuration <= 0}
                aria-label="拖动调节播放进度"
                className="studio-slider w-full"
              />
              <div className="font-mono-tuner mt-1.5 flex justify-between text-[11px] text-[#5A606D] dark:text-[#9CA3AF]">
                <span>{formatDuration(trackCurrentTime)}</span>
                <span>{trackDuration > 0 ? formatDuration(trackDuration) : '--:--'}</span>
              </div>
            </div>
          ) : (
            <FmDialScale
              stations={stations}
              activeStation={station}
              onSelectStation={onSelectStation}
            />
          )}
        </div>

        {/* Primary Thumb Transport Controls */}
        <div className="mt-5 flex items-center justify-between gap-2">
          <button
            type="button"
            onClick={onRandom}
            aria-label="随机漫游电台"
            className="flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] hover:bg-black/5 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
          >
            <Shuffle className="h-5 w-5" />
          </button>

          <button
            type="button"
            onClick={onPrev}
            aria-label={isWebDav ? '上一首' : '上一台'}
            className="flex h-12 w-12 items-center justify-center rounded-full border border-black/10 bg-white text-[#18191C] shadow-xs transition-all active:scale-95 hover:bg-[#EFECE6] dark:border-white/10 dark:bg-[#161920] dark:text-[#F5F2EB] dark:hover:bg-[#1E222B]"
          >
            <SkipBack className="h-5 w-5" />
          </button>

          <button
            type="button"
            onClick={onTogglePlayPause}
            aria-label={isPlaying || isConnecting ? '暂停播放' : '开始播放'}
            className="flex h-16 w-16 items-center justify-center rounded-full bg-[#E13B2B] text-white shadow-lg shadow-[#E13B2B]/30 transition-transform active:scale-90 hover:bg-[#C93122] dark:text-[#F5F2EB]"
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
            className="flex h-12 w-12 items-center justify-center rounded-full border border-black/10 bg-white text-[#18191C] shadow-xs transition-all active:scale-95 hover:bg-[#EFECE6] dark:border-white/10 dark:bg-[#161920] dark:text-[#F5F2EB] dark:hover:bg-[#1E222B]"
          >
            <SkipForward className="h-5 w-5" />
          </button>

          <button
            type="button"
            onClick={() => setSleepPickerOpen((prev) => !prev)}
            aria-label="睡眠定时"
            className={`flex h-11 min-w-11 items-center justify-center gap-1 rounded-full px-2 text-xs font-medium hover:bg-black/5 dark:hover:bg-white/10 ${
              sleepSecondsLeft !== null ? 'text-[#E13B2B]' : 'text-[#5A606D] dark:text-[#9CA3AF]'
            }`}
          >
            <Moon className="h-5 w-5" />
            {sleepSecondsLeft !== null && (
              <span className="font-mono-tuner text-[11px]">
                {Math.ceil(sleepSecondsLeft / 60)}m
              </span>
            )}
          </button>
        </div>

        {/* Inline Sleep Timer Picker */}
        {sleepPickerOpen && (
          <div className="mt-4 flex flex-wrap items-center justify-center gap-2 border-t border-black/10 pt-3 dark:border-white/10">
            <span className="text-xs text-[#5A606D] dark:text-[#9CA3AF]">睡眠定时：</span>
            {[15, 30, 60].map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => {
                  onSetSleepTimer(m);
                  setSleepPickerOpen(false);
                }}
                className="min-h-10 rounded-lg border border-black/10 bg-white px-3 text-xs font-medium text-[#18191C] hover:border-[#E13B2B] dark:border-white/15 dark:bg-[#15181E] dark:text-[#F5F2EB]"
              >
                {m} 分钟
              </button>
            ))}
            {sleepSecondsLeft !== null && (
              <button
                type="button"
                onClick={() => {
                  onSetSleepTimer(null);
                  setSleepPickerOpen(false);
                }}
                className="min-h-10 rounded-lg border border-[#DC2626]/40 bg-[#DC2626]/10 px-3 text-xs font-medium text-[#DC2626] dark:text-[#FCA5A5]"
              >
                取消定时
              </button>
            )}
          </div>
        )}

        {/* Volume Slider */}
        <div className="mt-5 flex items-center gap-3 border-t border-black/10 pt-4 dark:border-white/10">
          <button
            type="button"
            onClick={onToggleMute}
            aria-label={isMuted || volume === 0 ? '取消静音' : '静音'}
            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
          >
            {isMuted || volume === 0 ? (
              <VolumeX className="h-4 w-4" />
            ) : (
              <Volume2 className="h-4 w-4" />
            )}
          </button>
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
          <span className="font-mono-tuner w-9 text-right text-xs text-[#5A606D] dark:text-[#9CA3AF]">
            {Math.round((isMuted ? 0 : volume) * 100)}%
          </span>
        </div>
      </div>
    </div>
  );
}
