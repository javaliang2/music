import { Monitor, Moon, SlidersHorizontal, Sun } from 'lucide-react';
import type { ThemePreference } from '../hooks/useTheme.ts';
import { PWAInstallButton } from './PWAInstallButton.tsx';

export type NavSection = 'discover' | 'regions' | 'genres' | 'tv' | 'favorites' | 'library';

interface TopBarProps {
  activeNav: NavSection;
  themePreference: ThemePreference;
  isDark: boolean;
  onToggleTheme: () => void;
  onSelectNav: (section: NavSection) => void;
  onRandomTune: () => void;
  onOpenSettings: () => void;
}

const NAV_ITEMS: { id: NavSection; label: string }[] = [
  { id: 'discover', label: '发现电台' },
  { id: 'regions', label: '地区频段' },
  { id: 'genres', label: '音乐流派' },
  { id: 'tv', label: '电视直播' },
  { id: 'favorites', label: '我的收藏' },
  { id: 'library', label: '个人曲库' },
];

export function TopBar({
  activeNav,
  themePreference,
  onToggleTheme,
  onSelectNav,
  onRandomTune,
  onOpenSettings,
}: TopBarProps) {
  const themeLabel =
    themePreference === 'system'
      ? '当前跟随系统主题（点击切换为浅色模式）'
      : themePreference === 'light'
        ? '当前为日间浅色模式（点击切换为深色模式）'
        : '当前为夜间深色模式（点击切换为跟随系统）';

  return (
    <header className="ios-glass-bar sticky top-0 z-40 antialiased pt-[env(safe-area-inset-top)]">
      <div className="mx-auto flex h-12 max-w-[1440px] items-center justify-between gap-2 px-4 sm:px-6 md:h-auto md:gap-3 md:py-3 lg:gap-6 lg:px-8">
        {/* Zone 1: Single-line wordmark */}
        <button
          type="button"
          onClick={() => onSelectNav('discover')}
          className="font-serif-editorial text-lg font-bold tracking-tight text-[#0F172A] whitespace-nowrap shrink-0 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#E13B2B] dark:text-white lg:text-xl"
        >
          星海调频
        </button>

        {/* Zone 2: Crisp segmented nav links (desktop & tablet) */}
        <nav
          aria-label="主导航"
          className="no-scrollbar hidden min-w-0 items-center gap-0.5 overflow-x-auto rounded-full border border-black/[0.08] bg-black/[0.04] p-1 text-sm font-medium dark:border-white/[0.11] dark:bg-white/[0.06] md:flex lg:gap-1"
        >
          {NAV_ITEMS.map((item) => {
            const isActive = activeNav === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectNav(item.id)}
                className={`relative rounded-full px-2.5 py-1.5 text-xs whitespace-nowrap shrink-0 transition-all duration-150 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] lg:px-3.5 lg:text-[13px] xl:px-4 ${
                  isActive
                    ? 'bg-white font-semibold text-[#C8281B] shadow-[0_1px_4px_rgba(15,23,42,0.10)] ring-1 ring-black/[0.07] dark:bg-[#273147] dark:text-[#FF7A6B] dark:ring-white/[0.14]'
                    : 'text-[#2C3340] hover:bg-white/70 hover:text-[#0F172A] dark:text-[#CBD5E1] dark:hover:bg-white/[0.08] dark:hover:text-white'
                }`}
              >
                {item.label}
              </button>
            );
          })}
        </nav>

        {/* Zone 3: Top controls including settings, theme, and random tune */}
        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            onClick={onOpenSettings}
            aria-label="播放与音效设置"
            title="播放与音效设置"
            className="flex h-10 w-10 items-center justify-center rounded-full border border-black/[0.10] bg-white/95 text-[#2C3340] shadow-xs transition-all active:scale-90 hover:border-black/[0.18] hover:bg-white hover:text-[#0F172A] dark:border-white/[0.14] dark:bg-[#222B3E] dark:text-[#E2E8F0] dark:hover:bg-[#2B354C] dark:hover:text-white md:h-9 md:w-9"
          >
            <SlidersHorizontal className="h-[18px] w-[18px] md:h-4 md:w-4" aria-hidden="true" />
          </button>

          <button
            type="button"
            onClick={onToggleTheme}
            aria-label={themeLabel}
            title={themeLabel}
            className="flex h-10 w-10 items-center justify-center rounded-full border border-black/[0.10] bg-white/95 text-[#2C3340] shadow-xs transition-all active:scale-90 hover:bg-white dark:border-white/[0.14] dark:bg-[#222B3E] dark:text-[#E2E8F0] dark:hover:bg-[#2B354C] md:hidden"
          >
            {themePreference === 'system' ? (
              <Monitor className="h-[18px] w-[18px] text-[#E13B2B]" aria-hidden="true" />
            ) : themePreference === 'light' ? (
              <Sun className="h-[18px] w-[18px] text-[#E13B2B]" aria-hidden="true" />
            ) : (
              <Moon className="h-[18px] w-[18px] text-[#E13B2B]" aria-hidden="true" />
            )}
          </button>

          <div className="md:hidden">
            <PWAInstallButton compact />
          </div>

          <button
            type="button"
            onClick={onRandomTune}
            className="ios-glass-btn-primary hidden md:inline-flex rounded-full px-4 py-2 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform duration-150 active:scale-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-white dark:focus-visible:outline-[#F5F2EB]"
          >
            调频漫游
          </button>
        </div>
      </div>
    </header>
  );
}
