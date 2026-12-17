import { useState } from 'react';
import {
  Airplay,
  AlertCircle,
  Compass,
  Disc3,
  HardDrive,
  Heart,
  ListMusic,
  Loader2,
  Maximize2,
  Moon,
  Pause,
  Play,
  Radio,
  SkipBack,
  SkipForward,
  Tv,
  Volume2,
  VolumeX,
} from 'lucide-react';
import type {
  AudioSourceMode,
  GetProgressSnapshotFn,
  SubscribeProgressFn,
} from '../hooks/useRadioPlayer.ts';
import { usePlaybackProgress } from '../hooks/useRadioPlayer.ts';
import type { AudioChannelMode, PlaybackStatus, RadioStation } from '../types/radio.ts';
import type { WebDavTrack } from '../types/webdav.ts';
import { isIosDevice } from '../utils/audioDsp.ts';
import { StationArtwork } from './StationArtwork.tsx';
import type { NavSection } from './TopBar.tsx';

interface PlayerBarProps {
  sourceMode: AudioSourceMode;
  station: RadioStation | null;
  track: WebDavTrack | null;
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
  status: PlaybackStatus;
  errorMessage: string | null;
  isReconnecting?: boolean;
  reconnectAttempt?: number;
  reconnectSecondsLeft?: number;
  volume: number;
  isMuted: boolean;
  isFavorite: boolean;
  sleepSecondsLeft: number | null;
  channelMode?: AudioChannelMode;
  airplayAvailable?: boolean;
  airplayActive?: boolean;
  activeNav: NavSection;
  onSelectNav: (nav: NavSection) => void;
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
  onOpenNowPlaying: () => void;
  onOpenAirPlay?: () => void;
}

function formatDuration(sec: number): string {
  const safe = Number.isFinite(sec) && sec > 0 ? Math.floor(sec) : 0;
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function WebDavProgressBars({
  subscribeProgress,
  getProgressSnapshot,
  onSeekTrack,
}: {
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
  onSeekTrack: (seconds: number) => void;
}) {
  const { trackCurrentTime, trackDuration } = usePlaybackProgress(
    subscribeProgress,
    getProgressSnapshot
  );
  if (trackDuration <= 0) return null;
  const pct = Math.min(100, Math.max(0, (trackCurrentTime / trackDuration) * 100));

  return (
    <>
      <div className="h-[2px] w-full bg-black/10 dark:bg-white/10 md:hidden">
        <div
          className="h-full bg-[#E13B2B] transition-[width] duration-300"
          style={{ width: `${pct}%` }}
        />
      </div>
      <div className="mx-auto hidden px-5 pt-2 md:block">
        <input
          type="range"
          min={0}
          max={trackDuration}
          step={1}
          value={Math.min(trackCurrentTime, trackDuration)}
          onChange={(e) => onSeekTrack(parseFloat(e.target.value))}
          aria-label="拖动调节歌曲播放进度"
          className="studio-slider block h-5 w-full"
        />
      </div>
    </>
  );
}

function PlayerBarStatusLine({
  isWebDav,
  status,
  errorMessage,
  isReconnecting,
  reconnectAttempt,
  reconnectSecondsLeft,
  subscribeProgress,
  getProgressSnapshot,
}: {
  isWebDav: boolean;
  status: PlaybackStatus;
  errorMessage: string | null;
  isReconnecting: boolean;
  reconnectAttempt: number;
  reconnectSecondsLeft: number;
  subscribeProgress: SubscribeProgressFn;
  getProgressSnapshot: GetProgressSnapshotFn;
}) {
  const { elapsedSeconds, trackCurrentTime, trackDuration } = usePlaybackProgress(
    subscribeProgress,
    getProgressSnapshot
  );
  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';
  const isError = status === 'error';

  const statusText = isReconnecting
    ? `重连中 (${reconnectAttempt}次 · ${reconnectSecondsLeft}s)`
    : isWebDav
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
    <span
      className={`inline-flex items-center gap-1 truncate ${
        isError
          ? 'text-[#DC2626] dark:text-[#F87171]'
          : isReconnecting
            ? 'text-[#B45309] dark:text-[#FCD34D]'
            : isPlaying
              ? 'text-[#D62E1E] dark:text-[#FF6B5B]'
              : 'text-[#242936] dark:text-[#CBD5E1]'
      }`}
      title={errorMessage || statusText}
    >
      {isConnecting ? (
        <Loader2 className="h-3 w-3 shrink-0 animate-spin" aria-hidden="true" />
      ) : isError ? (
        <AlertCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
      ) : (
        <Radio className="hidden h-3 w-3 shrink-0 sm:inline" aria-hidden="true" />
      )}
      <span className="font-mono-tuner truncate">{statusText}</span>
    </span>
  );
}

