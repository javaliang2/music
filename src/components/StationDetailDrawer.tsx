import { useEffect, useRef, useState } from 'react';
import { CalendarClock, Heart, Pause, Play, Radio, X } from 'lucide-react';
import type { PlaybackStatus, RadioStation } from '../types/radio.ts';
import { StationArtwork } from './StationArtwork.tsx';

interface StationDetailDrawerProps {
  station: RadioStation | null;
  isOpen: boolean;
  isCurrent: boolean;
  status: PlaybackStatus;
  isFavorite: boolean;
  onClose: () => void;
  onPlay: (station: RadioStation) => void;
  onToggleFavorite: (id: string) => void;
}

export function StationDetailDrawer({
  station,
  isOpen,
  isCurrent,
  status,
  isFavorite,
  onClose,
  onPlay,
  onToggleFavorite,
}: StationDetailDrawerProps) {
  const [dragOffsetY, setDragOffsetY] = useState(0);
  const [isDragging, setIsDragging] = useState(false);
  const touchStartYRef = useRef<number | null>(null);

  useEffect(() => {
    if (!isOpen) {
      setDragOffsetY(0);
      setIsDragging(false);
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

  if (!isOpen || !station) return null;

  const isPlayingCurrent = isCurrent && (status === 'playing' || status === 'connecting');

  const handleTouchStart = (e: React.TouchEvent) => {
    touchStartYRef.current = e.touches[0].clientY;
    setIsDragging(true);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (touchStartYRef.current === null) return;
    const delta = e.touches[0].clientY - touchStartYRef.current;
    if (delta > 0) {
      setDragOffsetY(delta);
    }
  };

  const handleTouchEnd = () => {
    setIsDragging(false);
    if (dragOffsetY > 90) {
      setDragOffsetY(0);
      onClose();
    } else {
      setDragOffsetY(0);
    }
    touchStartYRef.current = null;
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/55 backdrop-blur-xs dark:bg-black/75 sm:items-stretch sm:justify-end"
      role="dialog"
      aria-modal="true"
      aria-label={`${station.name} 节目详情`}
      onClick={onClose}
    >
      <aside
        style={{
          transform: dragOffsetY > 0 ? `translate3d(0, ${dragOffsetY}px, 0)` : undefined,
          transition: isDragging ? 'none' : 'transform 220ms cubic-bezier(0.16, 1, 0.3, 1)',
        }}
        className="animate-sheet-up flex max-h-[88dvh] w-full flex-col rounded-t-3xl border-t border-black/10 bg-white pb-[env(safe-area-inset-bottom)] text-[#18191C] shadow-2xl dark:border-white/15 dark:bg-[#121418] dark:text-[#F5F2EB] sm:h-full sm:max-h-none sm:max-w-lg sm:rounded-none sm:border-t-0 sm:border-l"
        onClick={(e) => e.stopPropagation()}
      >
        <div
          onTouchStart={handleTouchStart}
          onTouchMove={handleTouchMove}
          onTouchEnd={handleTouchEnd}
          className="touch-none select-none"
        >
          <div className="mx-auto mt-3 h-1.5 w-10 shrink-0 rounded-full bg-black/15 dark:bg-white/20 sm:hidden" />
          <div className="flex items-center justify-between border-b border-black/10 px-5 py-3 dark:border-white/10 sm:px-6 sm:py-4">
            <div className="flex items-center gap-2 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
              <Radio className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
              <span>电台档案与节目单</span>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="关闭电台详情"
              className="flex h-11 w-11 items-center justify-center rounded-lg text-[#5A606D] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
            >
              <X className="h-5 w-5" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-5 sm:px-6 sm:py-6">
          <div className="aspect-[4/3] w-full overflow-hidden rounded-2xl border border-black/10 dark:border-white/10 sm:rounded-xl">
            <StationArtwork station={station} className="h-full w-full" />
          </div>

          <div className="mt-5 sm:mt-6">
            <div className="flex flex-wrap items-center gap-2 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
              <span className="font-mono-tuner font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                {station.frequency}
              </span>
              <span aria-hidden="true">·</span>
              <span>{station.regionLabel}</span>
              <span aria-hidden="true">·</span>
              <span>{station.city}</span>
              <span aria-hidden="true">·</span>
              <span>{station.genreLabel}</span>
            </div>

            <h2 className="font-serif-editorial mt-2 text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB]">
              {station.name}
            </h2>
            <p className="mt-1 text-sm text-[#5A606D] dark:text-[#9CA3AF]">{station.subtitle}</p>
            <p className="mt-4 text-sm leading-relaxed text-[#374151] dark:text-[#D1D5DB]">
              {station.description}
            </p>

            <div className="mt-6 flex items-center gap-3">
              <button
                type="button"
                onClick={() => onPlay(station)}
                className="flex h-12 flex-1 items-center justify-center gap-2 rounded-xl bg-[#E13B2B] px-5 text-sm font-semibold text-white transition-all active:scale-[0.98] hover:bg-[#C93122] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB] sm:h-11 sm:rounded-lg"
              >
                {isPlayingCurrent ? (
                  <>
                    <Pause className="h-4 w-4" aria-hidden="true" />
                    <span>暂停播放</span>
                  </>
                ) : (
                  <>
                    <Play className="h-4 w-4" aria-hidden="true" />
                    <span>立即收听直播</span>
                  </>
                )}
              </button>

              <button
                type="button"
                onClick={() => onToggleFavorite(station.id)}
                aria-label={isFavorite ? '取消收藏该电台' : '收藏该电台'}
                className={`flex h-12 items-center justify-center gap-2 rounded-xl border px-4 text-sm font-medium transition-all active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-[#E13B2B] sm:h-11 sm:rounded-lg ${
                  isFavorite
                    ? 'border-[#E13B2B]/60 bg-[#E13B2B]/10 text-[#18191C] dark:bg-[#E13B2B]/15 dark:text-[#F5F2EB]'
                    : 'border-black/10 bg-[#EFECE6] text-[#18191C] hover:bg-[#E6E2DA] dark:border-white/15 dark:bg-white/5 dark:text-[#D1D5DB] dark:hover:bg-white/10'
                }`}
              >
                <Heart
                  className={`h-4 w-4 ${isFavorite ? 'fill-[#E13B2B] text-[#E13B2B]' : ''}`}
                  aria-hidden="true"
                />
                <span>{isFavorite ? '已收藏' : '收藏'}</span>
              </button>
            </div>
          </div>

          {/* Technical Specs Row */}
          <div className="mt-8 grid grid-cols-3 border-y border-black/10 py-4 text-xs dark:border-white/10">
            <div>
              <div className="text-[#5A606D] dark:text-[#9CA3AF]">播出语言</div>
              <div className="mt-1 font-medium text-[#18191C] dark:text-[#F5F2EB]">
                {station.language}
              </div>
            </div>
            <div>
              <div className="text-[#5A606D] dark:text-[#9CA3AF]">音频编码</div>
              <div className="font-mono-tuner mt-1 font-medium text-[#18191C] dark:text-[#F5F2EB]">
                {station.codec} · {station.bitrate} kbps
              </div>
            </div>
            <div>
              <div className="text-[#5A606D] dark:text-[#9CA3AF]">当前栏目</div>
              <div className="mt-1 truncate font-medium text-[#18191C] dark:text-[#F5F2EB]">
                {station.currentProgram}
              </div>
            </div>
          </div>

          {/* Daily Schedule */}
          <div className="mt-8">
            <div className="mb-4 flex items-center gap-2 text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
              <CalendarClock className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
              <span>每日广播节目单</span>
            </div>
            <div className="divide-y divide-black/10 border-t border-black/10 dark:divide-white/10 dark:border-white/10">
              {station.schedule.map((slot, idx) => (
                <div key={idx} className="flex items-center justify-between py-3.5 text-sm">
                  <div className="min-w-0 pr-4">
                    <div className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      {slot.title}
                    </div>
                    <div className="mt-0.5 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                      主持 · {slot.host}
                    </div>
                  </div>
                  <div className="font-mono-tuner shrink-0 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                    {slot.time}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </aside>
    </div>
  );
}
