import { memo, useEffect, useState } from 'react';
import { Radio } from 'lucide-react';
import { resolveStationArtworkUrl } from '../data/stationArtwork.ts';
import type { RadioStation } from '../types/radio.ts';

interface StationArtworkProps {
  station: RadioStation;
  className?: string;
  compact?: boolean;
}

const REGION_PALETTE: Record<string, string> = {
  mainland: 'from-[#221A18] via-[#15171C] to-[#0E1014]',
  hongkong: 'from-[#171C28] via-[#13151B] to-[#0D0F13]',
  taiwan: 'from-[#211C16] via-[#15171B] to-[#0E1014]',
  southeast_asia: 'from-[#17211E] via-[#13161B] to-[#0E1014]',
  americas_oceania: 'from-[#161D24] via-[#13161B] to-[#0D0F13]',
  europe_americas: 'from-[#1B1D29] via-[#13161D] to-[#0D0F14]',
  global_net: 'from-[#211821] via-[#14161B] to-[#0D0E12]',
  news: 'from-[#261717] via-[#16181E] to-[#0D0F13]',
  custom: 'from-[#241A21] via-[#15171D] to-[#0D0F14]',
};

export const StationArtwork = memo(function StationArtwork({ station, className = '', compact = false }: StationArtworkProps) {
  const imgPath = resolveStationArtworkUrl(station);
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    setImgFailed(false);
  }, [station.id, imgPath]);

  if (imgPath && !imgFailed) {
    return (
      <div className={`relative overflow-hidden bg-[#14161A] ${className}`}>
        <img
          key={imgPath}
          src={imgPath}
          alt={`${station.name} 城市广播印象`}
          loading="lazy"
          decoding="async"
          referrerPolicy="no-referrer"
          onError={() => setImgFailed(true)}
          className="h-full w-full object-cover transition-transform duration-500 ease-out group-hover:scale-[1.03]"
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/75 via-black/20 to-transparent"
        />
      </div>
    );
  }

  const bgGradient = REGION_PALETTE[station.region] || REGION_PALETTE.mainland;

  return (
    <div
      className={`relative flex flex-col justify-between overflow-hidden bg-gradient-to-br ${bgGradient} ${compact ? 'p-2' : 'p-4'} ${className}`}
    >
      {/* Concentric SVG radio wave rings */}
      <svg
        aria-hidden="true"
        viewBox="0 0 160 120"
        className="pointer-events-none absolute -right-6 -bottom-6 h-32 w-40 opacity-20"
        fill="none"
      >
        <circle cx="110" cy="80" r="24" stroke="#F5F2EB" strokeWidth="1" />
        <circle cx="110" cy="80" r="44" stroke="#F5F2EB" strokeWidth="1" strokeDasharray="3 4" />
        <circle cx="110" cy="80" r="64" stroke="#E13B2B" strokeWidth="1" />
      </svg>

      {compact ? (
        <div className="relative z-10 flex h-full w-full items-center justify-center">
          <Radio className="h-4 w-4 text-[#F5F2EB]/80" aria-hidden="true" />
        </div>
      ) : (
        <>
          <div className="relative z-10 flex items-center justify-between text-[11px] text-[#9CA3AF]">
            <span className="font-mono-tuner tracking-tight text-[#F5F2EB]/90">
              {station.frequency}
            </span>
            <span>{station.city}</span>
          </div>
          <div className="relative z-10 mt-auto">
            <p className="font-serif-editorial line-clamp-1 text-base font-semibold text-[#F5F2EB]">
              {station.name.split('·')[0].trim()}
            </p>
            <p className="mt-0.5 text-xs text-[#9CA3AF]">{station.genreLabel}</p>
          </div>
        </>
      )}
    </div>
  );
});
