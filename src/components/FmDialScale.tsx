import { memo, useMemo } from 'react';
import type { RadioStation } from '../types/radio.ts';

interface FmDialScaleProps {
  stations: RadioStation[];
  activeStation: RadioStation | null;
  onSelectStation: (station: RadioStation) => void;
}

const MIN_FREQ = 87.5;
const MAX_FREQ = 108.0;

export const FmDialScale = memo(function FmDialScale({ stations, activeStation, onSelectStation }: FmDialScaleProps) {
  const activeFreq = activeStation
    ? Math.min(MAX_FREQ, Math.max(MIN_FREQ, activeStation.frequencyNum))
    : 97.4;

  const activePercent = ((activeFreq - MIN_FREQ) / (MAX_FREQ - MIN_FREQ)) * 100;

  const plottedStations = useMemo(() => {
    const bucketCounts = new Map<number, number>();
    return stations.map((station) => {
      const clamped = Math.min(MAX_FREQ, Math.max(MIN_FREQ, station.frequencyNum));
      const leftPct = ((clamped - MIN_FREQ) / (MAX_FREQ - MIN_FREQ)) * 100;
      const bucket = Math.round(clamped * 2); // 0.5 MHz buckets for subtle vertical stagger
      const slot = bucketCounts.get(bucket) ?? 0;
      bucketCounts.set(bucket, slot + 1);
      const offsetPx = slot % 3 === 0 ? 0 : slot % 3 === 1 ? -4 : 4;
      return { station, leftPct, offsetPx };
    });
  }, [stations]);

  const handleDialChange = (val: number) => {
    if (stations.length === 0) return;
    let nearest = stations[0];
    let minDiff = Math.abs(stations[0].frequencyNum - val);
    for (const s of stations) {
      const diff = Math.abs(s.frequencyNum - val);
      if (diff < minDiff) {
        minDiff = diff;
        nearest = s;
      }
    }
    if (nearest.id !== activeStation?.id) {
      onSelectStation(nearest);
    }
  };

  const ticks = [88, 90, 92, 94, 96, 98, 100, 102, 104, 106, 108];

  return (
    <div className="border-t border-black/[0.08] pt-3.5 dark:border-white/10 md:pt-5">
      <div className="mb-2 flex items-center justify-between text-xs text-[#5A606D] dark:text-[#9CA3AF]">
        <span>
          模拟调频波段
          <span className="font-mono-tuner ml-1.5 text-[11px] opacity-80">
            · {stations.length} 台
          </span>
        </span>
        <span className="font-mono-tuner font-medium text-[#18191C] dark:text-[#F5F2EB]">
          {activeFreq.toFixed(1)} MHz
        </span>
      </div>

      <div className="ios-glass-inset relative select-none overflow-hidden rounded-2xl px-3 py-2.5 md:py-3">
        {/* Tick marks */}
        <div className="font-mono-tuner relative mb-2 flex justify-between text-[9px] text-[#5A606D] dark:text-[#9CA3AF] sm:text-[10px]">
          {ticks.map((t) => (
            <div key={t} className="flex flex-col items-center gap-1">
              <span>{t}</span>
              <span className="h-2 w-px bg-black/15 dark:bg-white/15" />
            </div>
          ))}
        </div>

        {/* Station markers on dial (all stations, staggered cleanly when frequencies cluster) */}
        <div className="relative h-6 w-full">
          <div className="absolute inset-x-0 top-1/2 h-px -translate-y-1/2 bg-black/15 dark:bg-white/15" />
          {plottedStations.map(({ station: s, leftPct, offsetPx }) => {
            const isCurrent = s.id === activeStation?.id;
            return (
              <button
                key={s.id}
                type="button"
                onClick={() => onSelectStation(s)}
                title={`${s.frequency} · ${s.name}`}
                aria-label={`调谐至 ${s.frequency} ${s.name}`}
                style={{
                  left: `${leftPct}%`,
                  marginTop: isCurrent ? '0px' : `${offsetPx}px`,
                }}
                className={`absolute top-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full transition-transform duration-150 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] ${
                  isCurrent
                    ? 'z-20 h-3 w-3 bg-[#E13B2B] ring-2 ring-white dark:ring-[#F5F2EB]'
                    : 'z-10 h-1.5 w-1.5 bg-black/30 hover:scale-150 hover:bg-[#18191C] dark:bg-white/40 dark:hover:bg-[#F5F2EB]'
                }`}
              />
            );
          })}

          {/* Vertical Red Tuning Needle */}
          <div
            aria-hidden="true"
            style={{ left: `${activePercent}%` }}
            className="pointer-events-none absolute -top-3 -bottom-1 z-30 w-0.5 -translate-x-1/2 bg-[#E13B2B] shadow-[0_0_8px_rgba(225,59,43,0.65)] transition-all duration-200"
          />
        </div>

        <input
          type="range"
          min={MIN_FREQ}
          max={MAX_FREQ}
          step={0.1}
          value={activeFreq}
          onChange={(e) => handleDialChange(parseFloat(e.target.value))}
          aria-label="拖动调节 FM 调频波段"
          className="studio-slider mt-1 w-full opacity-80"
        />
      </div>
    </div>
  );
});
