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
    <header className="sticky top-0 z-40 border-b border-white/10 bg-[#0B0C0E]/90 backdrop-blur-md">
      <div className="mx-auto flex max-w-[1280px] items-center justify-between gap-8 px-6 py-4">
        {/* Zone 1: Single-line wordmark */}
        <button
          type="button"
          onClick={() => onSelectNav('discover')}
          className="font-serif-editorial text-xl font-bold tracking-tight text-[#F5F2EB] whitespace-nowrap shrink-0 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#E13B2B]"
        >
          声屿调频
        </button>

        {/* Zone 2: 4 concise single-line nav links */}
        <nav
          aria-label="主导航"
          className="hidden md:flex items-center gap-7 text-sm font-medium text-[#9CA3AF]"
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
                    ? 'text-[#F5F2EB]'
                    : 'text-[#9CA3AF] hover:text-[#F5F2EB]'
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

        {/* Zone 3: 1 primary action */}
        <div className="flex items-center shrink-0">
          <button
            type="button"
            onClick={onRandomTune}
            className="rounded-lg bg-[#E13B2B] px-4 py-2 text-xs font-semibold text-[#F5F2EB] whitespace-nowrap shrink-0 transition-colors duration-150 hover:bg-[#C93122] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#F5F2EB]"
          >
            调频漫游
          </button>
        </div>
      </div>

      {/* Mobile horizontal nav row (compact) */}
      <nav
        aria-label="移动端导航"
        className="flex md:hidden items-center gap-5 overflow-x-auto border-t border-white/5 px-6 py-2 text-xs font-medium text-[#9CA3AF]"
      >
        {NAV_ITEMS.map((item) => {
          const isActive = activeNav === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelectNav(item.id)}
              className={`py-1 whitespace-nowrap shrink-0 ${
                isActive ? 'text-[#F5F2EB] underline decoration-[#E13B2B] underline-offset-4' : ''
              }`}
            >
              {item.label}
            </button>
          );
        })}
      </nav>
    </header>
  );
}
