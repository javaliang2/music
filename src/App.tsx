import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  CalendarClock,
  HardDrive,
  Heart,
  Loader2,
  Pause,
  Play,
  Radio,
  RotateCcw,
  Search,
  Shuffle,
  X,
} from 'lucide-react';
import { CURATED_STATIONS } from './data/stationSeeds.ts';
import { HERO_STUDIO_IMAGE, STATION_ARTWORK_MAP } from './data/stationArtwork.ts';
import { FmDialScale } from './components/FmDialScale.tsx';
import { OfflineIndicator } from './components/OfflineIndicator.tsx';
import { PersonalLibrarySection } from './components/PersonalLibrarySection.tsx';
import { PlayerBar } from './components/PlayerBar.tsx';
import { PWAInstallButton } from './components/PWAInstallButton.tsx';
import { SpectrumVisualizer } from './components/SpectrumVisualizer.tsx';
import { StationArtwork } from './components/StationArtwork.tsx';
import { StationDetailDrawer } from './components/StationDetailDrawer.tsx';
import { type NavSection, TopBar } from './components/TopBar.tsx';
import { useRadioPlayer } from './hooks/useRadioPlayer.ts';
import type { GenreCategory, RadioStation, RegionCode } from './types/radio.ts';
import type { WebDavConnectionInfo, WebDavEntry, WebDavTrack } from './types/webdav.ts';

const REGION_FILTERS: { id: RegionCode; label: string }[] = [
  { id: 'all', label: '全部地区' },
  { id: 'mainland', label: '中国大陆' },
  { id: 'hongkong', label: '香港' },
  { id: 'taiwan', label: '台湾' },
  { id: 'macau', label: '澳门' },
  { id: 'southeast_asia', label: '新马华语' },
  { id: 'americas_oceania', label: '北美澳新' },
  { id: 'global_net', label: '全球网络' },
];

const GENRE_FILTERS: { id: GenreCategory; label: string }[] = [
  { id: 'all', label: '全部曲风' },
  { id: 'pop', label: '华语流行' },
  { id: 'cantopop', label: '粤语金曲' },
  { id: 'classic', label: '怀旧金曲' },
  { id: 'indie', label: '民谣独立' },
  { id: 'jazz', label: '都市爵士' },
  { id: 'guofeng', label: '国风民乐' },
];

