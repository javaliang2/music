import { useState } from 'react';
import {
  AlertCircle,
  Disc3,
  HardDrive,
  Heart,
  ListMusic,
  Loader2,
  Moon,
  Pause,
  Play,
  Radio,
  SkipBack,
  SkipForward,
  Volume2,
  VolumeX,
} from 'lucide-react';
import type { AudioSourceMode } from '../hooks/useRadioPlayer.ts';
import type { PlaybackStatus, RadioStation } from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';
import { StationArtwork } from './StationArtwork.tsx';

interface PlayerBarProps {
  sourceMode: AudioSourceMode;
  station: RadioStation | null;
  track: WebDavTrack | null;
  trackCurrentTime: number;
  trackDuration: number;
  status: PlaybackStatus;
  errorMessage: string | null;
  volume: number;
  isMuted: boolean;
  isFavorite: boolean;
  elapsedSeconds: number;
  sleepSecondsLeft: number | null;
  onTogglePlayPause: () => void;
  onPrev: () => void;
  onNext: () => void;
  onSeekTrack: (seconds: number) => void;
  onVolumeChange: (val: number) => void;
  onToggleMute: () => void;
  onToggleFavorite: (id: string) => void;
  onSetSleepTimer: (minutes: number | null) => void;
  onOpenDetail: () => void;
  onOpenLibrary: () => void;
}

