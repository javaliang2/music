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
    <header className="ios-glass-bar sticky top-0 z-40 pt-[env(safe-area-inset-top)]">
      <div className="mx-auto flex h-12 max-w-[1280px] items-center justify-between gap-4 px-4 sm:px-6 md:h-auto md:gap-6 md:py-3.5">
        {/* Zone 1: Single-line wordmark */}
        <button
          type="button"
          onClick={() => onSelectNav('discover')}
          className="font-serif-editorial text-lg font-bold tracking-tight text-[#18191C] whitespace-nowrap shrink-0 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] md:text-xl"
        >
          星海调频
        </button>

        {/* Zone 2: iOS Liquid Glass segmented nav links (desktop) */}
        <nav
          aria-label="主导航"
          className="ios-glass-inset hidden md:flex items-center gap-1 rounded-full p-1 text-sm font-medium text-[#3F4554] dark:text-[#C4CCD9]"
        >
          {NAV_ITEMS.map((item) => {
            const isActive = activeNav === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectNav(item.id)}
                className={`relative rounded-full px-3 py-1.5 text-[13px] whitespace-nowrap shrink-0 transition-all duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] lg:px-3.5 ${
                  isActive
                    ? 'ios-glass-lens-pill font-semibold text-[#18191C] dark:text-[#F5F2EB]'
                    : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]'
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
            className="ios-glass-control flex h-10 w-10 items-center justify-center rounded-full text-[#3F4554] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-[#F5F2EB] md:h-9 md:w-9"
          >
            <SlidersHorizontal className="h-[18px] w-[18px] md:h-4 md:w-4" aria-hidden="true" />
          </button>

          <button
            type="button"
            onClick={onToggleTheme}
            aria-label={themeLabel}
            title={themeLabel}
            className="ios-glass-control flex h-10 w-10 items-center justify-center rounded-full text-[#3F4554] transition-transform active:scale-90 hover:text-[#18191C] dark:text-[#CBD5E1] dark:hover:text-[#F5F2EB] md:hidden"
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
            className="ios-glass-btn-primary hidden md:inline-flex rounded-full px-4 py-2 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform duration-150 active:scale-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
          >
            调频漫游
          </button>
        </div>
      </div>
    </header>
  );
}
