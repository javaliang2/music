import { PWAInstallButton } from './PWAInstallButton.tsx';

export type NavSection = 'discover' | 'regions' | 'genres' | 'favorites' | 'library';

interface TopBarProps {
  activeNav: NavSection;
  onSelectNav: (section: NavSection) => void;
  onRandomTune: () => void;
}

const NAV_ITEMS: { id: NavSection; label: string }[] = [
  { id: 'discover', label: '发现电台' },
  { id: 'regions', label: '地区频段' },
  { id: 'genres', label: '音乐流派' },
  { id: 'favorites', label: '我的收藏' },
  { id: 'library', label: '个人曲库' },
];

export function TopBar({ activeNav, onSelectNav, onRandomTune }: TopBarProps) {
  return (
    <header className="relative z-40 border-b border-black/10 bg-[#F7F6F3]/90 backdrop-blur-md dark:border-white/10 dark:bg-[#0B0C0E]/90 md:sticky md:top-0">
      <div className="mx-auto flex h-13 max-w-[1280px] items-center justify-between gap-4 px-4 sm:px-6 md:h-auto md:gap-8 md:py-4">
        {/* Zone 1: Single-line wordmark */}
        <button
          type="button"
          onClick={() => onSelectNav('discover')}
          className="font-serif-editorial text-lg font-bold tracking-tight text-[#18191C] whitespace-nowrap shrink-0 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] md:text-xl"
        >
          星海调频
        </button>

        {/* Zone 2: 5 concise single-line nav links (desktop) */}
        <nav
          aria-label="主导航"
          className="hidden md:flex items-center gap-7 text-sm font-medium text-[#5A606D] dark:text-[#9CA3AF]"
        >
          {NAV_ITEMS.map((item) => {
            const isActive = activeNav === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectNav(item.id)}
                className={`relative py-1 whitespace-nowrap shrink-0 transition-colors duration-150 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#E13B2B] ${
                  isActive
                    ? 'text-[#18191C] dark:text-[#F5F2EB]'
                    : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                }`}
              >
                {item.label}
                {isActive && (
                  <span
                    aria-hidden="true"
                    className="absolute inset-x-0 -bottom-0.5 h-0.5 bg-[#E13B2B]"
                  />
                )}
              </button>
            );
          })}
        </nav>

        {/* Zone 3: 1 primary action on desktop; compact install + roam on mobile single row */}
        <div className="flex items-center gap-2 shrink-0">
          <div className="md:hidden">
            <PWAInstallButton compact />
          </div>
          <button
            type="button"
            onClick={onRandomTune}
            className="hidden md:inline-flex rounded-lg bg-[#E13B2B] px-4 py-2 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-colors duration-150 hover:bg-[#C93122] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
          >
            调频漫游
          </button>
        </div>
      </div>
    </header>
  );
}