function formatDuration(sec: number): string {
  const safe = Number.isFinite(sec) && sec > 0 ? Math.floor(sec) : 0;
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export function PlayerBar({
  sourceMode,
  station,
  track,
  trackCurrentTime,
  trackDuration,
  status,
  errorMessage,
  volume,
  isMuted,
  isFavorite,
  elapsedSeconds,
  sleepSecondsLeft,
  onTogglePlayPause,
  onPrev,
  onNext,
  onSeekTrack,
  onVolumeChange,
  onToggleMute,
  onToggleFavorite,
  onSetSleepTimer,
  onOpenDetail,
  onOpenLibrary,
}: PlayerBarProps) {
  const [sleepMenuOpen, setSleepMenuOpen] = useState(false);

  const isWebDav = sourceMode === 'webdav' && track !== null;
  if (!isWebDav && !station) return null;

  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';
  const isError = status === 'error';

  const statusText = isWebDav
    ? isPlaying
      ? `${formatDuration(trackCurrentTime)} / ${trackDuration > 0 ? formatDuration(trackDuration) : '--:--'}`
      : isConnecting
        ? '正在缓冲音频…'
        : isError
          ? '播放出错'
          : '个人曲库已暂停'
    : isPlaying
      ? `正在直播 · ${formatDuration(elapsedSeconds)}`
      : isConnecting
        ? '正在连接广播流…'
        : isError
          ? '信号暂时中断'
          : '准备收听';

  return (
    <div
      role="region"
      aria-label="电台与曲库播放控制栏"
      className="fixed inset-x-0 bottom-0 z-40 border-t border-white/10 bg-[#111317]/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-md"
    >
      {/* Interactive seek progress bar for WebDAV tracks */}
      {isWebDav && trackDuration > 0 && (
        <div className="mx-auto max-w-[1280px] px-4 pt-1 sm:px-6">
          <input
            type="range"
            min={0}
            max={trackDuration}
            step={1}
            value={Math.min(trackCurrentTime, trackDuration)}
            onChange={(e) => onSeekTrack(parseFloat(e.target.value))}
            aria-label="拖动调节歌曲播放进度"
            className="studio-slider block h-2 w-full"
          />
        </div>
      )}

      <div className="mx-auto flex max-w-[1280px] items-center justify-between gap-2 px-3 py-2 sm:gap-4 sm:px-6 sm:py-2.5">
        {/* Left: Active Station or Track Identity */}
        <div className="flex min-w-0 flex-1 items-center gap-2.5 sm:gap-3">
          {isWebDav ? (
            <button
              type="button"
              onClick={onOpenLibrary}
              aria-label="返回个人音乐库"
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg border border-white/10 bg-[#181B22] text-[#E13B2B] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
            >
              <Disc3
                className={`h-5 w-5 ${isPlaying ? 'animate-spin' : ''}`}
                style={{ animationDuration: '6s' }}
              />
            </button>
          ) : (
            station && (
              <button
                type="button"
                onClick={onOpenDetail}
                aria-label="查看当前电台节目单"
                className="h-11 w-11 shrink-0 overflow-hidden rounded-lg border border-white/10 focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
              >
                <StationArtwork station={station} compact className="h-full w-full" />
              </button>
            )
          )}

          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={isWebDav ? onOpenLibrary : onOpenDetail}
                className="truncate text-left text-sm font-semibold text-[#F5F2EB] hover:underline focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
              >
                {isWebDav ? track.title : station?.name}
              </button>
            </div>
            <div className="mt-0.5 flex items-center gap-1.5 text-xs text-[#9CA3AF]">
              <span className="font-mono-tuner shrink-0 text-[#D1D5DB]">
                {isWebDav ? track.extension : station?.frequency}
              </span>
              <span aria-hidden="true">·</span>
              <span className="hidden sm:inline shrink-0 truncate max-w-[120px]">
                {isWebDav ? track.artist : station?.city}
              </span>
              <span className="hidden sm:inline" aria-hidden="true">
                ·
              </span>
              <span
                className={`inline-flex items-center gap-1 truncate ${
                  isError ? 'text-[#F87171]' : isPlaying ? 'text-[#E13B2B]' : 'text-[#9CA3AF]'
                }`}
                title={errorMessage || statusText}
              >
                {isConnecting ? (
                  <Loader2 className="h-3 w-3 shrink-0 animate-spin" aria-hidden="true" />
                ) : isError ? (
                  <AlertCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
                ) : (
                  <Radio className="h-3 w-3 shrink-0" aria-hidden="true" />
                )}
                <span className="font-mono-tuner truncate">{statusText}</span>
              </span>
            </div>
          </div>
        </div>

        {/* Center / Thumb Zone: Playback Controls (44px+ hitboxes on mobile) */}
        <div className="flex items-center gap-1 sm:gap-3 shrink-0">
          <button
            type="button"
            onClick={onOpenLibrary}
            aria-label="打开个人曲库"
            className="flex md:hidden h-11 w-11 items-center justify-center rounded-lg text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
          >
            <HardDrive className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={onPrev}
            aria-label={isWebDav ? '上一首歌曲' : '上一家电台'}
            className="hidden sm:flex h-11 w-11 items-center justify-center rounded-lg text-[#D1D5DB] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
          >
            <SkipBack className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={onTogglePlayPause}
            aria-label={isPlaying || isConnecting ? '暂停播放' : '开始播放'}
            className="flex h-11 w-11 items-center justify-center rounded-full bg-[#E13B2B] text-[#F5F2EB] transition-transform duration-150 hover:scale-105 hover:bg-[#C93122] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#F5F2EB]"
          >
            {isConnecting ? (
              <Loader2 className="h-5 w-5 animate-spin" />
            ) : isPlaying ? (
              <Pause className="h-5 w-5" />
            ) : (
              <Play className="h-5 w-5 translate-x-0.5" />
            )}
          </button>

          <button
            type="button"
            onClick={onNext}
            aria-label={isWebDav ? '下一首歌曲' : '下一家电台'}
            className="flex h-11 w-11 items-center justify-center rounded-lg text-[#D1D5DB] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
          >
            <SkipForward className="h-4 w-4" />
          </button>
        </div>

        {/* Right: Favorite / Sleep Timer / Volume / Detail (desktop) */}
        <div className="hidden md:flex flex-1 items-center justify-end gap-2">
          {!isWebDav && station && (
            <button
              type="button"
              onClick={() => onToggleFavorite(station.id)}
              aria-label={isFavorite ? '取消收藏' : '收藏当前电台'}
              className="flex h-10 w-10 items-center justify-center rounded-lg text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
            >
              <Heart
                className={`h-4 w-4 ${isFavorite ? 'fill-[#E13B2B] text-[#E13B2B]' : ''}`}
              />
            </button>
          )}

          {/* Sleep Timer */}
          <div className="relative">
            <button
              type="button"
              onClick={() => setSleepMenuOpen((prev) => !prev)}
              aria-label="睡眠定时设置"
              aria-expanded={sleepMenuOpen}
              className={`flex h-10 items-center gap-1.5 rounded-lg px-2.5 text-xs font-medium transition-colors hover:bg-white/10 focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                sleepSecondsLeft !== null ? 'text-[#E13B2B]' : 'text-[#9CA3AF] hover:text-[#F5F2EB]'
              }`}
            >
              <Moon className="h-4 w-4" aria-hidden="true" />
              {sleepSecondsLeft !== null && (
                <span className="font-mono-tuner">{formatDuration(sleepSecondsLeft)}</span>
              )}
            </button>

            {sleepMenuOpen && (
              <div className="absolute right-0 bottom-12 w-36 rounded-xl border border-white/10 bg-[#181B20] p-1.5 shadow-xl">
                <div className="px-2.5 py-1.5 text-[11px] text-[#9CA3AF]">睡眠定时关闭</div>
                {[15, 30, 60].map((mins) => (
                  <button
                    key={mins}
                    type="button"
                    onClick={() => {
                      onSetSleepTimer(mins);
                      setSleepMenuOpen(false);
                    }}
                    className="flex w-full items-center justify-between rounded-lg px-2.5 py-2 text-left text-xs text-[#F5F2EB] hover:bg-white/10"
                  >
                    <span>{mins} 分钟</span>
                  </button>
                ))}
                {sleepSecondsLeft !== null && (
                  <button
                    type="button"
                    onClick={() => {
                      onSetSleepTimer(null);
                      setSleepMenuOpen(false);
                    }}
                    className="mt-1 flex w-full items-center rounded-lg border-t border-white/10 px-2.5 py-2 text-left text-xs text-[#F87171] hover:bg-white/10"
                  >
                    取消定时
                  </button>
                )}
              </div>
            )}
          </div>

          {!isWebDav && (
            <button
              type="button"
              onClick={onOpenDetail}
              aria-label="打开节目单"
              className="flex h-10 w-10 items-center justify-center rounded-lg text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
            >
              <ListMusic className="h-4 w-4" />
            </button>
          )}

          <div className="ml-1 flex items-center gap-2">
            <button
              type="button"
              onClick={onToggleMute}
              aria-label={isMuted || volume === 0 ? '取消静音' : '静音'}
              className="flex h-10 w-10 items-center justify-center rounded-lg text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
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
              aria-label="调节播放音量"
              className="studio-slider w-20"
            />
          </div>
        </div>
      </div>
    </div>
  );
}
