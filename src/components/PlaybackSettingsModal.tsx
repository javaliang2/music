import { useEffect, useState } from 'react';
import {
  Check,
  Moon,
  SlidersHorizontal,
  Sun,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import type { AudioChannelMode, AudioSettings, BoostDb, EqPreset } from '../types/radio.ts';
import {
  BOOST_OPTIONS,
  EQ_PRESET_CONFIGS,
  EQ_PRESET_ORDER,
  isIosDevice,
} from '../utils/audioDsp.ts';

interface PlaybackSettingsModalProps {
  isOpen: boolean;
  onClose: () => void;
  volume: number;
  isMuted: boolean;
  channelMode?: AudioChannelMode;
  onVolumeChange: (val: number) => void;
  onToggleMute: () => void;
  audioSettings: AudioSettings;
  onEqPresetChange: (preset: EqPreset) => void;
  onBoostDbChange: (db: BoostDb) => void;
  onPreferHighQualityChange: (enabled: boolean) => void;
  onSmartIosRoutingChange: (enabled: boolean) => void;
  sleepSecondsLeft: number | null;
  onSetSleepTimer: (minutes: number | null) => void;
  isDark: boolean;
  onToggleTheme: () => void;
}

function formatRemainingTime(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds));
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export function PlaybackSettingsModal({
  isOpen,
  onClose,
  volume,
  isMuted,
  channelMode = 'direct',
  onVolumeChange,
  onToggleMute,
  audioSettings,
  onEqPresetChange,
  onBoostDbChange,
  onPreferHighQualityChange,
  onSmartIosRoutingChange,
  sleepSecondsLeft,
  onSetSleepTimer,
  isDark,
  onToggleTheme,
}: PlaybackSettingsModalProps) {
  useEffect(() => {
    if (!isOpen) return;
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [isOpen, onClose]);

  const [customSleepOpen, setCustomSleepOpen] = useState(false);
  const [customMinutes, setCustomMinutes] = useState('25');

  if (!isOpen) return null;

  const isIosHardwareVolumeOnly = isIosDevice() && channelMode === 'direct';
  const displayVol = isMuted ? 0 : volume;
  const activeMinutesGuess =
    sleepSecondsLeft !== null ? Math.ceil(sleepSecondsLeft / 60) : null;
  const isCustomActive =
    sleepSecondsLeft !== null &&
    activeMinutesGuess !== null &&
    ![15, 30, 45, 60].includes(activeMinutesGuess);

  const applyCustomSleep = () => {
    const parsed = parseInt(customMinutes, 10);
    if (Number.isFinite(parsed) && parsed > 0) {
      onSetSleepTimer(Math.min(240, Math.max(1, parsed)));
      setCustomSleepOpen(false);
    }
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="播放与音效设置"
      className="fixed inset-0 z-50 flex items-end justify-center sm:items-center sm:p-4"
    >
      <div
        onClick={onClose}
        className="fixed inset-0 bg-slate-900/35 backdrop-blur-md transition-opacity dark:bg-slate-950/45"
      />

      <div className="ios-glass-sheet animate-sheet-up relative z-10 max-h-[88dvh] w-full overflow-y-auto rounded-t-[30px] border px-5 pt-4 pb-[calc(env(safe-area-inset-bottom)+1.5rem)] sm:max-w-lg sm:rounded-[30px] sm:p-6">
        <div className="mx-auto mb-3 h-1 w-10 rounded-full bg-black/15 dark:bg-white/25 sm:hidden" />

        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <span className="ios-glass-control flex h-9 w-9 items-center justify-center rounded-full text-[#E13B2B]">
              <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
            </span>
            <div>
              <h2 className="text-base font-bold text-[#18191C] dark:text-[#F5F2EB]">
                播放与音效设置
              </h2>
              <p className="text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                音量调节 · EQ 音效 · 睡眠定时 · 主题色调
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="关闭设置面板"
            className="ios-glass-control flex h-9 w-9 items-center justify-center rounded-full text-[#3F4554] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mt-5 space-y-4">
          {/* Volume */}
          <section className="ios-glass-card rounded-2xl p-4">
            <div className="mb-2.5 flex items-center justify-between">
              <span className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                {isIosHardwareVolumeOnly
                  ? '静音与硬件音量'
                  : isIosDevice()
                    ? '软件增益微调'
                    : '音量调节'}
              </span>
              <span className="font-mono-tuner text-xs font-semibold text-[#E13B2B]">
                {isMuted
                  ? '已静音'
                  : isIosHardwareVolumeOnly
                    ? '使用侧边音量键'
                    : displayVol === 0
                      ? '已静音'
                      : `${Math.round(displayVol * 100)}%`}
              </span>
            </div>
            <div className="flex items-center gap-3">
              <button
                type="button"
                onClick={onToggleMute}
                aria-label={isMuted || (!isIosHardwareVolumeOnly && displayVol === 0) ? '取消静音' : '静音'}
                className={`ios-glass-control flex h-10 w-10 shrink-0 items-center justify-center rounded-xl transition-transform active:scale-90 ${
                  isMuted ? 'border-[#E13B2B]/50 text-[#E13B2B]' : 'text-[#3F4554] dark:text-[#CBD5E1]'
                }`}
              >
                {isMuted || (!isIosHardwareVolumeOnly && displayVol === 0) ? (
                  <VolumeX className="h-4 w-4" />
                ) : (
                  <Volume2 className="h-4 w-4" />
                )}
              </button>
              {isIosHardwareVolumeOnly ? (
                <div className="ios-glass-inset flex h-10 flex-1 items-center rounded-xl px-3 text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                  iOS 直出模式请使用机身侧边音量键调节，左侧可一键静音
                </div>
              ) : (
                <input
                  type="range"
                  min={0}
                  max={1}
                  step={0.02}
                  value={displayVol}
                  onChange={(e) => onVolumeChange(parseFloat(e.target.value))}
                  aria-label="音量调节"
                  className="studio-slider flex-1"
                />
              )}
            </div>
          </section>

          {/* Audio EQ & DSP */}
          <section className="ios-glass-card space-y-3 rounded-2xl p-4">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                音效与响度均衡
              </span>
              <span className="text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                {EQ_PRESET_CONFIGS[audioSettings.eqPreset].shortDesc}
              </span>
            </div>

            <div className="ios-glass-inset grid grid-cols-4 gap-1 rounded-2xl p-1">
              {EQ_PRESET_ORDER.map((presetId) => {
                const cfg = EQ_PRESET_CONFIGS[presetId];
                const active = audioSettings.eqPreset === presetId;
                return (
                  <button
                    key={presetId}
                    type="button"
                    onClick={() => onEqPresetChange(presetId)}
                    className={`min-h-10 rounded-xl px-1.5 text-xs font-medium transition-all active:scale-95 ${
                      active
                        ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                        : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-white'
                    }`}
                  >
                    {cfg.label}
                  </button>
                );
              })}
            </div>

            <div className="ios-glass-inset grid grid-cols-3 gap-1 rounded-2xl p-1">
              {BOOST_OPTIONS.map((opt) => {
                const active = audioSettings.boostDb === opt.db;
                return (
                  <button
                    key={opt.db}
                    type="button"
                    onClick={() => onBoostDbChange(opt.db)}
                    className={`font-mono-tuner min-h-10 rounded-xl px-2 text-xs font-medium transition-all active:scale-95 ${
                      active
                        ? 'ios-glass-control font-semibold text-[#18191C] dark:bg-white/20 dark:text-[#F5F2EB]'
                        : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-white'
                    }`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => onPreferHighQualityChange(!audioSettings.preferHighQuality)}
                className={`flex min-h-10 items-center justify-center gap-1.5 rounded-2xl border px-3 text-xs font-medium transition-all active:scale-95 ${
                  audioSettings.preferHighQuality
                    ? 'border-[#E13B2B]/50 bg-[#E13B2B]/14 text-[#B91C1C] dark:text-[#FCA5A5]'
                    : 'ios-glass-control text-[#3F4554] dark:text-[#CBD5E1]'
                }`}
              >
                {audioSettings.preferHighQuality && (
                  <Check className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                )}
                <span>高码率优先</span>
              </button>

              <button
                type="button"
                onClick={() => onSmartIosRoutingChange(!audioSettings.smartIosRouting)}
                className={`flex min-h-10 items-center justify-center gap-1.5 rounded-2xl border px-3 text-xs font-medium transition-all active:scale-95 ${
                  audioSettings.smartIosRouting
                    ? 'ios-glass-control font-semibold text-[#18191C] dark:bg-white/20 dark:text-[#F5F2EB]'
                    : 'ios-glass-control text-[#3F4554] opacity-80 dark:text-[#CBD5E1]'
                }`}
              >
                {audioSettings.smartIosRouting && (
                  <Check className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                )}
                <span>后台稳播</span>
              </button>
            </div>
          </section>

          {/* Sleep Timer */}
          <section className="ios-glass-card rounded-2xl p-4">
            <div className="mb-2.5 flex items-center justify-between">
              <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                <Moon className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                <span>睡眠定时关闭</span>
              </span>
              {sleepSecondsLeft !== null && (
                <span className="font-mono-tuner text-xs font-semibold text-[#E13B2B]">
                  剩余 {formatRemainingTime(sleepSecondsLeft)}
                </span>
              )}
            </div>
            <div className="flex flex-wrap gap-2">
              {[null, 15, 30, 45, 60].map((mins) => {
                const selected =
                  mins === null
                    ? sleepSecondsLeft === null
                    : sleepSecondsLeft !== null && activeMinutesGuess === mins;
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
                  customSleepOpen || isCustomActive
                    ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                    : 'ios-glass-control text-[#3F4554] dark:text-[#CBD5E1]'
                }`}
              >
                {isCustomActive ? `自定义 ${activeMinutesGuess}分` : '自定义'}
              </button>
            </div>
            {customSleepOpen && (
              <div className="ios-glass-inset mt-3 flex items-center gap-2 rounded-2xl p-2">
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
          </section>

          {/* Theme Switcher */}
          <section className="ios-glass-card flex items-center justify-between gap-3 rounded-2xl p-4">
            <div>
              <div className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                界面主题色调
              </div>
              <div className="mt-0.5 text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                {isDark ? '当前：柔雾暮色玻璃' : '当前：日间清透玻璃'}
              </div>
            </div>
            <button
              type="button"
              onClick={onToggleTheme}
              className="ios-glass-control flex h-10 items-center gap-2 rounded-full px-4 text-xs font-medium text-[#18191C] transition-transform active:scale-95 dark:text-[#F5F2EB]"
            >
              {isDark ? (
                <>
                  <Sun className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                  <span>切换浅色</span>
                </>
              ) : (
                <>
                  <Moon className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                  <span>切换柔雾深灰</span>
                </>
              )}
            </button>
          </section>
        </div>
      </div>
    </div>
  );
}