export function PlayerBar({
  sourceMode,
  station,
  track,
  subscribeProgress,
  getProgressSnapshot,
  status,
  errorMessage,
  isReconnecting = false,
  reconnectAttempt = 0,
  reconnectSecondsLeft = 0,
  volume,
  isMuted,
  isFavorite,
  sleepSecondsLeft,
  channelMode = 'direct',
  airplayAvailable = false,
  airplayActive = false,
  activeNav,
  onSelectNav,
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
  onOpenNowPlaying,
  onOpenAirPlay,
}: PlayerBarProps) {
  const [sleepMenuOpen, setSleepMenuOpen] = useState(false);
  const [customSleepMinutes, setCustomSleepMinutes] = useState('25');
  const isIosHardwareVolumeOnly = isIosDevice() && channelMode === 'direct';

  const isWebDav = sourceMode === 'webdav' && track !== null;
  const hasMedia = isWebDav || station !== null;

  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';

  const mobileTabs: { id: NavSection; label: string; isActive: boolean; Icon: typeof Radio }[] = [
    {
      id: 'discover',
      label: '电台',
      isActive: activeNav === 'discover',
      Icon: Radio,
    },
    {
      id: 'regions',
      label: '频道',
      isActive: activeNav === 'regions' || activeNav === 'genres',
      Icon: Compass,
    },
    {
      id: 'tv',
      label: '电视',
      isActive: activeNav === 'tv',
      Icon: Tv,
    },
    {
      id: 'favorites',
      label: '收藏',
      isActive: activeNav === 'favorites',
      Icon: Heart,
    },
    {
      id: 'library',
      label: '曲库',
      isActive: activeNav === 'library',
      Icon: HardDrive,
    },
  ];

  const showMiniPlayerRow =
    hasMedia && (activeNav !== 'tv' || isPlaying || isConnecting);

  return (
    <div
      role="region"
      aria-label="电台与曲库播放控制栏"
      className="pointer-events-none fixed inset-x-0 bottom-0 z-40 flex flex-col gap-2 px-3 pb-[calc(env(safe-area-inset-bottom)+0.5rem)] md:inset-x-auto md:bottom-4 md:left-1/2 md:block md:w-[calc(100%-3rem)] md:max-w-[1376px] md:-translate-x-1/2 md:px-0 md:pb-0 lg:w-[calc(100%-4rem)]"
    >
      {/* Separated Floating Mini-Player Card (Mobile floating card + Desktop floating dock) */}
      {showMiniPlayerRow && (
        <div className="pointer-events-auto ios-glass-mini-player overflow-hidden rounded-[22px] md:rounded-3xl">
          {isWebDav && (
            <div className="hidden md:block">
              <WebDavProgressBars
                subscribeProgress={subscribeProgress}
                getProgressSnapshot={getProgressSnapshot}
                onSeekTrack={onSeekTrack}
              />
            </div>
          )}

          <div className="mx-auto flex min-h-[58px] items-center justify-between gap-2.5 px-3 py-1.5 md:min-h-0 md:gap-4 md:px-5 md:py-2.5">
            {/* Left: Tapping identity expands Full-Screen Player Sheet */}
            <button
              type="button"
              onClick={onOpenNowPlaying}
              aria-label="展开全屏播放器"
              className="flex min-h-[44px] min-w-0 flex-1 items-center gap-2.5 text-left transition-opacity active:opacity-75 focus-visible:outline-2 focus-visible:outline-[#E13B2B] md:gap-3"
            >
              {isWebDav ? (
                <span className="ios-glass-control flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-[#E13B2B] md:h-11 md:w-11">
                  <Disc3
                    className={`h-4 w-4 md:h-5 md:w-5 ${isPlaying ? 'animate-spin' : ''}`}
                    style={{ animationDuration: '6s' }}
                  />
                </span>
              ) : (
                station && (
                  <span className="h-10 w-10 shrink-0 overflow-hidden rounded-xl border border-[#E13B2B]/30 shadow-xs dark:border-[#F05243]/35 md:h-11 md:w-11">
                    <StationArtwork station={station} compact className="h-full w-full" />
                  </span>
                )
              )}

              <div className="min-w-0 flex-1">
                <div className="truncate text-[14px] font-bold text-[#101319] dark:text-white md:text-[15px]">
                  {isWebDav ? track.title : station?.name}
                </div>
                <div className="flex items-center gap-1.5 text-[12px] font-medium text-[#242936] dark:text-[#CBD5E1] md:mt-0.5 md:text-[13px]">
                  <span className="font-mono-tuner shrink-0 font-semibold text-[#101319] dark:text-[#F1F5F9]">
                    {isWebDav ? track.extension : station?.frequency}
                  </span>
                  <span aria-hidden="true">·</span>
                  <span className="hidden sm:inline shrink-0 truncate max-w-[120px]">
                    {isWebDav ? track.artist : station?.city}
                  </span>
                  <span className="hidden sm:inline" aria-hidden="true">
                    ·
                  </span>
                  <PlayerBarStatusLine
                    isWebDav={isWebDav}
                    status={status}
                    errorMessage={errorMessage}
                    isReconnecting={isReconnecting}
                    reconnectAttempt={reconnectAttempt}
                    reconnectSecondsLeft={reconnectSecondsLeft}
                    subscribeProgress={subscribeProgress}
                    getProgressSnapshot={getProgressSnapshot}
                  />
                </div>
              </div>
            </button>

            {/* Center / Thumb Transport Controls */}
            <div className="flex items-center gap-0.5 sm:gap-2.5 shrink-0">
              <button
                type="button"
                onClick={onPrev}
                aria-label={isWebDav ? '上一首歌曲' : '上一家电台'}
                className="hidden sm:flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#D1D5DB] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
              >
                <SkipBack className="h-4 w-4" />
              </button>

              <button
                type="button"
                onClick={onTogglePlayPause}
                aria-label={isPlaying || isConnecting ? '暂停播放' : '开始播放'}
                className="flex h-11 w-11 items-center justify-center rounded-full text-white transition-transform duration-150 active:scale-90 md:ios-glass-btn-primary md:hover:scale-105 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
              >
                <span className="ios-glass-btn-primary flex h-9 w-9 items-center justify-center rounded-full md:h-auto md:w-auto md:border-0 md:bg-transparent md:shadow-none">
                  {isConnecting ? (
                    <Loader2 className="h-4 w-4 animate-spin md:h-5 md:w-5" />
                  ) : isPlaying ? (
                    <Pause className="h-4 w-4 md:h-5 md:w-5" />
                  ) : (
                    <Play className="h-4 w-4 translate-x-0.5 md:h-5 md:w-5" />
                  )}
                </span>
              </button>

              <button
                type="button"
                onClick={onNext}
                aria-label={isWebDav ? '下一首歌曲' : '下一家电台'}
                className="flex h-11 w-11 items-center justify-center rounded-full text-[#5A606D] transition-transform active:scale-90 hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#D1D5DB] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
              >
                <SkipForward className="h-4 w-4" />
              </button>
            </div>

            {/* Right: Favorite / Sleep Timer / Volume / Expand (desktop) */}
            <div className="hidden md:flex flex-1 items-center justify-end gap-1.5">
              {!isWebDav && station && (
                <button
                  type="button"
                  onClick={() => onToggleFavorite(station.id)}
                  aria-label={isFavorite ? '取消收藏' : '收藏当前电台'}
                  className="flex h-10 w-10 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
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
                  className={`flex h-10 items-center gap-1.5 rounded-full px-2.5 text-xs font-medium transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:hover:bg-white/10 ${
                    sleepSecondsLeft !== null
                      ? 'text-[#E13B2B]'
                      : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                  }`}
                >
                  <Moon className="h-4 w-4" aria-hidden="true" />
                  {sleepSecondsLeft !== null && (
                    <span className="font-mono-tuner">{formatDuration(sleepSecondsLeft)}</span>
                  )}
                </button>

                {sleepMenuOpen && (
                  <div className="ios-glass-sheet absolute right-0 bottom-13 w-48 rounded-2xl border p-2 shadow-2xl">
                    <div className="px-2 py-1 text-[11px] text-[#5A606D] dark:text-[#9CA3AF]">
                      睡眠定时关闭
                    </div>
                    {[15, 30, 45, 60].map((mins) => (
                      <button
                        key={mins}
                        type="button"
                        onClick={() => {
                          onSetSleepTimer(mins);
                          setSleepMenuOpen(false);
                        }}
                        className="flex w-full items-center justify-between rounded-xl px-2.5 py-2 text-left text-xs text-[#18191C] hover:bg-black/5 dark:text-[#F5F2EB] dark:hover:bg-white/10"
                      >
                        <span>{mins} 分钟</span>
                      </button>
                    ))}
                    <div className="mt-1 flex items-center gap-1.5 border-t border-black/10 pt-2 dark:border-white/10">
                      <input
                        type="number"
                        min={1}
                        max={240}
                        inputMode="numeric"
                        value={customSleepMinutes}
                        onChange={(e) => setCustomSleepMinutes(e.target.value)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            const val = parseInt(customSleepMinutes, 10);
                            if (Number.isFinite(val) && val > 0) {
                              onSetSleepTimer(Math.min(240, Math.max(1, val)));
                              setSleepMenuOpen(false);
                            }
                          }
                        }}
                        aria-label="自定义定时分钟数"
                        className="font-mono-tuner h-8 w-16 rounded-lg border border-black/15 bg-white/80 px-2 text-center text-xs text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/20 dark:bg-white/10 dark:text-[#F5F2EB]"
                      />
                      <span className="text-[11px] text-[#5A606D] dark:text-[#9CA3AF]">分</span>
                      <button
                        type="button"
                        onClick={() => {
                          const val = parseInt(customSleepMinutes, 10);
                          if (Number.isFinite(val) && val > 0) {
                            onSetSleepTimer(Math.min(240, Math.max(1, val)));
                            setSleepMenuOpen(false);
                          }
                        }}
                        className="ios-glass-btn-primary ml-auto h-8 rounded-lg px-2.5 text-[11px] font-semibold text-white"
                      >
                        设定
                      </button>
                    </div>
                    {sleepSecondsLeft !== null && (
                      <button
                        type="button"
                        onClick={() => {
                          onSetSleepTimer(null);
                          setSleepMenuOpen(false);
                        }}
                        className="mt-1.5 flex w-full items-center rounded-xl border-t border-black/10 px-2.5 py-2 text-left text-xs text-[#DC2626] hover:bg-black/5 dark:border-white/10 dark:text-[#F87171] dark:hover:bg-white/10"
                      >
                        取消定时
                      </button>
                    )}
                  </div>
                )}
              </div>

              {isWebDav ? (
                <button
                  type="button"
                  onClick={onOpenLibrary}
                  aria-label="返回个人曲库"
                  className="flex h-10 w-10 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
                >
                  <HardDrive className="h-4 w-4" />
                </button>
              ) : (
                <button
                  type="button"
                  onClick={onOpenDetail}
                  aria-label="打开节目单"
                  className="flex h-10 w-10 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
                >
                  <ListMusic className="h-4 w-4" />
                </button>
              )}

              {airplayAvailable && onOpenAirPlay && (
                <button
                  type="button"
                  onClick={onOpenAirPlay}
                  aria-label="隔空播放 (AirPlay)"
                  title="隔空播放 (AirPlay)"
                  className={`flex h-10 w-10 items-center justify-center rounded-full transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:hover:bg-white/10 ${
                    airplayActive
                      ? 'text-[#E13B2B]'
                      : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                  }`}
                >
                  <Airplay className="h-4 w-4" />
                </button>
              )}

              <button
                type="button"
                onClick={onOpenNowPlaying}
                aria-label="打开播放器面板"
                className="flex h-10 w-10 items-center justify-center rounded-full text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
              >
                <Maximize2 className="h-4 w-4" />
              </button>

              <div className="ml-1 flex items-center gap-2">
                <button
                  type="button"
                  onClick={onToggleMute}
                  aria-label={isMuted || (!isIosHardwareVolumeOnly && volume === 0) ? '取消静音' : '静音'}
                  title={
                    isIosHardwareVolumeOnly
                      ? 'iOS 直出模式请使用侧边物理音量键调节（点击可一键静音）'
                      : undefined
                  }
                  className={`flex h-10 w-10 items-center justify-center rounded-full transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:hover:bg-white/10 ${
                    isMuted
                      ? 'text-[#E13B2B]'
                      : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                  }`}
                >
                  {isMuted || (!isIosHardwareVolumeOnly && volume === 0) ? (
                    <VolumeX className="h-4 w-4" />
                  ) : (
                    <Volume2 className="h-4 w-4" />
                  )}
                </button>
                {!isIosHardwareVolumeOnly && (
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
                )}
              </div>
            </div>
          </div>

          {isWebDav && (
            <div className="md:hidden">
              <WebDavProgressBars
                subscribeProgress={subscribeProgress}
                getProgressSnapshot={getProgressSnapshot}
                onSeekTrack={onSeekTrack}
              />
            </div>
          )}
        </div>
      )}

      {/* Separated Mobile Native 5-Tab Floating Liquid Glass Pill Dock */}
      <nav
        aria-label="底部主导航"
        className="pointer-events-auto ios-glass-dock grid h-[60px] grid-cols-5 items-center rounded-[26px] px-2 md:hidden"
      >
        {mobileTabs.map(({ id, label, isActive, Icon }) => (
          <button
            key={id}
            type="button"
            onClick={() => onSelectNav(id)}
            aria-current={isActive ? 'page' : undefined}
            className={`relative isolate flex h-full min-h-[44px] flex-col items-center justify-center gap-0.5 rounded-[20px] transition-all duration-200 active:scale-95 ${
              isActive
                ? 'text-[#D62E1E] dark:text-[#FF6B5B]'
                : 'text-[#1C202B] hover:text-[#0B0E14] dark:text-[#E2E8F0] dark:hover:text-white'
            }`}
          >
            {isActive && (
              <span
                aria-hidden="true"
                className="ios-glass-lens-pill absolute inset-x-1 inset-y-1 -z-10 rounded-[18px]"
              />
            )}
            <Icon className="h-5 w-5" strokeWidth={isActive ? 2.35 : 1.9} aria-hidden="true" />
            <span
              className={`text-[12px] leading-tight tracking-tight ${
                isActive ? 'font-bold' : 'font-semibold'
              }`}
            >
              {label}
            </span>
          </button>
        ))}
      </nav>
    </div>
  );
}