export default function App() {
  const [stations, setStations] = useState<RadioStation[]>(CURATED_STATIONS);
  const [isLoadingStations, setIsLoadingStations] = useState(true);
  const [activeNav, setActiveNav] = useState<NavSection>('discover');
  const [regionFilter, setRegionFilter] = useState<RegionCode>('all');
  const [genreFilter, setGenreFilter] = useState<GenreCategory>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [detailStation, setDetailStation] = useState<RadioStation | null>(null);
  const [heroImgFailed, setHeroImgFailed] = useState(false);

  // WebDAV in-memory session state (never stored in localStorage)
  const [webdavSession, setWebdavSession] = useState<WebDavConnectionInfo | null>(null);
  const [webdavPath, setWebdavPath] = useState('/');
  const [webdavEntries, setWebdavEntries] = useState<WebDavEntry[]>([]);
  const [webdavLoading, setWebdavLoading] = useState(false);
  const [webdavError, setWebdavError] = useState<string | null>(null);

  const directoryRef = useRef<HTMLElement | null>(null);
  const regionSectionRef = useRef<HTMLDivElement | null>(null);
  const genreSectionRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    let cancelled = false;
    fetch('/api/stations')
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (!cancelled && data && Array.isArray(data.stations) && data.stations.length > 0) {
          setStations(data.stations);
        }
      })
      .catch(() => {
        // Keep curated fallback stations silently
      })
      .finally(() => {
        if (!cancelled) setIsLoadingStations(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const player = useRadioPlayer(stations);

  const handleConnectWebDav = useCallback(
    async (payload: {
      serverUrl: string;
      basePath: string;
      username: string;
      password: string;
    }) => {
      setWebdavLoading(true);
      setWebdavError(null);
      try {
        const res = await fetch('/api/webdav/connect', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload),
        });
        const data = await res.json();
        if (!res.ok) {
          throw new Error(data.error || 'WebDAV 连接失败');
        }
        setWebdavSession(data.session);
        setWebdavPath('/');
        setWebdavEntries(Array.isArray(data.entries) ? data.entries : []);
      } catch (err) {
        setWebdavError(err instanceof Error ? err.message : '无法连接到 WebDAV 服务器');
      } finally {
        setWebdavLoading(false);
      }
    },
    []
  );

  const handleNavigateWebDav = useCallback(
    async (targetPath: string) => {
      if (!webdavSession) return;
      setWebdavLoading(true);
      setWebdavError(null);
      try {
        const res = await fetch('/api/webdav/list', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${webdavSession.sessionId}`,
          },
          body: JSON.stringify({ path: targetPath }),
        });
        const data = await res.json();
        if (!res.ok) {
          if (res.status === 401) {
            setWebdavSession(null);
            setWebdavEntries([]);
          }
          throw new Error(data.error || '读取目录失败');
        }
        setWebdavPath(data.path || targetPath);
        setWebdavEntries(Array.isArray(data.entries) ? data.entries : []);
      } catch (err) {
        setWebdavError(err instanceof Error ? err.message : '目录加载失败');
      } finally {
        setWebdavLoading(false);
      }
    },
    [webdavSession]
  );

  const handleRefreshWebDav = useCallback(async () => {
    await handleNavigateWebDav(webdavPath);
  }, [handleNavigateWebDav, webdavPath]);

  const handleDisconnectWebDav = useCallback(async () => {
    if (webdavSession) {
      fetch('/api/webdav/disconnect', {
        method: 'POST',
        headers: { Authorization: `Bearer ${webdavSession.sessionId}` },
      }).catch(() => {});
    }
    player.clearWebDavPlayback();
    setWebdavSession(null);
    setWebdavPath('/');
    setWebdavEntries([]);
    setWebdavError(null);
  }, [player, webdavSession]);

  const handlePlayWebDavTrack = useCallback(
    (track: WebDavTrack, queue: WebDavTrack[]) => {
      if (!webdavSession) return;
      player.playWebDavTrack(track, queue, webdavSession.sessionId);
    },
    [player, webdavSession]
  );

  const handleSelectNav = (section: NavSection) => {
    setActiveNav(section);
    if (section === 'library') {
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    if (section === 'discover') {
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    if (section === 'regions') {
      setTimeout(() => {
        regionSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }, 40);
      return;
    }
    if (section === 'genres') {
      setTimeout(() => {
        genreSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }, 40);
      return;
    }
    if (section === 'favorites') {
      setTimeout(() => {
        directoryRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }, 40);
    }
  };

  const filteredStations = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return stations.filter((station) => {
      if (activeNav === 'favorites' && !player.favorites.includes(station.id)) {
        return false;
      }
      if (regionFilter !== 'all' && station.region !== regionFilter) {
        return false;
      }
      if (genreFilter !== 'all' && station.genre !== genreFilter) {
        return false;
      }
      if (q) {
        const haystack =
          `${station.name} ${station.city} ${station.regionLabel} ${station.genreLabel} ${station.frequency} ${station.currentProgram}`.toLowerCase();
        if (!haystack.includes(q)) return false;
      }
      return true;
    });
  }, [stations, activeNav, player.favorites, regionFilter, genreFilter, searchQuery]);

  const featuredStations = useMemo(
    () => stations.filter((s) => s.featured && s.artworkKey).slice(0, 5),
    [stations]
  );

  const recentStations = useMemo(
    () =>
      player.recentIds
        .map((id) => stations.find((s) => s.id === id))
        .filter((s): s is RadioStation => Boolean(s))
        .slice(0, 4),
    [player.recentIds, stations]
  );

  const activeStation = player.currentStation || stations[0] || null;
  const heroImageUrl =
    activeStation?.artworkKey && STATION_ARTWORK_MAP[activeStation.artworkKey]
      ? STATION_ARTWORK_MAP[activeStation.artworkKey]
      : HERO_STUDIO_IMAGE;

  const isHeroPlaying = player.sourceMode === 'radio' && player.status === 'playing';
  const isHeroConnecting = player.sourceMode === 'radio' && player.status === 'connecting';

  const regionCounts = useMemo(() => {
    const map: Record<string, number> = {
      all: stations.length,
      mainland: 0,
      hongkong: 0,
      taiwan: 0,
      macau: 0,
      southeast_asia: 0,
      americas_oceania: 0,
      global_net: 0,
    };
    for (const s of stations) {
      map[s.region] = (map[s.region] || 0) + 1;
    }
    return map;
  }, [stations]);

  const resetFilters = () => {
    setActiveNav('discover');
    setRegionFilter('all');
    setGenreFilter('all');
    setSearchQuery('');
  };

  return (
    <div className="min-h-screen bg-[#0B0C0E] pb-28 text-[#F5F2EB]">
      <TopBar
        activeNav={activeNav}
        onSelectNav={handleSelectNav}
        onRandomTune={() => {
          if (activeNav === 'library') setActiveNav('discover');
          player.playRandom();
        }}
      />
      <OfflineIndicator />

      <main className="mx-auto max-w-[1280px] px-4 sm:px-6">
        {/* In-flow Mobile Navigation Switcher (does not count toward fixed sticky height) */}
        <nav
          aria-label="移动端频道切换"
          className="flex md:hidden items-center gap-1.5 overflow-x-auto border-b border-white/10 py-2.5 text-xs font-medium"
        >
          {(
            [
              { id: 'discover', label: '发现电台' },
              { id: 'regions', label: '地区频段' },
              { id: 'genres', label: '音乐流派' },
              { id: 'favorites', label: '我的收藏' },
              { id: 'library', label: '个人曲库' },
            ] as const
          ).map((item) => {
            const active = activeNav === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => handleSelectNav(item.id)}
                className={`min-h-11 rounded-lg px-3.5 py-2 whitespace-nowrap shrink-0 transition-colors ${
                  active
                    ? 'bg-[#E13B2B] text-[#F5F2EB]'
                    : 'bg-[#14161A] text-[#9CA3AF] hover:text-[#F5F2EB]'
                }`}
              >
                {item.label}
              </button>
            );
          })}
        </nav>
        {activeNav === 'library' ? (
          <PersonalLibrarySection
            session={webdavSession}
            currentPath={webdavPath}
            entries={webdavEntries}
            isLoading={webdavLoading}
            error={webdavError}
            activeTrack={player.currentTrack}
            playbackStatus={player.status}
            isWebDavPlaying={player.sourceMode === 'webdav'}
            onConnect={handleConnectWebDav}
            onNavigateFolder={handleNavigateWebDav}
            onRefresh={handleRefreshWebDav}
            onDisconnect={handleDisconnectWebDav}
            onPlayTrack={handlePlayWebDavTrack}
          />
        ) : (
          <>
            {/* Hero Split Broadcast Stage */}
            <section className="pt-8 pb-10 md:pt-12 md:pb-12">
              <div className="grid grid-cols-1 items-stretch gap-8 lg:grid-cols-12">
                {/* Left Column: Current Tuned Station & Analog FM Dial */}
                <div className="flex flex-col justify-between lg:col-span-6">
                  <div>
                    <div className="flex flex-wrap items-center gap-2 text-xs text-[#9CA3AF]">
                      <span className="font-mono-tuner text-[#E13B2B]">
                        {activeStation?.frequency || 'FM 97.4'}
                      </span>
                      <span aria-hidden="true">·</span>
                      <span>{activeStation?.regionLabel || '中国大陆'}</span>
                      <span aria-hidden="true">·</span>
                      <span>{activeStation?.city || '北京'}</span>
                      <span aria-hidden="true">·</span>
                      <span>{activeStation?.genreLabel || '华语流行'}</span>
                    </div>

                    <h1 className="font-serif-editorial mt-3 max-w-2xl text-3xl font-bold tracking-tight text-[#F5F2EB] text-balance sm:text-4xl lg:text-[42px] lg:leading-[1.18]">
                      {activeStation?.name || '声屿调频 · 华语音乐电台'}
                    </h1>

                    <p className="mt-4 max-w-xl text-[15px] leading-relaxed text-[#9CA3AF]">
                      {activeStation?.description ||
                        '汇集中国大陆、港澳台、新马、北美、澳新及全球高清华语音乐广播频率，随手调谐跨时区的城市夜间声景与经典华语现场。'}
                    </p>

                    {/* Primary & Secondary Actions */}
                    <div className="mt-6 flex flex-wrap items-center gap-3">
                      <button
                        type="button"
                        onClick={() => activeStation && player.playStation(activeStation)}
                        className="flex h-11 items-center gap-2.5 rounded-lg bg-[#E13B2B] px-6 text-sm font-semibold text-[#F5F2EB] whitespace-nowrap shrink-0 transition-colors duration-150 hover:bg-[#C93122] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#F5F2EB]"
                      >
                        {isHeroConnecting ? (
                          <>
                            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                            <span>正在连接…</span>
                          </>
                        ) : isHeroPlaying ? (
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

                      {activeStation && (
                        <>
                          <button
                            type="button"
                            onClick={() => player.toggleFavorite(activeStation.id)}
                            className="flex h-11 items-center gap-2 rounded-lg border border-white/15 bg-[#14161A] px-4 text-sm font-medium text-[#F5F2EB] whitespace-nowrap shrink-0 transition-colors hover:bg-[#1C1F24] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                          >
                            <Heart
                              className={`h-4 w-4 ${
                                player.favorites.includes(activeStation.id)
                                  ? 'fill-[#E13B2B] text-[#E13B2B]'
                                  : 'text-[#9CA3AF]'
                              }`}
                              aria-hidden="true"
                            />
                            <span>
                              {player.favorites.includes(activeStation.id) ? '已收藏' : '收藏电台'}
                            </span>
                          </button>

                          <button
                            type="button"
                            onClick={() => setDetailStation(activeStation)}
                            className="flex h-11 items-center gap-2 rounded-lg border border-white/10 px-4 text-sm font-medium text-[#D1D5DB] whitespace-nowrap shrink-0 transition-colors hover:border-white/20 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                          >
                            <CalendarClock className="h-4 w-4 text-[#9CA3AF]" aria-hidden="true" />
                            <span>节目单</span>
                          </button>
                        </>
                      )}

                      <div className="hidden md:block">
                        <PWAInstallButton />
                      </div>
                    </div>

                    {/* Real Error Feedback Banner */}
                    {player.sourceMode === 'radio' &&
                      player.status === 'error' &&
                      player.errorMessage && (
                        <div
                          role="status"
                          className="mt-4 flex items-center justify-between gap-3 rounded-lg border border-[#DC2626]/40 bg-[#DC2626]/10 px-3.5 py-2.5 text-xs text-[#FCA5A5]"
                        >
                          <div className="flex items-center gap-2">
                            <AlertCircle className="h-4 w-4 shrink-0 text-[#F87171]" aria-hidden="true" />
                            <span>{player.errorMessage}</span>
                          </div>
                          <button
                            type="button"
                            onClick={player.playNext}
                            className="shrink-0 font-medium text-[#F5F2EB] underline underline-offset-2 hover:text-white"
                          >
                            切换下一台
                          </button>
                        </div>
                      )}
                  </div>

                  {/* Spectrum + Interactive FM Tuner Dial */}
                  <div className="mt-8 space-y-5">
                    <div className="flex items-center justify-between">
                      <div className="text-xs text-[#9CA3AF]">
                        当前栏目 ·{' '}
                        <span className="text-[#F5F2EB]">
                          {activeStation?.currentProgram || '全天候华语音乐精选'}
                        </span>
                      </div>
                      <SpectrumVisualizer
                        status={player.sourceMode === 'radio' ? player.status : 'idle'}
                        bars={14}
                      />
                    </div>

                    <FmDialScale
                      stations={stations}
                      activeStation={activeStation}
                      onSelectStation={player.playStation}
                    />
                  </div>
                </div>

                {/* Right Column: Editorial Photography Frame */}
                <div className="lg:col-span-6">
                  <div className="relative h-72 overflow-hidden rounded-2xl border border-white/10 bg-[#14161A] sm:h-96 lg:h-full lg:min-h-[430px]">
                    {!heroImgFailed ? (
                      <img
                        src={heroImageUrl}
                        alt={
                          activeStation
                            ? `${activeStation.city}广播印象 — ${activeStation.name}`
                            : '中华区深夜音乐广播演播室'
                        }
                        referrerPolicy="no-referrer"
                        onError={() => setHeroImgFailed(true)}
                        className="h-full w-full object-cover"
                      />
                    ) : (
                      <div className="flex h-full w-full items-center justify-center bg-gradient-to-br from-[#1B1D23] to-[#0D0F12]">
                        <Radio className="h-12 w-12 text-[#E13B2B]/70" aria-hidden="true" />
                      </div>
                    )}

                    <div
                      aria-hidden="true"
                      className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/85 via-black/30 to-transparent"
                    />

                    <div className="absolute inset-x-0 bottom-0 flex items-end justify-between gap-4 p-6">
                      <div>
                        <div className="flex items-center gap-2 text-xs text-[#D1D5DB]">
                          <span className="font-mono-tuner">{activeStation?.frequency}</span>
                          <span aria-hidden="true">·</span>
                          <span>{activeStation?.language}</span>
                          <span aria-hidden="true">·</span>
                          <span className="font-mono-tuner">
                            {activeStation?.codec} {activeStation?.bitrate} kbps
                          </span>
                        </div>
                        <p className="font-serif-editorial mt-1.5 text-lg font-semibold text-[#F5F2EB]">
                          {activeStation?.subtitle}
                        </p>
                      </div>

                      <button
                        type="button"
                        onClick={player.playRandom}
                        aria-label="随机切换中华区电台"
                        className="flex h-10 items-center gap-1.5 rounded-lg border border-white/20 bg-black/55 px-3.5 text-xs font-medium text-[#F5F2EB] whitespace-nowrap shrink-0 backdrop-blur-sm transition-colors hover:bg-black/80 focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                      >
                        <Shuffle className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>换个城市听</span>
                      </button>
                    </div>
                  </div>
                </div>
              </div>

              {/* Full-width 4-Column Broadcast Index Strip */}
              <div className="mt-10 grid grid-cols-2 border-y border-white/10 divide-y divide-white/10 sm:grid-cols-4 sm:divide-x sm:divide-y-0">
                <div className="py-4 pr-4">
                  <div className="text-xs text-[#9CA3AF]">收录可用频段</div>
                  <div className="font-mono-tuner mt-1 text-xl font-semibold text-[#F5F2EB]">
                    {stations.length}{' '}
                    <span className="text-xs font-normal text-[#9CA3AF]">套频率</span>
                  </div>
                </div>
                <div className="py-4 sm:px-5">
                  <div className="text-xs text-[#9CA3AF]">覆盖全球华语</div>
                  <div className="mt-1 text-sm font-medium text-[#F5F2EB]">
                    中港澳台 · 新马 · 北美 · 澳新
                  </div>
                </div>
                <div className="py-4 sm:px-5">
                  <div className="text-xs text-[#9CA3AF]">主推音乐流派</div>
                  <div className="mt-1 text-sm font-medium text-[#F5F2EB]">
                    华语流行 · 粤语 · 民谣 · 国风
                  </div>
                </div>
                <div className="py-4 sm:pl-5">
                  <div className="text-xs text-[#9CA3AF]">私人云端曲库</div>
                  <button
                    type="button"
                    onClick={() => handleSelectNav('library')}
                    className="mt-1 inline-flex items-center gap-1.5 text-sm font-medium text-[#F5F2EB] underline decoration-[#E13B2B] underline-offset-4 hover:text-white"
                  >
                    <HardDrive className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>
                      {webdavSession ? '已连 WebDAV 曲库' : '连接 WebDAV 音乐库'}
                    </span>
                  </button>
                </div>
              </div>
            </section>

            {/* Recent Listening Row */}
            {recentStations.length > 0 && activeNav !== 'favorites' && (
              <section className="pb-10" aria-label="最近收听">
                <div className="mb-3 flex items-center justify-between">
                  <h2 className="text-sm font-semibold text-[#D1D5DB]">最近收听电台</h2>
                </div>
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
                  {recentStations.map((s) => {
                    const isCurrent =
                      player.sourceMode === 'radio' && activeStation?.id === s.id;
                    const isLive = isCurrent && player.status === 'playing';
                    return (
                      <button
                        key={s.id}
                        type="button"
                        onClick={() => player.playStation(s)}
                        className={`flex items-center justify-between gap-3 rounded-xl border px-4 py-3 text-left transition-colors focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                          isCurrent
                            ? 'border-[#E13B2B]/60 bg-[#181B21]'
                            : 'border-white/10 bg-[#13151A] hover:border-white/20 hover:bg-[#171A20]'
                        }`}
                      >
                        <div className="min-w-0">
                          <div className="flex items-center gap-1.5 text-[11px] text-[#9CA3AF]">
                            <span className="font-mono-tuner text-[#E13B2B]">{s.frequency}</span>
                            <span aria-hidden="true">·</span>
                            <span className="truncate">{s.city}</span>
                          </div>
                          <div className="mt-0.5 truncate text-sm font-medium text-[#F5F2EB]">
                            {s.name}
                          </div>
                        </div>
                        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-white/10 text-[#F5F2EB]">
                          {isLive ? (
                            <Pause className="h-3.5 w-3.5" />
                          ) : (
                            <Play className="h-3.5 w-3.5 translate-x-0.5" />
                          )}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </section>
            )}

            {/* Featured Regional Showcase Cards */}
            {activeNav !== 'favorites' &&
              regionFilter === 'all' &&
              genreFilter === 'all' &&
              !searchQuery && (
                <section className="pb-12" aria-label="中华城市音乐台精选">
                  <div className="mb-5 flex items-baseline justify-between">
                    <div>
                      <h2 className="font-serif-editorial text-2xl font-bold text-[#F5F2EB]">
                        城市频率精选
                      </h2>
                      <p className="mt-1 text-sm text-[#9CA3AF]">
                        跨越京沪穗港台的标志性音乐广播电台
                      </p>
                    </div>
                  </div>

                  <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-5">
                    {featuredStations.map((station) => {
                      const isCurrent =
                        player.sourceMode === 'radio' && activeStation?.id === station.id;
                      const isLive = isCurrent && player.status === 'playing';
                      return (
                        <article
                          key={station.id}
                          className={`group flex flex-col overflow-hidden rounded-xl border transition-colors ${
                            isCurrent
                              ? 'border-[#E13B2B]/70 bg-[#17191E]'
                              : 'border-white/10 bg-[#131519] hover:border-white/20'
                          }`}
                        >
                          <button
                            type="button"
                            onClick={() => player.playStation(station)}
                            aria-label={`收听 ${station.name}`}
                            className="relative aspect-[4/3] w-full overflow-hidden text-left focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                          >
                            <StationArtwork station={station} className="h-full w-full" />
                            <div className="absolute right-3 bottom-3 flex h-9 w-9 items-center justify-center rounded-full bg-black/70 text-[#F5F2EB] backdrop-blur-sm transition-transform duration-150 group-hover:scale-105 group-hover:bg-[#E13B2B]">
                              {isLive ? (
                                <Pause className="h-4 w-4" aria-hidden="true" />
                              ) : (
                                <Play className="h-4 w-4 translate-x-0.5" aria-hidden="true" />
                              )}
                            </div>
                          </button>

                          <div className="flex flex-1 flex-col justify-between p-4">
                            <div>
                              <div className="flex items-center gap-1.5 text-xs text-[#9CA3AF]">
                                <span className="font-mono-tuner text-[#F5F2EB]">
                                  {station.frequency}
                                </span>
                                <span aria-hidden="true">·</span>
                                <span>{station.city}</span>
                                <span aria-hidden="true">·</span>
                                <span>{station.genreLabel}</span>
                              </div>
                              <h3 className="font-serif-editorial mt-1.5 line-clamp-1 text-base font-semibold text-[#F5F2EB]">
                                {station.name.split('·')[0].trim()}
                              </h3>
                              <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-[#9CA3AF]">
                                {station.currentProgram}
                              </p>
                            </div>

                            <div className="mt-3 flex items-center justify-between border-t border-white/8 pt-2.5 text-xs">
                              <button
                                type="button"
                                onClick={() => setDetailStation(station)}
                                className="text-[#9CA3AF] hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                              >
                                查看节目单
                              </button>
                              <button
                                type="button"
                                onClick={() => player.toggleFavorite(station.id)}
                                aria-label={
                                  player.favorites.includes(station.id) ? '取消收藏' : '收藏'
                                }
                                className="text-[#9CA3AF] hover:text-[#F5F2EB]"
                              >
                                <Heart
                                  className={`h-3.5 w-3.5 ${
                                    player.favorites.includes(station.id)
                                      ? 'fill-[#E13B2B] text-[#E13B2B]'
                                      : ''
                                  }`}
                                />
                              </button>
                            </div>
                          </div>
                        </article>
                      );
                    })}
                  </div>
                </section>
              )}

            {/* Filter Toolbar & Full Station Directory */}
            <section ref={directoryRef} className="pt-2 pb-14" aria-label="中华区音乐广播目录">
              <div className="flex flex-col gap-5 border-t border-white/10 pt-8">
                <div className="flex flex-col justify-between gap-4 md:flex-row md:items-end">
                  <div>
                    <h2 className="font-serif-editorial text-2xl font-bold text-[#F5F2EB]">
                      {activeNav === 'favorites' ? '我的收藏电台' : '全球华语音乐广播目录'}
                    </h2>
                    <p className="mt-1 text-sm text-[#9CA3AF]">
                      {activeNav === 'favorites'
                        ? '已收藏的电台保存在本地浏览器，随时一键直达收听'
                        : '按地区频段或音乐流派筛选实时在线全球华语广播电台'}
                    </p>
                  </div>

                  {/* Search Input */}
                  <div className="relative w-full md:w-80">
                    <Search
                      className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#9CA3AF]"
                      aria-hidden="true"
                    />
                    <input
                      type="search"
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      placeholder="搜索电台名称、城市或 FM 频率…"
                      aria-label="搜索电台名称、城市或频率"
                      className="h-10 w-full rounded-lg border border-white/15 bg-[#14161A] pr-9 pl-10 text-sm text-[#F5F2EB] placeholder-[#6B7280] focus:border-[#E13B2B] focus:outline-none"
                    />
                    {searchQuery && (
                      <button
                        type="button"
                        onClick={() => setSearchQuery('')}
                        aria-label="清空搜索"
                        className="absolute top-1/2 right-2.5 -translate-y-1/2 rounded p-1 text-[#9CA3AF] hover:text-[#F5F2EB]"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                </div>

                {/* Region Filter Tabs */}
                <div ref={regionSectionRef} className="flex flex-wrap items-center gap-2">
                  <span className="mr-1 text-xs text-[#9CA3AF]">地区频段</span>
                  <div className="flex flex-wrap items-center gap-1 rounded-lg bg-[#14161A] p-1">
                    {REGION_FILTERS.map((region) => {
                      const active = regionFilter === region.id;
                      return (
                        <button
                          key={region.id}
                          type="button"
                          onClick={() => {
                            setRegionFilter(region.id);
                            if (activeNav === 'favorites' && region.id !== 'all') {
                              setActiveNav('regions');
                            }
                          }}
                          className={`rounded-md px-3 py-1.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                            active
                              ? 'bg-[#E13B2B] text-[#F5F2EB]'
                              : 'text-[#9CA3AF] hover:text-[#F5F2EB]'
                          }`}
                        >
                          {region.label}
                          <span className="font-mono-tuner ml-1.5 opacity-75">
                            {regionCounts[region.id] ?? 0}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                {/* Genre Filter Tabs */}
                <div ref={genreSectionRef} className="flex flex-wrap items-center gap-2">
                  <span className="mr-1 text-xs text-[#9CA3AF]">音乐流派</span>
                  <div className="flex flex-wrap items-center gap-1 rounded-lg bg-[#14161A] p-1">
                    {GENRE_FILTERS.map((genre) => {
                      const active = genreFilter === genre.id;
                      return (
                        <button
                          key={genre.id}
                          type="button"
                          onClick={() => setGenreFilter(genre.id)}
                          className={`rounded-md px-3 py-1.5 text-xs font-medium whitespace-nowrap shrink-0 transition-colors focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                            active
                              ? 'bg-[#F5F2EB] text-[#0B0C0E]'
                              : 'text-[#9CA3AF] hover:text-[#F5F2EB]'
                          }`}
                        >
                          {genre.label}
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>

              {/* Station Directory List */}
              <div className="mt-6 rounded-xl border border-white/10 bg-[#111317]">
                {isLoadingStations && stations.length <= CURATED_STATIONS.length ? (
                  <div className="divide-y divide-white/8">
                    {Array.from({ length: 6 }).map((_, idx) => (
                      <div key={idx} className="flex items-center justify-between px-5 py-4">
                        <div className="flex items-center gap-4">
                          <div className="h-10 w-10 animate-pulse rounded-lg bg-white/10" />
                          <div className="space-y-2">
                            <div className="h-4 w-48 animate-pulse rounded bg-white/10" />
                            <div className="h-3 w-32 animate-pulse rounded bg-white/5" />
                          </div>
                        </div>
                        <div className="h-4 w-20 animate-pulse rounded bg-white/10" />
                      </div>
                    ))}
                  </div>
                ) : filteredStations.length === 0 ? (
                  <div className="flex flex-col items-center justify-center px-6 py-16 text-center">
                    <Radio className="h-8 w-8 text-[#6B7280]" aria-hidden="true" />
                    <h3 className="mt-3 text-base font-semibold text-[#F5F2EB]">
                      {activeNav === 'favorites'
                        ? '尚未收藏任何电台'
                        : '没有找到符合条件的电台'}
                    </h3>
                    <p className="mt-1 max-w-sm text-sm text-[#9CA3AF]">
                      {activeNav === 'favorites'
                        ? '点击任意电台右侧的心形按钮，即可将其收入您的个人收听清单。'
                        : '可以尝试切换地区频段、放宽流派筛选，或清空搜索关键词。'}
                    </p>
                    <button
                      type="button"
                      onClick={resetFilters}
                      className="mt-5 flex h-10 items-center gap-2 rounded-lg border border-white/15 bg-white/5 px-4 text-xs font-medium text-[#F5F2EB] hover:bg-white/10"
                    >
                      <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>浏览全部华语电台</span>
                    </button>
                  </div>
                ) : (
                  <div className="divide-y divide-white/8">
                    {filteredStations.map((station) => {
                      const isCurrent =
                        player.sourceMode === 'radio' && activeStation?.id === station.id;
                      const isLive = isCurrent && player.status === 'playing';
                      const isBuffering = isCurrent && player.status === 'connecting';
                      const isFav = player.favorites.includes(station.id);

                      return (
                        <div
                          key={station.id}
                          className={`flex items-center justify-between gap-4 px-4 py-3.5 transition-colors sm:px-6 ${
                            isCurrent ? 'bg-[#181B22]' : 'hover:bg-white/[0.03]'
                          }`}
                        >
                          <div className="flex min-w-0 flex-1 items-center gap-3.5 sm:gap-5">
                            <button
                              type="button"
                              onClick={() => player.playStation(station)}
                              aria-label={isLive ? `暂停 ${station.name}` : `播放 ${station.name}`}
                              className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full transition-colors focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                                isCurrent
                                  ? 'bg-[#E13B2B] text-[#F5F2EB]'
                                  : 'border border-white/15 bg-[#191C22] text-[#F5F2EB] hover:border-white/30'
                              }`}
                            >
                              {isBuffering ? (
                                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                              ) : isLive ? (
                                <Pause className="h-4 w-4" aria-hidden="true" />
                              ) : (
                                <Play className="h-4 w-4 translate-x-0.5" aria-hidden="true" />
                              )}
                            </button>

                            <div className="hidden w-24 shrink-0 sm:block">
                              <span
                                className={`font-mono-tuner text-xs font-medium ${
                                  isCurrent ? 'text-[#E13B2B]' : 'text-[#D1D5DB]'
                                }`}
                              >
                                {station.frequency}
                              </span>
                            </div>

                            <div className="min-w-0 flex-1">
                              <div className="flex items-center gap-2">
                                <button
                                  type="button"
                                  onClick={() => player.playStation(station)}
                                  className="truncate text-left text-sm font-semibold text-[#F5F2EB] hover:underline focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                                >
                                  {station.name}
                                </button>
                              </div>

                              <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-[#9CA3AF]">
                                <span className="font-mono-tuner sm:hidden text-[#D1D5DB]">
                                  {station.frequency}
                                </span>
                                <span className="sm:hidden" aria-hidden="true">
                                  ·
                                </span>
                                <span>{station.regionLabel}</span>
                                <span aria-hidden="true">·</span>
                                <span>{station.city}</span>
                                <span aria-hidden="true">·</span>
                                <span>{station.genreLabel}</span>
                                <span className="hidden md:inline" aria-hidden="true">
                                  ·
                                </span>
                                <span className="hidden md:inline truncate">
                                  {station.currentProgram}
                                </span>
                              </div>
                            </div>
                          </div>

                          <div className="flex items-center gap-2 sm:gap-4 shrink-0">
                            <span className="font-mono-tuner hidden lg:inline text-xs text-[#6B7280]">
                              {station.codec} · {station.bitrate} kbps
                            </span>

                            <button
                              type="button"
                              onClick={() => setDetailStation(station)}
                              aria-label={`查看 ${station.name} 节目单`}
                              className="flex h-10 items-center gap-1.5 rounded-lg px-2.5 text-xs text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                            >
                              <CalendarClock className="h-4 w-4" aria-hidden="true" />
                              <span className="hidden sm:inline">节目单</span>
                            </button>

                            <button
                              type="button"
                              onClick={() => player.toggleFavorite(station.id)}
                              aria-label={
                                isFav ? `取消收藏 ${station.name}` : `收藏 ${station.name}`
                              }
                              className="flex h-10 w-10 items-center justify-center rounded-lg text-[#9CA3AF] transition-colors hover:bg-white/10 hover:text-[#F5F2EB] focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                            >
                              <Heart
                                className={`h-4 w-4 ${
                                  isFav ? 'fill-[#E13B2B] text-[#E13B2B]' : ''
                                }`}
                              />
                            </button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </section>
          </>
        )}

        {/* Quiet Editorial Footer */}
        <footer className="border-t border-white/10 py-8 text-xs text-[#6B7280]">
          <div className="flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-center">
            <p>声屿调频 · 全球华语音乐广播与个人 WebDAV 曲库收听平台</p>
            <div className="flex flex-wrap items-center gap-5">
              <button
                type="button"
                onClick={() => {
                  setRegionFilter('mainland');
                  handleSelectNav('regions');
                }}
                className="hover:text-[#D1D5DB]"
              >
                中国大陆
              </button>
              <button
                type="button"
                onClick={() => {
                  setRegionFilter('hongkong');
                  handleSelectNav('regions');
                }}
                className="hover:text-[#D1D5DB]"
              >
                香港
              </button>
              <button
                type="button"
                onClick={() => {
                  setRegionFilter('taiwan');
                  handleSelectNav('regions');
                }}
                className="hover:text-[#D1D5DB]"
              >
                台湾
              </button>
              <button
                type="button"
                onClick={() => {
                  setRegionFilter('southeast_asia');
                  handleSelectNav('regions');
                }}
                className="hover:text-[#D1D5DB]"
              >
                新马华语
              </button>
              <button
                type="button"
                onClick={() => {
                  setRegionFilter('americas_oceania');
                  handleSelectNav('regions');
                }}
                className="hover:text-[#D1D5DB]"
              >
                北美澳新
              </button>
              <button
                type="button"
                onClick={() => handleSelectNav('library')}
                className="hover:text-[#D1D5DB]"
              >
                个人 WebDAV 曲库
              </button>
            </div>
          </div>
        </footer>
      </main>

      <PlayerBar
        sourceMode={player.sourceMode}
        station={activeStation}
        track={player.currentTrack}
        trackCurrentTime={player.trackCurrentTime}
        trackDuration={player.trackDuration}
        status={player.status}
        errorMessage={player.errorMessage}
        volume={player.volume}
        isMuted={player.isMuted}
        isFavorite={activeStation ? player.favorites.includes(activeStation.id) : false}
        elapsedSeconds={player.elapsedSeconds}
        sleepSecondsLeft={player.sleepSecondsLeft}
        onTogglePlayPause={player.togglePlayPause}
        onPrev={player.playPrev}
        onNext={player.playNext}
        onSeekTrack={player.seekTrack}
        onVolumeChange={player.setVolume}
        onToggleMute={player.toggleMute}
        onToggleFavorite={player.toggleFavorite}
        onSetSleepTimer={player.setSleepTimer}
        onOpenDetail={() => activeStation && setDetailStation(activeStation)}
        onOpenLibrary={() => handleSelectNav('library')}
      />

      <StationDetailDrawer
        station={detailStation}
        isOpen={Boolean(detailStation)}
        isCurrent={Boolean(
          detailStation &&
            player.sourceMode === 'radio' &&
            activeStation &&
            detailStation.id === activeStation.id
        )}
        status={player.status}
        isFavorite={detailStation ? player.favorites.includes(detailStation.id) : false}
        onClose={() => setDetailStation(null)}
        onPlay={player.playStation}
        onToggleFavorite={player.toggleFavorite}
      />
    </div>
  );
}
