import type { PlaybackStatus } from '../types/radio.ts';

interface SpectrumVisualizerProps {
  status: PlaybackStatus;
  bars?: number;
}

const BAR_HEIGHTS = [0.35, 0.72, 0.52, 0.9, 0.64, 0.42, 0.84, 0.58, 0.76, 0.48, 0.68, 0.38];

export function SpectrumVisualizer({ status, bars = 12 }: SpectrumVisualizerProps) {
  const isPlaying = status === 'playing';
  const isConnecting = status === 'connecting';

  return (
    <div
      className="flex h-6 items-end gap-1"
      aria-label={isPlaying ? '音频播放频谱' : '频谱待机'}
    >
      {Array.from({ length: bars }).map((_, idx) => {
        const baseScale = BAR_HEIGHTS[idx % BAR_HEIGHTS.length];
        return (
          <span
            key={idx}
            style={{
              transform: isPlaying
                ? `scaleY(${baseScale})`
                : isConnecting
                  ? 'scaleY(0.3)'
                  : 'scaleY(0.18)',
              animation: isPlaying
                ? `spectrumPulse ${0.7 + (idx % 4) * 0.18}s ease-in-out ${(idx % 5) * 0.12}s infinite alternate`
                : undefined,
            }}
            className={`h-full w-1 origin-bottom rounded-full transition-transform duration-300 ${
              isPlaying
                ? idx % 3 === 0
                  ? 'bg-[#E13B2B]'
                  : 'bg-[#18191C]/80 dark:bg-[#F5F2EB]/85'
                : isConnecting
                  ? 'bg-[#D97706]/80 dark:bg-[#D97706]/70'
                  : 'bg-black/15 dark:bg-white/20'
            }`}
          />
        );
      })}
      <style>{`
        @keyframes spectrumPulse {
          0% { transform: scaleY(0.24); }
          100% { transform: scaleY(0.95); }
        }
      `}</style>
    </div>
  );
}
