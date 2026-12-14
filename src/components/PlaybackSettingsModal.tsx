import { useEffect, useState } from 'react';
import {
  Check,
  Globe,
  Loader2,
  Monitor,
  Moon,
  SlidersHorizontal,
  Sun,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import type { ThemePreference } from '../hooks/useTheme.ts';
import type {
  AudioChannelMode,
  AudioSettings,
  BoostDb,
  EqPreset,
  ProxyRoutingMode,
  StreamRoutingSettings,
} from '../types/radio.ts';
import {
  BOOST_OPTIONS,
  EQ_PRESET_CONFIGS,
  EQ_PRESET_ORDER,
  isIosDevice,
} from '../utils/audioDsp.ts';
import { isLocalHttpContext, normalizeProxyOrigin } from '../utils/streamRouting.ts';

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
  streamRouting: StreamRoutingSettings;
  serverCnProxyOrigin: string | null;
  effectiveCnProxyOrigin: string | null;
  onUpdateStreamRouting: (patch: Partial<StreamRoutingSettings>) => void;
  sleepSecondsLeft: number | null;
  onSetSleepTimer: (minutes: number | null) => void;
  themePreference: ThemePreference;
  isDark: boolean;
  onSetTheme: (pref: ThemePreference) => void;
  ecoGlass: boolean;
  onSetEcoGlass: (enabled: boolean) => void;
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
  streamRouting,
  serverCnProxyOrigin,
  effectiveCnProxyOrigin,
  onUpdateStreamRouting,
  sleepSecondsLeft,
  onSetSleepTimer,
  themePreference,
  isDark,
  onSetTheme,
  ecoGlass,
  onSetEcoGlass,
}: PlaybackSettingsModalProps) {
  useEffect(() => {
    if (!isOpen) return;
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

  const [customSleepOpen, setCustomSleepOpen] = useState(false);
  const [customMinutes, setCustomMinutes] = useState('25');
  const [draftProxyOrigin, setDraftProxyOrigin] = useState(streamRouting.customCnProxyOrigin);
  const [proxyFeedback, setProxyFeedback] = useState<{
    tone: 'ok' | 'error';
    text: string;
  } | null>(null);
  const [testingProxy, setTestingProxy] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setDraftProxyOrigin(streamRouting.customCnProxyOrigin);
      setProxyFeedback(null);
    }
  }, [isOpen, streamRouting.customCnProxyOrigin]);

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

  const applyCustomProxyOrigin = () => {
    const trimmed = draftProxyOrigin.trim();
    if (!trimmed) {
      onUpdateStreamRouting({ customCnProxyOrigin: '' });
      setProxyFeedback({
        tone: 'ok',
        text: serverCnProxyOrigin
          ? `已恢复使用服务端默认节点（${serverCnProxyOrigin}）`
          : '已清除自定义中转节点',
      });
      return;
    }
    const normalized = normalizeProxyOrigin(trimmed, isLocalHttpContext());
    if (!normalized) {
      setProxyFeedback({
        tone: 'error',
        text: '请输入有效的 HTTPS 域名（例如 https://cn-relay.example.com）',
      });
      return;
    }
    if (typeof window !== 'undefined' && normalized === window.location.origin) {
      setProxyFeedback({
        tone: 'error',
        text: '不能填写当前主站自身地址，请填写第二台国内/亚太节点域名',
      });
      return;
    }
    setDraftProxyOrigin(normalized);
    onUpdateStreamRouting({ customCnProxyOrigin: normalized });
    setProxyFeedback({ tone: 'ok', text: `已启用节点：${normalized}` });
  };

  const testProxyHealth = async () => {
    const trimmed = draftProxyOrigin.trim();
    const targetOrigin = trimmed
      ? normalizeProxyOrigin(trimmed, isLocalHttpContext())
      : effectiveCnProxyOrigin;

    if (!targetOrigin) {
      setProxyFeedback({
        tone: 'error',
        text: '请先输入有效的 HTTPS 中转节点域名，或在服务端配置默认节点',
      });
      return;
    }

    setTestingProxy(true);
    setProxyFeedback(null);
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 5000);
    const startedAt = performance.now();

    try {
      const res = await fetch(`${targetOrigin}/api/health`, {
        signal: controller.signal,
        cache: 'no-store',
      });
      const elapsedMs = Math.max(1, Math.round(performance.now() - startedAt));
      if (!res.ok) {
        setProxyFeedback({ tone: 'error', text: `节点响应异常（HTTP ${res.status}）` });
        return;
      }
      const data = (await res.json().catch(() => null)) as { ok?: boolean; nodeRegion?: string } | null;
      if (!data?.ok) {
        setProxyFeedback({ tone: 'error', text: '目标地址不是有效的星海调频中转服务' });
        return;
      }
      const regionSuffix =
        data.nodeRegion && data.nodeRegion !== 'primary' ? ` · 区域 ${data.nodeRegion}` : '';
      const needsApplyHint =
        Boolean(trimmed) && targetOrigin !== streamRouting.customCnProxyOrigin
          ? '（点击「应用」即可启用）'
          : '';
      setProxyFeedback({
        tone: 'ok',
        text: `连通正常 · ${elapsedMs} ms${regionSuffix}${needsApplyHint}`,
      });
    } catch {
      setProxyFeedback({
        tone: 'error',
        text: '连接超时或跨域受限，请确认节点已部署 HTTPS 并开启 CORS',
      });
    } finally {
      window.clearTimeout(timer);
      setTestingProxy(false);
    }
  };

  const themeStatusText =
    themePreference === 'system'
      ? `当前：跟随系统（已适配${isDark ? '深色' : '浅色'}）`
      : isDark
        ? '当前：柔雾暮色玻璃'
        : '当前：日间清透玻璃';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="播放与音效设置"
      className="animate-sheet-up fixed inset-0 z-50 flex h-[100dvh] w-full flex-col overflow-hidden bg-[#DCE4F3]/90 text-[#18191C] backdrop-blur-3xl dark:bg-[#141A26]/90 dark:text-[#F5F2EB]"
    >
      {/* Chromatic studio refraction orbs matching main studio canvas */}
      <div aria-hidden="true" className="pointer-events-none fixed inset-0 -z-10 overflow-hidden">
        <div className="liquid-orb-a absolute -top-32 -right-28 h-[520px] w-[520px] rounded-full bg-[radial-gradient(circle,rgba(225,59,43,0.16)_0%,rgba(225,59,43,0)_66%)] dark:bg-[radial-gradient(circle,rgba(225,59,43,0.24)_0%,rgba(225,59,43,0)_66%)]" />
        <div className="liquid-orb-b absolute bottom-[-16%] -left-36 h-[480px] w-[480px] rounded-full bg-[radial-gradient(circle,rgba(59,130,246,0.16)_0%,rgba(59,130,246,0)_66%)] dark:bg-[radial-gradient(circle,rgba(96,165,250,0.20)_0%,rgba(96,165,250,0)_66%)]" />
      </div>

      {/* Full-Width Sticky Header */}
      <header className="ios-glass-bar shrink-0 pt-[env(safe-area-inset-top)]">
        <div className="mx-auto flex h-14 w-full max-w-4xl items-center justify-between gap-3 px-4 sm:h-16 sm:px-6">
          <div className="flex items-center gap-2.5">
            <span className="ios-glass-control flex h-9 w-9 items-center justify-center rounded-full text-[#E13B2B]">
              <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
            </span>
            <div>
              <h2 className="text-base font-bold text-[#18191C] dark:text-[#F5F2EB]">
                播放与音效设置
              </h2>
              <p className="text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                音量调节 · EQ 音效 · 节点分流 · 睡眠定时 · 主题色调
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="关闭设置页面"
            className="ios-glass-control flex h-10 items-center gap-1.5 rounded-full px-3.5 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 hover:bg-black/5 dark:text-[#F5F2EB] dark:hover:bg-white/10"
          >
            <X className="h-4 w-4" aria-hidden="true" />
            <span>完成</span>
          </button>
        </div>
      </header>

      {/* Full-Screen Scrollable Content */}
      <div className="flex-1 overflow-y-auto px-4 pt-5 pb-[calc(env(safe-area-inset-bottom)+2.5rem)] sm:px-6 sm:py-8">
        <div className="mx-auto grid w-full max-w-4xl grid-cols-1 gap-4 md:grid-cols-2 md:gap-5">
          {/* Volume */}
          <section className="ios-glass-card rounded-2xl p-4 sm:p-5">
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

          {/* Theme Switcher (Light / Dark / System) */}
          <section className="ios-glass-card flex flex-col justify-between gap-3 rounded-2xl p-4 sm:p-5">
            <div className="flex items-center justify-between gap-2">
              <div>
                <div className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                  界面主题色调
                </div>
                <div className="mt-0.5 text-[11px] text-[#3F4554] dark:text-[#CBD5E1]">
                  {themeStatusText}
                </div>
              </div>
            </div>

            <div
              role="radiogroup"
              aria-label="界面主题模式"
              className="ios-glass-inset grid grid-cols-3 gap-1 rounded-2xl p-1"
            >
              {(
                [
                  { id: 'light', label: '日间浅色', Icon: Sun },
                  { id: 'dark', label: '夜间深色', Icon: Moon },
                  { id: 'system', label: '跟随系统', Icon: Monitor },
                ] as { id: ThemePreference; label: string; Icon: typeof Sun }[]
              ).map(({ id, label, Icon }) => {
                const active = themePreference === id;
                return (
                  <button
                    key={id}
                    type="button"
                    role="radio"
                    aria-checked={active}
                    onClick={() => onSetTheme(id)}
                    className={`flex min-h-10 items-center justify-center gap-1.5 rounded-xl px-2 text-xs font-medium whitespace-nowrap transition-all active:scale-95 ${
                      active
                        ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                        : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-white'
                    }`}
                  >
                    <Icon className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                    <span>{label}</span>
                  </button>
                );
              })}
            </div>

            <div className="ios-glass-inset flex items-center justify-between gap-3 rounded-2xl px-3.5 py-2.5">
              <div className="min-w-0">
                <div className="text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                  省电简洁玻璃
                </div>
                <div className="mt-0.5 text-[11px] leading-snug text-[#3F4554] dark:text-[#CBD5E1]">
                  关闭实时毛玻璃模糊与背景流光动画，降低滑动 GPU 耗电
                </div>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={ecoGlass}
                aria-label="切换省电简洁玻璃模式"
                onClick={() => onSetEcoGlass(!ecoGlass)}
                className={`relative inline-flex h-7 w-12 shrink-0 cursor-pointer items-center rounded-full border p-0.5 transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] ${
                  ecoGlass
                    ? 'border-[#E13B2B] bg-[#E13B2B]'
                    : 'border-black/15 bg-black/10 dark:border-white/20 dark:bg-white/15'
                }`}
              >
                <span
                  aria-hidden="true"
                  className={`inline-block h-5.5 w-5.5 rounded-full bg-white shadow-sm transition-transform ${
                    ecoGlass ? 'translate-x-5' : 'translate-x-0'
                  }`}
                />
              </button>
            </div>
          </section>

          {/* Audio EQ & DSP */}
          <section className="ios-glass-card space-y-3 rounded-2xl p-4 sm:p-5">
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

          {/* Dual-Node Stream Routing */}
          <section className="ios-glass-card space-y-3 rounded-2xl p-4 sm:p-5">
            <div className="flex items-center justify-between gap-2">
              <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                <Globe className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                <span>双节点音频分流</span>
              </span>
              <span
                className="font-mono-tuner max-w-[58%] truncate text-[11px] text-[#3F4554] dark:text-[#CBD5E1]"
                title={effectiveCnProxyOrigin || undefined}
              >
                {effectiveCnProxyOrigin
                  ? `${streamRouting.customCnProxyOrigin ? '自定义' : '默认'}: ${effectiveCnProxyOrigin.replace(/^https?:\/\//, '')}`
                  : '当前仅用主站'}
              </span>
            </div>

            <div className="ios-glass-inset grid grid-cols-3 gap-1 rounded-2xl p-1">
              {(
                [
                  { id: 'auto', label: '智能分流' },
                  { id: 'cn-all', label: '优先亚太节点' },
                  { id: 'primary-only', label: '仅走当前主站' },
                ] as { id: ProxyRoutingMode; label: string }[]
              ).map((opt) => {
                const active = streamRouting.mode === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => onUpdateStreamRouting({ mode: opt.id })}
                    className={`min-h-9 rounded-xl px-1.5 text-[11px] font-medium transition-all active:scale-95 ${
                      active
                        ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                        : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-white'
                    }`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>

            <p className="text-[11px] leading-relaxed text-[#3F4554] dark:text-[#CBD5E1]">
              智能分流下，中国大陆电台将自动经国内/香港/新加坡节点中转（异常时自动回切主站），海外电台走当前主站；直连受限的 HLS 流也将自动切换服务端中继播放。
            </p>

            <div className="space-y-2">
              <div className="flex items-center gap-2">
                <input
                  type="url"
                  inputMode="url"
                  value={draftProxyOrigin}
                  onChange={(e) => setDraftProxyOrigin(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') applyCustomProxyOrigin();
                  }}
                  placeholder={serverCnProxyOrigin || 'https://cn-relay.example.com'}
                  aria-label="国内或亚太音频中转节点 HTTPS 地址"
                  className="font-mono-tuner h-9 min-w-0 flex-1 rounded-xl border border-black/15 bg-white/85 px-3 text-xs text-[#18191C] outline-none placeholder:text-[#6B7280] focus:border-[#E13B2B] dark:border-white/20 dark:bg-white/10 dark:text-[#F5F2EB] dark:placeholder:text-[#9CA3AF]"
                />
                <button
                  type="button"
                  onClick={applyCustomProxyOrigin}
                  className="ios-glass-btn-primary min-h-9 shrink-0 rounded-xl px-3 text-xs font-semibold text-white transition-transform active:scale-95"
                >
                  应用
                </button>
              </div>

              <div className="flex flex-wrap items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => {
                    void testProxyHealth();
                  }}
                  disabled={testingProxy}
                  className="ios-glass-control inline-flex min-h-8 items-center gap-1.5 rounded-xl px-3 text-[11px] font-medium text-[#18191C] transition-transform active:scale-95 disabled:opacity-60 dark:text-[#F5F2EB]"
                >
                  {testingProxy ? (
                    <Loader2 className="h-3 w-3 animate-spin text-[#E13B2B]" aria-hidden="true" />
                  ) : null}
                  <span>测试节点连通与延迟</span>
                </button>

                {streamRouting.customCnProxyOrigin && (
                  <button
                    type="button"
                    onClick={() => {
                      setDraftProxyOrigin('');
                      onUpdateStreamRouting({ customCnProxyOrigin: '' });
                      setProxyFeedback({ tone: 'ok', text: '已清除自定义节点地址' });
                    }}
                    className="text-[11px] text-[#3F4554] underline-offset-2 hover:underline dark:text-[#CBD5E1]"
                  >
                    清除自定义节点
                  </button>
                )}
              </div>

              {proxyFeedback && (
                <p
                  className={`text-[11px] font-medium ${
                    proxyFeedback.tone === 'ok'
                      ? 'text-emerald-700 dark:text-emerald-400'
                      : 'text-[#B91C1C] dark:text-[#FCA5A5]'
                  }`}
                >
                  {proxyFeedback.text}
                </p>
              )}
            </div>
          </section>

          {/* Sleep Timer */}
          <section className="ios-glass-card rounded-2xl p-4 sm:p-5 md:col-span-2">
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
        </div>
      </div>
    </div>
  );
}
