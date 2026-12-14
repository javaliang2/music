import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  CalendarClock,
  ChevronRight,
  HardDrive,
  Heart,
  Loader2,
  Maximize2,
  Monitor,
  Moon,
  Pause,
  Play,
  Plus,
  Radio,
  RotateCcw,
  Search,
  Shuffle,
  Sun,
  Trash2,
  X,
} from 'lucide-react';
import { CURATED_STATIONS } from './data/stationSeeds.ts';
import { HERO_STUDIO_IMAGE, resolveStationArtworkUrl } from './data/stationArtwork.ts';
import { FmDialScale } from './components/FmDialScale.tsx';
import { NowPlayingSheet } from './components/NowPlayingSheet.tsx';
import { OfflineIndicator } from './components/OfflineIndicator.tsx';
import { PersonalLibrarySection } from './components/PersonalLibrarySection.tsx';
import { PlaybackSettingsModal } from './components/PlaybackSettingsModal.tsx';
import { PlayerBar } from './components/PlayerBar.tsx';
import { PWAInstallButton } from './components/PWAInstallButton.tsx';
import { SpectrumVisualizer } from './components/SpectrumVisualizer.tsx';
import { StationArtwork } from './components/StationArtwork.tsx';
import { StationDetailDrawer } from './components/StationDetailDrawer.tsx';
import { type NavSection, TopBar } from './components/TopBar.tsx';
import { TvSection } from './components/TvSection.tsx';
import { useRadioPlayer } from './hooks/useRadioPlayer.ts';
import { useTheme } from './hooks/useTheme.ts';
import type {
  GenreCategory,
  RadioStation,
  RegionCode,
  ServerRoutingConfig,
} from './types/radio.ts';
import type { WebDavConnectionInfo, WebDavEntry, WebDavTrack } from './types/webdav.ts';
import {
  buildCustomRadioStation,
  loadCustomRadioStations,
  normalizeRadioStreamUrl,
  saveCustomRadioStations,
} from './utils/customStations.ts';

const REGION_FILTERS: { id: RegionCode; label: string }[] = [
  { id: 'all', label: '全部地区' },
  { id: 'mainland', label: '中国大陆' },
  { id: 'hongkong', label: '港澳' },
  { id: 'taiwan', label: '台湾' },
  { id: 'southeast_asia', label: '新马华语' },
  { id: 'americas_oceania', label: '北美澳新' },
  { id: 'europe_americas', label: '欧美' },
  { id: 'global_net', label: '全球网络' },
  { id: 'news', label: '新闻时事' },
  { id: 'custom', label: '自定义' },
];

const GENRE_FILTERS: { id: GenreCategory; label: string }[] = [
  { id: 'all', label: '全部曲风' },
  { id: 'pop', label: '华语流行' },
  { id: 'cantopop', label: '粤语金曲' },
  { id: 'classic', label: '怀旧金曲' },
  { id: 'indie', label: '民谣独立' },
  { id: 'jazz', label: '都市爵士' },
  { id: 'guofeng', label: '国风民乐' },
  { id: 'news', label: '新闻资讯' },
];

const CUSTOM_GENRE_OPTIONS: { id: Exclude<GenreCategory, 'all'>; label: string }[] = [
  { id: 'pop', label: '华语流行' },
  { id: 'cantopop', label: '粤语金曲' },
  { id: 'classic', label: '怀旧金曲' },
  { id: 'indie', label: '民谣独立' },
  { id: 'jazz', label: '都市爵士' },
  { id: 'guofeng', label: '国风民乐' },
  { id: 'news', label: '新闻资讯' },
];

const MOBILE_REGION_CARDS: { id: Exclude<RegionCode, 'all'>; label: string; desc: string }[] = [
  { id: 'mainland', label: '中国大陆', desc: '京沪穗深与国风民乐' },
  { id: 'hongkong', label: '港澳', desc: '港台 RTHK · 澳广与粤语经典' },
  { id: 'taiwan', label: '台湾', desc: '台北独立民谣与流行网' },
  { id: 'news', label: '新闻时事', desc: '央广 · 港台 · 第一财经直播' },
  { id: 'southeast_asia', label: '新马华语', desc: '988 · MY · YES 933' },
  { id: 'americas_oceania', label: '北美澳新', desc: '温哥华 · 多伦多 · 悉尼' },
  { id: 'europe_americas', label: '欧美', desc: 'Capital · KEXP · Radio Paradise' },
  { id: 'global_net', label: '全球网络', desc: '320K 高清华语与粤语流' },
  { id: 'custom', label: '自定义', desc: '手动添加与管理个人电台源' },
];

export default function App() {
  const { themePreference, isDark, ecoGlass, setTheme, toggleTheme, setEcoGlass } = useTheme();
  const [curatedStations, setCuratedStations] = useState<RadioStation[]>(CURATED_STATIONS);
  const [customStations, setCustomStations] = useState<RadioStation[]>(() =>
    loadCustomRadioStations()
  );
  const [isLoadingStations, setIsLoadingStations] = useState(true);
  const [activeNav, setActiveNav] = useState<NavSection>('discover');
  const [regionFilter, setRegionFilter] = useState<RegionCode>('all');
  const [genreFilter, setGenreFilter] = useState<GenreCategory>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [showAllMobileList, setShowAllMobileList] = useState(false);
  const [detailStation, setDetailStation] = useState<RadioStation | null>(null);
  const [nowPlayingOpen, setNowPlayingOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [heroImgFailed, setHeroImgFailed] = useState(false);
  const [serverRoutingConfig, setServerRoutingConfig] = useState<ServerRoutingConfig | null>(null);

  const [customManagerOpen, setCustomManagerOpen] = useState(false);
  const [customName, setCustomName] = useState('');
  const [customUrl, setCustomUrl] = useState('');
  const [customFrequency, setCustomFrequency] = useState('');
  const [customCity, setCustomCity] = useState('');
  const [customGenre, setCustomGenre] = useState<Exclude<GenreCategory, 'all'>>('pop');
  const [customNotice, setCustomNotice] = useState<{ type: 'ok' | 'err'; text: string } | null>(
    null
  );

  // WebDAV in-memory session state (never stored in localStorage)
  const [webdavSession, setWebdavSession] = useState<WebDavConnectionInfo | null>(null);
  const [webdavPath, setWebdavPath] = useState('/');
  const [webdavEntries, setWebdavEntries] = useState<WebDavEntry[]>([]);
  const [webdavLoading, setWebdavLoading] = useState(false);
  const [webdavError, setWebdavError] = useState<string | null>(null);

  const directoryRef = useRef<HTMLElement | null>(null);
  const regionSectionRef = useRef<HTMLDivElement | null>(null);
  const genreSectionRef = useRef<HTMLDivElement | null>(null);
  const mobileResultsRef = useRef<HTMLDivElement | null>(null);
  const mobileDiscoverDirectoryRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    let cancelled = false;
    fetch('/api/stations')
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (cancelled || !data) return;
        if (Array.isArray(data.stations) && data.stations.length > 0) {
          setCuratedStations(data.stations);
        }
        if (data.routing && typeof data.routing === 'object') {
          setServerRoutingConfig({
            cnProxyOrigin:
              typeof data.routing.cnProxyOrigin === 'string' ? data.routing.cnProxyOrigin : null,
            nodeRegion:
              typeof data.routing.nodeRegion === 'string' ? data.routing.nodeRegion : 'primary',
          });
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

  const stations = useMemo(
    () => [...curatedStations, ...customStations],
    [curatedStations, customStations]
  );

  const player = useRadioPlayer(stations, serverRoutingConfig);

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
    if (section === 'library' || section === 'discover' || section === 'tv') {
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    if (section === 'regions') {
      if (window.innerWidth < 768) {
        window.scrollTo({ top: 0, behavior: 'smooth' });
      } else {
        setTimeout(() => {
          directoryRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }, 40);
      }
      return;
    }
    if (section === 'genres') {
      if (window.innerWidth < 768) {
        window.scrollTo({ top: 0, behavior: 'smooth' });
      } else {
        setTimeout(() => {
          genreSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }, 40);
      }
      return;
    }
    if (section === 'favorites') {
      if (window.innerWidth < 768) {
        window.scrollTo({ top: 0, behavior: 'smooth' });
      } else {
        setTimeout(() => {
          directoryRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }, 40);
      }
    }
  };

  const applyRegionSelection = (regionId: RegionCode) => {
    setRegionFilter(regionId);
    if (regionId === 'news' && genreFilter !== 'all' && genreFilter !== 'news') {
      setGenreFilter('all');
    } else if (regionId !== 'all' && regionId !== 'news' && genreFilter === 'news') {
      setGenreFilter('all');
    }
  };

  const applyGenreSelection = (genreId: GenreCategory) => {
    setGenreFilter(genreId);
    if (genreId === 'news' && regionFilter !== 'all' && regionFilter !== 'news') {
      setRegionFilter('all');
    } else if (genreId !== 'all' && genreId !== 'news' && regionFilter === 'news') {
      setRegionFilter('all');
    }
  };

  const handleMobileRegionCardSelect = (regionId: Exclude<RegionCode, 'all'>) => {
    const next = regionFilter === regionId ? 'all' : regionId;
    applyRegionSelection(next);
    setTimeout(() => {
      mobileResultsRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 50);
  };

  const handleMobileDiscoverRegionSelect = (regionId: RegionCode) => {
    applyRegionSelection(regionId);
    setTimeout(() => {
      mobileDiscoverDirectoryRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 40);
  };

  const handleDesktopRegionSelect = (regionId: RegionCode) => {
    applyRegionSelection(regionId);
    if (activeNav === 'favorites' && regionId !== 'all') {
      setActiveNav('regions');
    }
    setTimeout(() => {
      directoryRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 40);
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
  const heroImageUrl = activeStation ? resolveStationArtworkUrl(activeStation) : HERO_STUDIO_IMAGE;
  const desktopDialStations = filteredStations.length > 0 ? filteredStations : stations;

  useEffect(() => {
    setHeroImgFailed(false);
  }, [heroImageUrl]);

  const isHeroPlaying = player.sourceMode === 'radio' && player.status === 'playing';
  const isHeroConnecting = player.sourceMode === 'radio' && player.status === 'connecting';

  useEffect(() => {
    if (player.status === 'playing' || player.status === 'connecting') {
      if (player.sourceMode === 'webdav' && player.currentTrack) {
        document.title = `▶ ${player.currentTrack.title} - 星海调频`;
        return;
      }
      if (activeStation) {
        document.title = `▶ ${activeStation.name} · ${activeStation.frequency} - 星海调频`;
        return;
      }
    }
    document.title = '星海调频 — 全球华语音乐电台';
  }, [activeStation, player.currentTrack, player.sourceMode, player.status]);

  const handleAddCustomStation = useCallback(
    (playAfterAdd: boolean) => {
      const normalized = normalizeRadioStreamUrl(customUrl);
      if (!normalized) {
        setCustomNotice({
          type: 'err',
          text: '请输入有效的 http:// 或 https:// 直播流地址',
        });
        return;
      }
      if (customStations.some((s) => s.streamUrl === normalized)) {
        setCustomNotice({
          type: 'err',
          text: '该直播流地址已在自定义列表中',
        });
        return;
      }
      const created = buildCustomRadioStation({
        name: customName,
        streamUrl: normalized,
        frequency: customFrequency,
        city: customCity,
        genre: customGenre,
      });
      if (!created) {
        setCustomNotice({
          type: 'err',
          text: '无法识别当前直播流地址，请检查格式',
        });
        return;
      }

      const next = [created, ...customStations];
      setCustomStations(next);
      saveCustomRadioStations(next);
      setCustomName('');
      setCustomUrl('');
      setCustomFrequency('');
      setCustomCity('');
      setRegionFilter('custom');
      setGenreFilter('all');

      const isHttpsPage =
        typeof window !== 'undefined' && window.location.protocol === 'https:';
      const httpHint =
        isHttpsPage && normalized.startsWith('http://')
          ? '（当前为 HTTPS 页面，http:// 流可能被浏览器拦截，建议在安卓端收听）'
          : '';
      setCustomNotice({
        type: 'ok',
        text: `已添加「${created.name}」${httpHint}`,
      });

      if (playAfterAdd) {
        player.playStation(created);
      }
    },
    [customCity, customFrequency, customGenre, customName, customStations, customUrl, player]
  );

  const handleDeleteCustomStation = useCallback(
    (target: RadioStation) => {
      if (!target.isCustom) return;
      const next = customStations.filter((s) => s.id !== target.id);
      setCustomStations(next);
      saveCustomRadioStations(next);
      player.handleStationsRemoved([target.id], curatedStations[0] || next[0] || null);
      if (detailStation?.id === target.id) {
        setDetailStation(null);
      }
      setCustomNotice({ type: 'ok', text: `已删除自定义源「${target.name}」` });
    },
    [curatedStations, customStations, detailStation, player]
  );

  const handleClearCustomStations = useCallback(() => {
    if (customStations.length === 0) return;
    const removedIds = customStations.map((s) => s.id);
    setCustomStations([]);
    saveCustomRadioStations([]);
    player.handleStationsRemoved(removedIds, curatedStations[0] || null);
    if (detailStation && removedIds.includes(detailStation.id)) {
      setDetailStation(null);
    }
    setCustomNotice({ type: 'ok', text: `已清空 ${removedIds.length} 个自定义电台源` });
  }, [curatedStations, customStations, detailStation, player]);

  const regionCounts = useMemo(() => {
    const map: Record<string, number> = {
      all: stations.length,
      mainland: 0,
      hongkong: 0,
      taiwan: 0,
      southeast_asia: 0,
      americas_oceania: 0,
      europe_americas: 0,
      global_net: 0,
      news: 0,
      custom: 0,
    };
    for (const s of stations) {
      map[s.region] = (map[s.region] || 0) + 1;
    }
    return map;
  }, [stations]);

  const activeRegionLabel =
    REGION_FILTERS.find((r) => r.id === regionFilter)?.label || '全部地区';

  const resetFilters = () => {
    setActiveNav('discover');
    setRegionFilter('all');
    setGenreFilter('all');
    setSearchQuery('');
  };

  const hasActiveFilter =
    regionFilter !== 'all' || genreFilter !== 'all' || searchQuery.trim().length > 0;
  const mobileVisibleStations =
    showAllMobileList || hasActiveFilter || activeNav === 'favorites'
      ? filteredStations
      : filteredStations.slice(0, 20);

  const renderMobileStationRow = (station: RadioStation) => {
    const isCurrent = player.sourceMode === 'radio' && activeStation?.id === station.id;
    const isLive = isCurrent && player.status === 'playing';
    const isBuffering = isCurrent && player.status === 'connecting';
    const isFav = player.favorites.includes(station.id);

    return (
      <div
        key={station.id}
        className={`flex min-h-[66px] items-center justify-between gap-2.5 px-3.5 py-2.5 transition-colors ${
          isCurrent
            ? 'bg-[#E13B2B]/[0.08] dark:bg-[#E13B2B]/[0.13]'
            : 'active:bg-black/[0.04] dark:active:bg-white/[0.05]'
        }`}
      >
        <button
          type="button"
          onClick={() => player.playStation(station)}
          className="flex min-w-0 flex-1 items-center gap-3 text-left"
        >
          <span
            className={`relative flex h-12 w-12 shrink-0 items-center justify-center overflow-hidden rounded-xl border transition-shadow ${
              isCurrent
                ? 'border-[#E13B2B] shadow-xs shadow-[#E13B2B]/25'
                : 'border-white/70 dark:border-white/15'
            }`}
          >
            <StationArtwork station={station} compact className="h-full w-full" />
            {isCurrent ? (
              <span className="absolute inset-0 flex items-center justify-center bg-black/50 text-[#E13B2B] backdrop-blur-xs">
                {isBuffering ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : isLive ? (
                  <Pause className="h-4 w-4" />
                ) : (
                  <Play className="h-4 w-4 translate-x-0.5" />
                )}
              </span>
            ) : (
              <span
                aria-hidden="true"
                className="absolute right-1 bottom-1 flex h-4 w-4 items-center justify-center rounded-full border border-white/25 bg-black/50 text-white backdrop-blur-xs"
              >
                <Play className="h-2.5 w-2.5 translate-x-[0.5px]" />
              </span>
            )}
          </span>

          <div className="min-w-0 flex-1">
            <div
              className={`truncate text-sm font-semibold ${
                isCurrent ? 'text-[#E13B2B]' : 'text-[#18191C] dark:text-[#F5F2EB]'
              }`}
            >
              {station.name}
            </div>
            <div className="mt-0.5 flex items-center gap-1.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
              <span className="font-mono-tuner shrink-0 font-medium text-[#374151] dark:text-[#D1D5DB]">
                {station.frequency}
              </span>
              <span aria-hidden="true">·</span>
              <span className="truncate">{station.city}</span>
              <span aria-hidden="true">·</span>
              <span className="shrink-0">{station.genreLabel}</span>
            </div>
          </div>
        </button>

        <div className="flex items-center shrink-0">
          <button
            type="button"
            onClick={() => setDetailStation(station)}
            aria-label={`查看 ${station.name} 节目单`}
            className="flex h-11 w-11 items-center justify-center rounded-full text-[#3F4554] transition-transform active:scale-90 active:bg-black/10 dark:text-[#C4CCD9] dark:active:bg-white/10"
          >
            <CalendarClock className="h-4 w-4" aria-hidden="true" />
          </button>

          <button
            type="button"
            onClick={() => player.toggleFavorite(station.id)}
            aria-label={isFav ? `取消收藏 ${station.name}` : `收藏 ${station.name}`}
            className="flex h-11 w-11 items-center justify-center rounded-full text-[#3F4554] transition-transform active:scale-90 active:bg-black/10 dark:text-[#C4CCD9] dark:active:bg-white/10"
          >
            <Heart
              className={`h-4 w-4 transition-transform ${
                isFav ? 'scale-105 fill-[#E13B2B] text-[#E13B2B]' : ''
              }`}
            />
          </button>

          {station.isCustom && (
            <button
              type="button"
              onClick={() => handleDeleteCustomStation(station)}
              aria-label={`删除自定义电台 ${station.name}`}
              className="flex h-11 w-11 items-center justify-center rounded-full text-[#DC2626] transition-transform active:scale-90 active:bg-[#DC2626]/10 dark:text-[#F87171]"
            >
              <Trash2 className="h-4 w-4" aria-hidden="true" />
            </button>
          )}
        </div>
      </div>
    );
  };

  const renderCustomStationPanel = (isCompact: boolean) => {
    const showPanel = regionFilter === 'custom' || customManagerOpen;
    if (!showPanel) return null;

    return (
      <div
        className={`ios-glass-card ${
          isCompact ? 'mb-3 rounded-3xl p-4' : 'mt-5 rounded-3xl p-5'
        }`}
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
              添加自定义电台源
            </h3>
            <p className="mt-0.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
              支持 MP3 / AAC / OGG / HLS (.m3u8) 音频直播流，仅保存在当前设备
            </p>
          </div>
          {customStations.length > 0 && (
            <button
              type="button"
              onClick={handleClearCustomStations}
              className="flex min-h-[40px] items-center gap-1.5 rounded-full px-3 text-xs font-medium text-[#DC2626] hover:bg-[#DC2626]/10 whitespace-nowrap shrink-0 dark:text-[#F87171]"
            >
              <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
              <span>清空全部 ({customStations.length})</span>
            </button>
          )}
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            handleAddCustomStation(true);
          }}
          className="mt-3.5 space-y-2.5"
        >
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-[1fr_1.6fr]">
            <input
              type="text"
              value={customName}
              onChange={(e) => setCustomName(e.target.value)}
              placeholder="电台名称（可选，如 私人音乐台）"
              aria-label="自定义电台名称"
              className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/75 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
            />
            <input
              type="url"
              value={customUrl}
              onChange={(e) => setCustomUrl(e.target.value)}
              placeholder="电台直播流地址（https://... 或 http://...）"
              aria-label="自定义电台直播流地址"
              required
              className="min-h-[44px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/75 px-3.5 text-sm text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
            />
          </div>

          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-[0.8fr_0.9fr_1fr_auto_auto]">
            <input
              type="text"
              value={customFrequency}
              onChange={(e) => setCustomFrequency(e.target.value)}
              placeholder="频率（可选，如 98.8）"
              aria-label="自定义电台频率"
              className="min-h-[42px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/75 px-3.5 text-xs text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
            />
            <input
              type="text"
              value={customCity}
              onChange={(e) => setCustomCity(e.target.value)}
              placeholder="城市/备注（可选）"
              aria-label="自定义电台城市或备注"
              className="min-h-[42px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/75 px-3.5 text-xs text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB]"
            />
            <select
              value={customGenre}
              onChange={(e) =>
                setCustomGenre(e.target.value as Exclude<GenreCategory, 'all'>)
              }
              aria-label="自定义电台流派"
              className="min-h-[42px] w-full min-w-0 rounded-2xl border border-black/10 bg-white/75 px-3 text-xs font-medium text-[#18191C] outline-none focus:border-[#E13B2B] dark:border-white/15 dark:bg-[#1E2430] dark:text-[#F5F2EB]"
            >
              {CUSTOM_GENRE_OPTIONS.map((opt) => (
                <option key={opt.id} value={opt.id}>
                  流派：{opt.label}
                </option>
              ))}
            </select>
            <button
              type="button"
              onClick={() => handleAddCustomStation(false)}
              className="ios-glass-control min-h-[44px] rounded-2xl px-4 text-xs font-semibold text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
            >
              仅添加
            </button>
            <button
              type="submit"
              className="ios-glass-btn-primary min-h-[44px] rounded-2xl px-5 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-95"
            >
              添加并收听
            </button>
          </div>
        </form>

        {customNotice && (
          <p
            className={`mt-2.5 text-xs font-medium ${
              customNotice.type === 'ok'
                ? 'text-[#0F766E] dark:text-[#5EEAD4]'
                : 'text-[#DC2626] dark:text-[#F87171]'
            }`}
          >
            {customNotice.text}
          </p>
        )}
      </div>
    );
  };

  return (
    <div className="relative min-h-screen overflow-x-clip bg-[#DCE4F3] pb-[calc(env(safe-area-inset-bottom)+9rem)] text-[#101319] dark:bg-[#141A26] dark:text-[#F5F2EB] md:pb-32">
      {/* Chromatic studio refraction orbs so Liquid Glass panes catch live depth and light */}
      <div aria-hidden="true" className="pointer-events-none fixed inset-0 -z-10 overflow-hidden">
        <div className="liquid-orb-a absolute -top-32 -right-28 h-[560px] w-[560px] rounded-full bg-[radial-gradient(circle,rgba(225,59,43,0.16)_0%,rgba(225,59,43,0)_66%)] dark:bg-[radial-gradient(circle,rgba(225,59,43,0.24)_0%,rgba(225,59,43,0)_66%)]" />
        <div className="liquid-orb-b absolute top-[28%] -left-36 h-[540px] w-[540px] rounded-full bg-[radial-gradient(circle,rgba(59,130,246,0.16)_0%,rgba(59,130,246,0)_66%)] dark:bg-[radial-gradient(circle,rgba(96,165,250,0.20)_0%,rgba(96,165,250,0)_66%)]" />
        <div className="liquid-orb-a absolute -bottom-36 right-[6%] h-[500px] w-[500px] rounded-full bg-[radial-gradient(circle,rgba(255,255,255,0.82)_0%,rgba(245,158,11,0.10)_42%,rgba(255,255,255,0)_70%)] dark:bg-[radial-gradient(circle,rgba(168,85,247,0.18)_0%,rgba(225,59,43,0.08)_44%,rgba(15,23,42,0)_70%)]" />
      </div>

      <TopBar
        activeNav={activeNav}
        themePreference={themePreference}
        isDark={isDark}
        onToggleTheme={toggleTheme}
        onSelectNav={handleSelectNav}
        onRandomTune={() => {
          if (activeNav === 'library' || activeNav === 'tv') setActiveNav('discover');
          player.playRandom();
        }}
        onOpenSettings={() => setSettingsOpen(true)}
      />
      <OfflineIndicator />

      <main className="mx-auto max-w-[1280px] px-4 sm:px-6">
        {activeNav === 'tv' ? (
          <TvSection
            externalAudioPlaying={
              player.status === 'playing' || player.status === 'connecting'
            }
            onBeforePlayTv={player.pauseForExternalMedia}
          />
        ) : activeNav === 'library' ? (
          <>
            <div className="hidden items-center justify-end pt-6 md:flex">
              <button
                type="button"
                onClick={toggleTheme}
                aria-label="切换日间、夜间或跟随系统主题"
                className="ios-glass-control flex h-10 items-center gap-2 rounded-full px-4 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
              >
                {themePreference === 'system' ? (
                  <>
                    <Monitor className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>跟随系统</span>
                  </>
                ) : themePreference === 'light' ? (
                  <>
                    <Sun className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>日间模式</span>
                  </>
                ) : (
                  <>
                    <Moon className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                    <span>夜间模式</span>
                  </>
                )}
              </button>
            </div>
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
          </>
        ) : (
          <>
            {/* ============================================================== */}
            {/* MOBILE NATIVE APP VIEWS (< md)                                 */}
            {/* ============================================================== */}
            <div className="space-y-6 pt-3.5 pb-4 md:hidden">
              {activeNav === 'discover' && (
                <>
                  {/* Mobile Active Tuner Card */}
                  {activeStation && (
                    <section
                      aria-label="当前调频电台"
                      className="ios-glass-card rounded-[28px] p-4"
                    >
                      <div className="flex items-center gap-3.5">
                        <button
                          type="button"
                          onClick={() => setNowPlayingOpen(true)}
                          aria-label="展开全屏播放器"
                          className={`h-[80px] w-[80px] shrink-0 overflow-hidden rounded-2xl border border-white/75 shadow-sm transition-transform active:scale-95 dark:border-white/15 ${
                            isHeroPlaying ? 'ring-2 ring-[#E13B2B]/55 ring-offset-2 ring-offset-white/60 dark:ring-offset-[#15181F]' : ''
                          }`}
                        >
                          <StationArtwork station={activeStation} className="h-full w-full" />
                        </button>

                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-1.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                            <span className="font-mono-tuner font-semibold text-[#E13B2B]">
                              {activeStation.frequency}
                            </span>
                            <span aria-hidden="true">·</span>
                            <span className="truncate">{activeStation.city}</span>
                            <span aria-hidden="true">·</span>
                            <span className="shrink-0">{activeStation.genreLabel}</span>
                          </div>
                          <button
                            type="button"
                            onClick={() => setNowPlayingOpen(true)}
                            className="font-serif-editorial mt-1 block w-full truncate text-left text-[18px] leading-snug font-bold text-[#18191C] dark:text-[#F5F2EB]"
                          >
                            {activeStation.name}
                          </button>
                          <div className="mt-1 flex items-center justify-between gap-2">
                            <span className="truncate text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                              {activeStation.currentProgram}
                            </span>
                            <SpectrumVisualizer
                              status={player.sourceMode === 'radio' ? player.status : 'idle'}
                              bars={8}
                            />
                          </div>
                        </div>
                      </div>

                      {/* Reconnect or Error Banner */}
                      {player.sourceMode === 'radio' &&
                        player.isReconnecting &&
                        player.errorMessage && (
                          <div
                            role="status"
                            className="mt-3 flex items-center justify-between gap-2 rounded-2xl border border-[#D97706]/40 bg-[#FEF3C7]/80 px-3 py-2 text-xs text-[#92400E] backdrop-blur-md dark:bg-[#D97706]/15 dark:text-[#FCD34D]"
                          >
                            <span className="flex items-center gap-1.5 truncate">
                              <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin" />
                              <span className="truncate">
                                {player.errorMessage} ({player.reconnectSecondsLeft}s)
                              </span>
                            </span>
                            <button
                              type="button"
                              onClick={player.playNext}
                              className="shrink-0 font-medium underline"
                            >
                              换台
                            </button>
                          </div>
                        )}

                      {player.sourceMode === 'radio' &&
                        !player.isReconnecting &&
                        player.status === 'error' &&
                        player.errorMessage && (
                          <div
                            role="status"
                            className="mt-3 flex items-center justify-between gap-2 rounded-2xl border border-[#DC2626]/40 bg-[#DC2626]/10 px-3 py-2 text-xs text-[#B91C1C] backdrop-blur-md dark:text-[#FCA5A5]"
                          >
                            <span className="truncate">{player.errorMessage}</span>
                            <button
                              type="button"
                              onClick={() => player.playStation(activeStation)}
                              className="shrink-0 font-medium underline"
                            >
                              重试
                            </button>
                          </div>
                        )}

                      {/* Compact Thumb Action Row */}
                      <div className="mt-3.5 flex items-center gap-2">
                        <button
                          type="button"
                          onClick={() => player.playStation(activeStation)}
                          className="ios-glass-btn-primary flex h-11 flex-1 items-center justify-center gap-2 rounded-2xl px-4 text-sm font-semibold text-white transition-transform active:scale-[0.98] dark:text-[#F5F2EB]"
                        >
                          {isHeroConnecting ? (
                            <>
                              <Loader2 className="h-4 w-4 animate-spin" />
                              <span>连接中…</span>
                            </>
                          ) : isHeroPlaying ? (
                            <>
                              <Pause className="h-4 w-4" />
                              <span>暂停收听</span>
                            </>
                          ) : (
                            <>
                              <Play className="h-4 w-4" />
                              <span>立即收听</span>
                            </>
                          )}
                        </button>

                        <button
                          type="button"
                          onClick={() => setNowPlayingOpen(true)}
                          aria-label="打开全屏调频面板"
                          className="ios-glass-control flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl text-[#18191C] transition-transform active:scale-95 dark:text-[#F5F2EB]"
                        >
                          <Maximize2 className="h-4 w-4" />
                        </button>

                        <button
                          type="button"
                          onClick={() => player.toggleFavorite(activeStation.id)}
                          aria-label={
                            player.favorites.includes(activeStation.id) ? '取消收藏' : '收藏'
                          }
                          className="ios-glass-control flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl text-[#3F4554] transition-transform active:scale-95 dark:text-[#C4CCD9]"
                        >
                          <Heart
                            className={`h-4 w-4 ${
                              player.favorites.includes(activeStation.id)
                                ? 'fill-[#E13B2B] text-[#E13B2B]'
                                : ''
                            }`}
                          />
                        </button>

                        <button
                          type="button"
                          onClick={() => setDetailStation(activeStation)}
                          aria-label="查看节目单"
                          className="ios-glass-control flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl text-[#3F4554] transition-transform active:scale-95 dark:text-[#C4CCD9]"
                        >
                          <CalendarClock className="h-4 w-4" />
                        </button>
                      </div>

                      <div className="mt-3.5">
                        <FmDialScale
                          stations={stations}
                          activeStation={activeStation}
                          onSelectStation={player.playStation}
                        />
                      </div>
                    </section>
                  )}

                  {/* Mobile Horizontal Swipe Carousel: Featured Cities */}
                  <section aria-label="城市频率精选">
                    <div className="mb-2.5 flex items-center justify-between">
                      <h2 className="font-serif-editorial text-lg font-bold text-[#18191C] dark:text-[#F5F2EB]">
                        城市频率精选
                      </h2>
                      <button
                        type="button"
                        onClick={() => handleSelectNav('regions')}
                        className="flex items-center gap-0.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]"
                      >
                        <span>全部 {stations.length} 台</span>
                        <ChevronRight className="h-3.5 w-3.5" />
                      </button>
                    </div>

                    <div className="no-scrollbar -mx-4 flex snap-x snap-mandatory gap-3 overflow-x-auto px-4 pb-1">
                      {featuredStations.map((station) => {
                        const isCurrent =
                          player.sourceMode === 'radio' && activeStation?.id === station.id;
                        const isLive = isCurrent && player.status === 'playing';
                        return (
                          <button
                            key={station.id}
                            type="button"
                            onClick={() => player.playStation(station)}
                            className={`w-[56vw] max-w-[208px] shrink-0 snap-start overflow-hidden rounded-[22px] text-left transition-transform active:scale-[0.98] ${
                              isCurrent ? 'ios-glass-card-active' : 'ios-glass-card'
                            }`}
                          >
                            <div className="relative aspect-[4/3] w-full overflow-hidden">
                              <StationArtwork station={station} className="h-full w-full" />
                              <div
                                aria-hidden="true"
                                className="pointer-events-none absolute inset-x-0 bottom-0 h-1/2 bg-gradient-to-t from-black/55 via-black/15 to-transparent"
                              />
                              <span className="absolute right-2.5 bottom-2.5 flex h-9 w-9 items-center justify-center rounded-full border border-white/30 bg-black/45 text-[#F5F2EB] shadow-sm backdrop-blur-md">
                                {isLive ? (
                                  <Pause className="h-4 w-4 text-[#E13B2B]" />
                                ) : (
                                  <Play className="h-4 w-4 translate-x-0.5" />
                                )}
                              </span>
                            </div>
                            <div className="p-3">
                              <div className="flex items-center gap-1.5 text-[11px] text-[#3F4554] dark:text-[#C4CCD9]">
                                <span className="font-mono-tuner font-medium text-[#E13B2B]">
                                  {station.frequency}
                                </span>
                                <span aria-hidden="true">·</span>
                                <span className="truncate">{station.city}</span>
                              </div>
                              <div className="font-serif-editorial mt-1 truncate text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                                {station.name.split('·')[0].trim()}
                              </div>
                            </div>
                          </button>
                        );
                      })}
                    </div>
                  </section>

                  {/* Mobile Recent Stations Horizontal Strip */}
                  {recentStations.length > 0 && (
                    <section aria-label="最近收听">
                      <h2 className="mb-2.5 text-sm font-semibold text-[#374151] dark:text-[#D1D5DB]">
                        最近收听
                      </h2>
                      <div className="no-scrollbar -mx-4 flex gap-2.5 overflow-x-auto px-4 pb-1">
                        {recentStations.map((s) => {
                          const isCurrent =
                            player.sourceMode === 'radio' && activeStation?.id === s.id;
                          return (
                            <button
                              key={s.id}
                              type="button"
                              onClick={() => player.playStation(s)}
                              className={`flex w-44 shrink-0 items-center gap-2.5 rounded-2xl p-2.5 text-left transition-transform active:scale-[0.98] ${
                                isCurrent ? 'ios-glass-card-active' : 'ios-glass-card'
                              }`}
                            >
                              <span className="relative h-9 w-9 shrink-0 overflow-hidden rounded-xl border border-white/70 dark:border-white/15">
                                <StationArtwork station={s} compact className="h-full w-full" />
                              </span>
                              <div className="min-w-0">
                                <div
                                  className={`truncate text-xs font-semibold ${
                                    isCurrent ? 'text-[#E13B2B]' : 'text-[#18191C] dark:text-[#F5F2EB]'
                                  }`}
                                >
                                  {s.name.split('·')[0].trim()}
                                </div>
                                <div className="font-mono-tuner mt-0.5 truncate text-[11px] text-[#3F4554] dark:text-[#C4CCD9]">
                                  {s.frequency} · {s.city}
                                </div>
                              </div>
                            </button>
                          );
                        })}
                      </div>
                    </section>
                  )}

                  {/* Mobile Quick Region Strip + Station Tap List */}
                  <section
                    ref={mobileDiscoverDirectoryRef}
                    className="scroll-mt-3"
                    aria-label="全球华语电台"
                  >
                    <div className="mb-3 flex items-center justify-between gap-2">
                      <h2 className="font-serif-editorial truncate text-lg font-bold text-[#18191C] dark:text-[#F5F2EB]">
                        全球华语电台 · {activeRegionLabel}
                      </h2>
                      <div className="flex items-center gap-2 shrink-0">
                        <span className="font-mono-tuner text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                          {filteredStations.length} 套频率
                        </span>
                        <button
                          type="button"
                          onClick={() => {
                            if (regionFilter !== 'custom') {
                              setRegionFilter('custom');
                              setCustomManagerOpen(true);
                            } else {
                              setCustomManagerOpen((prev) => !prev);
                            }
                          }}
                          className="ios-glass-control flex min-h-[36px] items-center gap-1 rounded-full px-3 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
                        >
                          <Plus className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                          <span>{regionFilter === 'custom' && customManagerOpen ? '收起' : '添加源'}</span>
                        </button>
                      </div>
                    </div>

                    <div className="no-scrollbar -mx-4 mb-3 flex gap-1.5 overflow-x-auto px-4 pb-1">
                      {REGION_FILTERS.map((region) => {
                        const active = regionFilter === region.id;
                        return (
                          <button
                            key={region.id}
                            type="button"
                            onClick={() => handleMobileDiscoverRegionSelect(region.id)}
                            className={`min-h-10 rounded-full px-3.5 py-2 text-xs font-medium whitespace-nowrap shrink-0 transition-transform active:scale-95 ${
                              active
                                ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                                : 'ios-glass-control text-[#3F4554] dark:text-[#C4CCD9]'
                            }`}
                          >
                            {region.label}
                          </button>
                        );
                      })}
                    </div>

                    {renderCustomStationPanel(true)}

                    {filteredStations.length === 0 ? (
                      <div className="ios-glass-card flex flex-col items-center justify-center rounded-3xl px-6 py-10 text-center">
                        <Radio className="h-7 w-7 text-[#4B5262] dark:text-[#9CA3AF]" />
                        <p className="mt-2.5 text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                          {regionFilter === 'custom'
                            ? '暂未添加自定义电台源'
                            : '没有找到符合条件的电台'}
                        </p>
                        <p className="mt-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                          {regionFilter === 'custom'
                            ? '请在上方输入名称与直播流地址，点击「添加并收听」即可开始。'
                            : '可以尝试切换地区频段或清空搜索条件。'}
                        </p>
                      </div>
                    ) : (
                      <div className="ios-glass-card overflow-hidden rounded-3xl divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                        {mobileVisibleStations.map(renderMobileStationRow)}
                      </div>
                    )}

                    {!showAllMobileList && !hasActiveFilter && filteredStations.length > 20 && (
                      <button
                        type="button"
                        onClick={() => setShowAllMobileList(true)}
                        className="ios-glass-control mt-3 flex h-11 w-full items-center justify-center rounded-2xl text-xs font-medium text-[#18191C] transition-transform active:scale-[0.99] dark:text-[#F5F2EB]"
                      >
                        展开全部 {filteredStations.length} 个全球电台
                      </button>
                    )}
                  </section>
                </>
              )}

              {/* Mobile Tab 2: 频道探索 (Search + Regions + Genres) */}
              {(activeNav === 'regions' || activeNav === 'genres') && (
                <>
                  {/* Mobile Native Search Bar */}
                  <div className="relative">
                    <Search
                      className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#3F4554] dark:text-[#C4CCD9]"
                      aria-hidden="true"
                    />
                    <input
                      type="search"
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      placeholder="搜索电台名称、城市、新闻或 FM 频率…"
                      aria-label="搜索电台名称、城市或频率"
                      className="ios-glass-control h-11 w-full rounded-2xl pr-11 pl-10 text-sm text-[#18191C] placeholder-[#4B5262] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#9CA3AF]"
                    />
                    {searchQuery && (
                      <button
                        type="button"
                        onClick={() => setSearchQuery('')}
                        aria-label="清空搜索"
                        className="absolute top-1/2 right-1 flex h-10 w-10 -translate-y-1/2 items-center justify-center rounded-full text-[#3F4554] active:scale-90 dark:text-[#C4CCD9]"
                      >
                        <X className="h-4 w-4" />
                      </button>
                    )}
                  </div>

                  {/* 2-Column Legible Region Cards Grid */}
                  <div>
                    <div className="mb-2.5 flex items-center justify-between">
                      <span className="text-xs font-medium text-[#374151] dark:text-[#D1D5DB]">
                        按地区与资讯分类收听
                      </span>
                      {regionFilter !== 'all' && (
                        <button
                          type="button"
                          onClick={() => setRegionFilter('all')}
                          className="min-h-8 px-1 text-xs font-medium text-[#E13B2B]"
                        >
                          查看全部地区
                        </button>
                      )}
                    </div>
                    <div className="grid grid-cols-2 gap-2.5">
                      {MOBILE_REGION_CARDS.map((card) => {
                        const active = regionFilter === card.id;
                        return (
                          <button
                            key={card.id}
                            type="button"
                            onClick={() => handleMobileRegionCardSelect(card.id)}
                            className={`min-h-[64px] rounded-2xl p-3 text-left transition-transform active:scale-[0.98] ${
                              card.id === 'custom' ? 'col-span-2 ' : ''
                            }${
                              active ? 'ios-glass-card-active' : 'ios-glass-card'
                            }`}
                          >
                            <div className="flex items-baseline justify-between gap-1.5">
                              <span className="truncate text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                                {card.label}
                              </span>
                              <span className="font-mono-tuner shrink-0 text-xs font-semibold text-[#E13B2B]">
                                {regionCounts[card.id] ?? 0}
                              </span>
                            </div>
                            <p className="mt-1 truncate text-[11px] text-[#3F4554] dark:text-[#C4CCD9]">
                              {card.desc}
                            </p>
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  {/* Horizontal Genre Scroller */}
                  <div className="no-scrollbar -mx-4 flex gap-1.5 overflow-x-auto px-4 pb-1">
                    {GENRE_FILTERS.map((genre) => {
                      const active = genreFilter === genre.id;
                      return (
                        <button
                          key={genre.id}
                          type="button"
                          onClick={() => applyGenreSelection(genre.id)}
                          className={`min-h-11 rounded-full px-3.5 py-2 text-xs font-medium whitespace-nowrap shrink-0 transition-transform active:scale-95 ${
                            active
                              ? 'bg-[#18191C] text-white shadow-sm dark:bg-white/90 dark:text-[#1C222E]'
                              : 'ios-glass-control text-[#3F4554] dark:text-[#C4CCD9]'
                          }`}
                        >
                          {genre.label}
                        </button>
                      );
                    })}
                  </div>

                  {/* Filtered Results (scroll anchor when tapping any region card) */}
                  <div ref={mobileResultsRef} className="scroll-mt-4">
                    <div className="mb-2.5 flex items-center justify-between gap-2 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                      <span className="truncate">
                        筛选结果 · {activeRegionLabel} · {filteredStations.length} 套
                      </span>
                      <div className="flex items-center gap-2 shrink-0">
                        <button
                          type="button"
                          onClick={() => {
                            if (regionFilter !== 'custom') {
                              setRegionFilter('custom');
                              setCustomManagerOpen(true);
                            } else {
                              setCustomManagerOpen((prev) => !prev);
                            }
                          }}
                          className="ios-glass-control flex min-h-8 items-center gap-1 rounded-full px-2.5 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 dark:text-[#F5F2EB]"
                        >
                          <Plus className="h-3 w-3 text-[#E13B2B]" aria-hidden="true" />
                          <span>{regionFilter === 'custom' && customManagerOpen ? '收起' : '添加源'}</span>
                        </button>
                        {hasActiveFilter && (
                          <button
                            type="button"
                            onClick={resetFilters}
                            className="min-h-8 px-1 font-medium text-[#E13B2B] whitespace-nowrap shrink-0"
                          >
                            重置条件
                          </button>
                        )}
                      </div>
                    </div>

                    {renderCustomStationPanel(true)}

                    {filteredStations.length === 0 ? (
                      <div className="ios-glass-card flex flex-col items-center justify-center rounded-3xl px-6 py-12 text-center">
                        <Radio className="h-7 w-7 text-[#4B5262] dark:text-[#9CA3AF]" />
                        <p className="mt-2.5 text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                          {regionFilter === 'custom'
                            ? '暂未添加自定义电台源'
                            : '没有找到符合条件的电台'}
                        </p>
                        {regionFilter === 'custom' && (
                          <p className="mt-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                            请在上方表单填入电台直播流地址并点击「添加并收听」
                          </p>
                        )}
                        <button
                          type="button"
                          onClick={resetFilters}
                          className="ios-glass-control mt-4 flex h-11 items-center gap-1.5 rounded-2xl px-4 text-xs font-medium text-[#18191C] dark:text-[#F5F2EB]"
                        >
                          <RotateCcw className="h-3.5 w-3.5" />
                          <span>查看全部频道</span>
                        </button>
                      </div>
                    ) : (
                      <div className="ios-glass-card overflow-hidden rounded-3xl divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                        {mobileVisibleStations.map(renderMobileStationRow)}
                      </div>
                    )}

                    {!showAllMobileList && !hasActiveFilter && filteredStations.length > 20 && (
                      <button
                        type="button"
                        onClick={() => setShowAllMobileList(true)}
                        className="ios-glass-control mt-3 flex h-11 w-full items-center justify-center rounded-2xl text-xs font-medium text-[#18191C] transition-transform active:scale-[0.99] dark:text-[#F5F2EB]"
                      >
                        显示全部 {filteredStations.length} 个结果
                      </button>
                    )}
                  </div>
                </>
              )}

              {/* Mobile Tab 3: 我的收藏 */}
              {activeNav === 'favorites' && (
                <>
                  <div className="flex items-start justify-between gap-3">
                    <div>
                      <h1 className="font-serif-editorial text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB]">
                        我的收藏电台
                      </h1>
                      <p className="mt-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                        已收藏 {filteredStations.length} 套频率 · 保存在本地设备
                      </p>
                    </div>
                    {filteredStations.length > 0 && (
                      <button
                        type="button"
                        onClick={() => {
                          const pick =
                            filteredStations[Math.floor(Math.random() * filteredStations.length)];
                          if (pick) player.playStation(pick);
                        }}
                        className="ios-glass-btn-primary flex h-10 shrink-0 items-center gap-1.5 rounded-full px-3.5 text-xs font-semibold text-white whitespace-nowrap transition-transform active:scale-95 dark:text-[#F5F2EB]"
                      >
                        <Shuffle className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>随机听收藏</span>
                      </button>
                    )}
                  </div>

                  {filteredStations.length === 0 ? (
                    <div className="ios-glass-card flex flex-col items-center justify-center rounded-3xl px-6 py-14 text-center">
                      <Heart className="h-8 w-8 text-[#4B5262] dark:text-[#9CA3AF]" />
                      <h2 className="mt-3 text-base font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                        尚未收藏任何电台
                      </h2>
                      <p className="mt-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                        轻点电台右侧心形按钮，即可一键加入常用收听清单
                      </p>
                      <button
                        type="button"
                        onClick={() => handleSelectNav('regions')}
                        className="ios-glass-btn-primary mt-5 flex h-11 items-center gap-2 rounded-2xl px-5 text-xs font-semibold text-white transition-transform active:scale-95 dark:text-[#F5F2EB]"
                      >
                        <span>去发现全球华语电台</span>
                      </button>
                    </div>
                  ) : (
                    <div className="ios-glass-card overflow-hidden rounded-3xl divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                      {filteredStations.map(renderMobileStationRow)}
                    </div>
                  )}

                  {recentStations.length > 0 && (
                    <section aria-label="最近收听">
                      <h2 className="mb-2.5 text-sm font-semibold text-[#374151] dark:text-[#D1D5DB]">
                        最近收听记录
                      </h2>
                      <div className="ios-glass-card overflow-hidden rounded-3xl divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                        {recentStations.map(renderMobileStationRow)}
                      </div>
                    </section>
                  )}
                </>
              )}
            </div>

            {/* ============================================================== */}
            {/* DESKTOP BROADCAST STUDIO LAYOUT (>= md)                        */}
            {/* ============================================================== */}
            <div className="hidden md:block">
              {/* Hero Split Broadcast Stage */}
              <section className="pt-10 pb-12">
                <div className="grid grid-cols-1 items-stretch gap-8 lg:grid-cols-12">
                  {/* Left Column: Current Tuned Station & Analog FM Dial */}
                  <div className="flex flex-col justify-between lg:col-span-6">
                    <div>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                        <span className="font-mono-tuner font-semibold text-[#E13B2B]">
                          {activeStation?.frequency || 'FM 97.4'}
                        </span>
                        <span aria-hidden="true">·</span>
                        <span>{activeStation?.regionLabel || '中国大陆'}</span>
                        <span aria-hidden="true">·</span>
                        <span>{activeStation?.city || '北京'}</span>
                        <span aria-hidden="true">·</span>
                        <span>{activeStation?.genreLabel || '华语流行'}</span>
                      </div>

                      <h1 className="font-serif-editorial mt-3 max-w-2xl text-3xl font-bold tracking-tight text-[#18191C] text-balance dark:text-[#F5F2EB] sm:text-4xl lg:text-[42px] lg:leading-[1.18]">
                        {activeStation?.name || '星海调频 · 全球华语音乐电台'}
                      </h1>

                      <p className="mt-4 max-w-xl text-[15px] leading-relaxed text-[#3F4554] dark:text-[#C4CCD9]">
                        {activeStation?.description ||
                          '汇集中国大陆、港澳台、新马、北美、澳新及欧美精选音乐广播与实时新闻频率，随手调谐跨时区的城市声景。'}
                      </p>

                      {/* Primary & Secondary Actions */}
                      <div className="mt-6 flex flex-wrap items-center gap-3">
                        <button
                          type="button"
                          onClick={() => activeStation && player.playStation(activeStation)}
                          className="ios-glass-btn-primary flex h-11 items-center gap-2.5 rounded-full px-6 text-sm font-semibold text-white whitespace-nowrap shrink-0 transition-transform duration-150 active:scale-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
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
                              className="ios-glass-control flex h-11 items-center gap-2 rounded-full px-4 text-sm font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB]"
                            >
                              <Heart
                                className={`h-4 w-4 ${
                                  player.favorites.includes(activeStation.id)
                                    ? 'fill-[#E13B2B] text-[#E13B2B]'
                                    : 'text-[#3F4554] dark:text-[#C4CCD9]'
                                }`}
                                aria-hidden="true"
                              />
                              <span>
                                {player.favorites.includes(activeStation.id)
                                  ? '已收藏'
                                  : '收藏电台'}
                              </span>
                            </button>

                            <button
                              type="button"
                              onClick={() => setDetailStation(activeStation)}
                              className="ios-glass-control flex h-11 items-center gap-2 rounded-full px-4 text-sm font-medium text-[#374151] whitespace-nowrap shrink-0 transition-transform active:scale-95 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#D1D5DB] dark:hover:text-[#F5F2EB]"
                            >
                              <CalendarClock
                                className="h-4 w-4 text-[#3F4554] dark:text-[#C4CCD9]"
                                aria-hidden="true"
                              />
                              <span>节目单</span>
                            </button>
                          </>
                        )}

                        <button
                          type="button"
                          onClick={toggleTheme}
                          aria-label="切换日间、夜间或跟随系统主题"
                          className="ios-glass-control flex h-11 items-center gap-2 rounded-full px-4 text-sm font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB]"
                        >
                          {themePreference === 'system' ? (
                            <>
                              <Monitor className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                              <span>跟随系统</span>
                            </>
                          ) : themePreference === 'light' ? (
                            <>
                              <Sun className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                              <span>日间模式</span>
                            </>
                          ) : (
                            <>
                              <Moon className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
                              <span>夜间模式</span>
                            </>
                          )}
                        </button>

                        <PWAInstallButton />
                      </div>

                      {/* Real Reconnect / Error Feedback Banner */}
                      {player.sourceMode === 'radio' &&
                        player.isReconnecting &&
                        player.errorMessage && (
                          <div
                            role="status"
                            className="mt-4 flex items-center justify-between gap-3 rounded-2xl border border-[#D97706]/40 bg-[#FEF3C7]/80 px-3.5 py-2.5 text-xs text-[#92400E] backdrop-blur-md dark:bg-[#D97706]/15 dark:text-[#FCD34D]"
                          >
                            <div className="flex items-center gap-2">
                              <Loader2
                                className="h-4 w-4 shrink-0 animate-spin"
                                aria-hidden="true"
                              />
                              <span>
                                {player.errorMessage}（剩余 {player.reconnectSecondsLeft}{' '}
                                秒自动重连窗口）
                              </span>
                            </div>
                            <button
                              type="button"
                              onClick={player.playNext}
                              className="shrink-0 font-medium underline underline-offset-2"
                            >
                              切换下一台
                            </button>
                          </div>
                        )}

                      {player.sourceMode === 'radio' &&
                        !player.isReconnecting &&
                        player.status === 'error' &&
                        player.errorMessage && (
                          <div
                            role="status"
                            className="mt-4 flex items-center justify-between gap-3 rounded-2xl border border-[#DC2626]/40 bg-[#DC2626]/10 px-3.5 py-2.5 text-xs text-[#B91C1C] backdrop-blur-md dark:text-[#FCA5A5]"
                          >
                            <div className="flex items-center gap-2">
                              <AlertCircle
                                className="h-4 w-4 shrink-0 text-[#DC2626] dark:text-[#F87171]"
                                aria-hidden="true"
                              />
                              <span>{player.errorMessage}</span>
                            </div>
                            <div className="flex items-center gap-3 shrink-0">
                              <button
                                type="button"
                                onClick={() => activeStation && player.playStation(activeStation)}
                                className="font-medium underline underline-offset-2"
                              >
                                重试本台
                              </button>
                              <button
                                type="button"
                                onClick={player.playNext}
                                className="font-medium underline underline-offset-2"
                              >
                                切换下一台
                              </button>
                            </div>
                          </div>
                        )}
                    </div>

                    {/* Spectrum + Interactive FM Tuner Dial */}
                    <div className="mt-8 space-y-5">
                      <div className="flex items-center justify-between">
                        <div className="text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                          当前栏目 ·{' '}
                          <span className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                            {activeStation?.currentProgram || '全天候华语音乐精选'}
                          </span>
                        </div>
                        <SpectrumVisualizer
                          status={player.sourceMode === 'radio' ? player.status : 'idle'}
                          bars={14}
                        />
                      </div>

                      <FmDialScale
                        stations={desktopDialStations}
                        activeStation={activeStation}
                        onSelectStation={player.playStation}
                      />
                    </div>
                  </div>

                  {/* Right Column: Editorial Photography Frame */}
                  <div className="lg:col-span-6">
                    <div className="relative h-96 overflow-hidden rounded-[28px] border border-white/75 bg-[#14161A] shadow-[0_24px_60px_-20px_rgba(15,23,42,0.28)] dark:border-white/15 dark:shadow-[0_26px_64px_-18px_rgba(0,0,0,0.85)] lg:h-full lg:min-h-[430px]">
                      {!heroImgFailed ? (
                        <img
                          key={heroImageUrl}
                          src={heroImageUrl}
                          alt={
                            activeStation
                              ? `${activeStation.city}广播印象 — ${activeStation.name}`
                              : '全球华语深夜音乐广播演播室'
                          }
                          referrerPolicy="no-referrer"
                          onError={() => setHeroImgFailed(true)}
                          className="h-full w-full object-cover transition-opacity duration-300"
                        />
                      ) : (
                        <div className="flex h-full w-full items-center justify-center bg-gradient-to-br from-[#1B1D23] to-[#0D0F12]">
                          <Radio className="h-12 w-12 text-[#E13B2B]/70" aria-hidden="true" />
                        </div>
                      )}

                      <div
                        aria-hidden="true"
                        className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/85 via-black/25 to-transparent"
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
                          aria-label="随机切换全球华语电台"
                          className="flex h-10 items-center gap-1.5 rounded-full border border-white/30 bg-white/15 px-4 text-xs font-medium text-[#F5F2EB] whitespace-nowrap shrink-0 backdrop-blur-xl transition-colors hover:bg-white/25 focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                        >
                          <Shuffle className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>换个城市听</span>
                        </button>
                      </div>
                    </div>
                  </div>
                </div>

                {/* Full-width 4-Column Broadcast Index Strip */}
                <div className="ios-glass-card mt-10 grid grid-cols-4 divide-x divide-black/[0.08] rounded-2xl dark:divide-white/[0.1]">
                  <div className="px-5 py-4">
                    <div className="text-xs text-[#3F4554] dark:text-[#C4CCD9]">收录可用频段</div>
                    <div className="font-mono-tuner mt-1 text-xl font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                      {stations.length}{' '}
                      <span className="text-xs font-normal text-[#3F4554] dark:text-[#C4CCD9]">
                        套频率
                      </span>
                    </div>
                  </div>
                  <div className="px-5 py-4">
                    <div className="text-xs text-[#3F4554] dark:text-[#C4CCD9]">覆盖全球声景</div>
                    <div className="mt-1 text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      中港澳台 · 新马 · 欧美 · 北美
                    </div>
                  </div>
                  <div className="px-5 py-4">
                    <div className="text-xs text-[#3F4554] dark:text-[#C4CCD9]">主推音乐与资讯</div>
                    <div className="mt-1 text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      流行 · 粤语 · 民谣 · 国风 · 新闻
                    </div>
                  </div>
                  <div className="px-5 py-4">
                    <div className="text-xs text-[#3F4554] dark:text-[#C4CCD9]">私人云端曲库</div>
                    <button
                      type="button"
                      onClick={() => handleSelectNav('library')}
                      className="mt-1 inline-flex items-center gap-1.5 text-sm font-medium text-[#18191C] underline decoration-[#E13B2B] underline-offset-4 hover:text-[#E13B2B] dark:text-[#F5F2EB] dark:hover:text-white"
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
                    <h2 className="text-sm font-semibold text-[#374151] dark:text-[#D1D5DB]">
                      最近收听电台
                    </h2>
                  </div>
                  <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
                    {recentStations.map((s) => {
                      const isCurrent =
                        player.sourceMode === 'radio' && activeStation?.id === s.id;
                      const isLive = isCurrent && player.status === 'playing';
                      return (
                        <button
                          key={s.id}
                          type="button"
                          onClick={() => player.playStation(s)}
                          className={`flex items-center justify-between gap-3 rounded-2xl px-4 py-3 text-left transition-transform active:scale-[0.99] focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                            isCurrent ? 'ios-glass-card-active' : 'ios-glass-card'
                          }`}
                        >
                          <div className="min-w-0">
                            <div className="flex items-center gap-1.5 text-[11px] text-[#3F4554] dark:text-[#C4CCD9]">
                              <span className="font-mono-tuner text-[#E13B2B]">{s.frequency}</span>
                              <span aria-hidden="true">·</span>
                              <span className="truncate">{s.city}</span>
                            </div>
                            <div className="mt-0.5 truncate text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                              {s.name}
                            </div>
                          </div>
                          <span className="ios-glass-control flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#18191C] dark:text-[#F5F2EB]">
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

              {/* Featured Regional Showcase Cards (kept mounted so region filtering never jumps page) */}
              {activeNav !== 'favorites' && (
                <section className="pb-12" aria-label="城市频率精选">
                  <div className="mb-5 flex items-baseline justify-between">
                    <div>
                      <h2 className="font-serif-editorial text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB]">
                        城市频率精选
                      </h2>
                      <p className="mt-1 text-sm text-[#3F4554] dark:text-[#C4CCD9]">
                        跨越京沪穗港台的标志性音乐广播电台
                      </p>
                    </div>
                  </div>

                  <div className="grid grid-cols-2 gap-5 lg:grid-cols-5">
                    {featuredStations.map((station) => {
                      const isCurrent =
                        player.sourceMode === 'radio' && activeStation?.id === station.id;
                      const isLive = isCurrent && player.status === 'playing';
                      return (
                        <article
                          key={station.id}
                          className={`group flex flex-col overflow-hidden rounded-2xl transition-transform ${
                            isCurrent ? 'ios-glass-card-active' : 'ios-glass-card'
                          }`}
                        >
                          <button
                            type="button"
                            onClick={() => player.playStation(station)}
                            aria-label={`收听 ${station.name}`}
                            className="relative aspect-[4/3] w-full overflow-hidden text-left focus-visible:outline-2 focus-visible:outline-[#E13B2B]"
                          >
                            <StationArtwork station={station} className="h-full w-full" />
                            <div className="absolute right-3 bottom-3 flex h-9 w-9 items-center justify-center rounded-full border border-white/30 bg-black/50 text-[#F5F2EB] backdrop-blur-md transition-transform duration-150 group-hover:scale-105 group-hover:bg-[#E13B2B]">
                              {isLive ? (
                                <Pause className="h-4 w-4" aria-hidden="true" />
                              ) : (
                                <Play className="h-4 w-4 translate-x-0.5" aria-hidden="true" />
                              )}
                            </div>
                          </button>

                          <div className="flex flex-1 flex-col justify-between p-4">
                            <div>
                              <div className="flex items-center gap-1.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                                <span className="font-mono-tuner font-medium text-[#18191C] dark:text-[#F5F2EB]">
                                  {station.frequency}
                                </span>
                                <span aria-hidden="true">·</span>
                                <span>{station.city}</span>
                                <span aria-hidden="true">·</span>
                                <span>{station.genreLabel}</span>
                              </div>
                              <h3 className="font-serif-editorial mt-1.5 line-clamp-1 text-base font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                                {station.name.split('·')[0].trim()}
                              </h3>
                              <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-[#3F4554] dark:text-[#C4CCD9]">
                                {station.currentProgram}
                              </p>
                            </div>

                            <div className="mt-3 flex items-center justify-between border-t border-black/[0.08] pt-2.5 text-xs dark:border-white/[0.08]">
                              <button
                                type="button"
                                onClick={() => setDetailStation(station)}
                                className="text-[#3F4554] hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]"
                              >
                                查看节目单
                              </button>
                              <button
                                type="button"
                                onClick={() => player.toggleFavorite(station.id)}
                                aria-label={
                                  player.favorites.includes(station.id) ? '取消收藏' : '收藏'
                                }
                                className="text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]"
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
              <section
                ref={directoryRef}
                className="scroll-mt-20 pt-2 pb-14"
                aria-label="全球华语广播与新闻目录"
              >
                <div className="flex flex-col gap-5 border-t border-black/[0.08] pt-8 dark:border-white/[0.08]">
                  <div className="flex flex-col justify-between gap-4 md:flex-row md:items-end">
                    <div>
                      <h2 className="font-serif-editorial text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB]">
                        {activeNav === 'favorites'
                          ? '我的收藏电台'
                          : `全球华语广播目录${regionFilter !== 'all' ? ` · ${activeRegionLabel}` : ''}`}
                      </h2>
                      <p className="mt-1 text-sm text-[#3F4554] dark:text-[#C4CCD9]">
                        {activeNav === 'favorites'
                          ? '已收藏的电台保存在本地浏览器，随时一键直达收听'
                          : `当前匹配 ${filteredStations.length} 套频率 · 按地区频段或音乐流派筛选实时广播`}
                      </p>
                    </div>

                    {/* Search Input & Custom Source Button */}
                    <div className="flex w-full flex-wrap items-center gap-2.5 md:w-auto">
                      <div className="relative w-full md:w-72">
                        <Search
                          className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#3F4554] dark:text-[#C4CCD9]"
                          aria-hidden="true"
                        />
                        <input
                          type="search"
                          value={searchQuery}
                          onChange={(e) => setSearchQuery(e.target.value)}
                          placeholder="搜索电台名称、城市、新闻或 FM 频率…"
                          aria-label="搜索电台名称、城市或频率"
                          className="ios-glass-control h-10 w-full rounded-full pr-9 pl-10 text-sm text-[#18191C] placeholder-[#4B5262] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#9CA3AF]"
                        />
                        {searchQuery && (
                          <button
                            type="button"
                            onClick={() => setSearchQuery('')}
                            aria-label="清空搜索"
                            className="absolute top-1/2 right-2.5 -translate-y-1/2 rounded-full p-1 text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]"
                          >
                            <X className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                      <button
                        type="button"
                        onClick={() => {
                          if (regionFilter !== 'custom') {
                            setRegionFilter('custom');
                            setCustomManagerOpen(true);
                          } else {
                            setCustomManagerOpen((prev) => !prev);
                          }
                        }}
                        className="ios-glass-control flex h-10 items-center gap-1.5 rounded-full px-4 text-xs font-semibold text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
                      >
                        <Plus className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                        <span>添加自定义源</span>
                      </button>
                    </div>
                  </div>

                  {/* Region Filter Tabs */}
                  <div ref={regionSectionRef} className="flex flex-wrap items-center gap-2">
                    <span className="mr-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                      地区频段
                    </span>
                    <div className="ios-glass-inset flex flex-wrap items-center gap-1 rounded-2xl p-1">
                      {REGION_FILTERS.map((region) => {
                        const active = regionFilter === region.id;
                        return (
                          <button
                            key={region.id}
                            type="button"
                            onClick={() => handleDesktopRegionSelect(region.id)}
                            className={`rounded-xl px-3 py-1.5 text-xs font-medium whitespace-nowrap shrink-0 transition-all focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                              active
                                ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                                : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]'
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
                    <span className="mr-1 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                      音乐流派
                    </span>
                    <div className="ios-glass-inset flex flex-wrap items-center gap-1 rounded-2xl p-1">
                      {GENRE_FILTERS.map((genre) => {
                        const active = genreFilter === genre.id;
                        return (
                          <button
                            key={genre.id}
                            type="button"
                            onClick={() => applyGenreSelection(genre.id)}
                            className={`rounded-xl px-3 py-1.5 text-xs font-medium whitespace-nowrap shrink-0 transition-all focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                              active
                                ? 'ios-glass-control font-semibold text-[#18191C] dark:bg-white/20 dark:text-[#F5F2EB]'
                                : 'text-[#3F4554] hover:text-[#18191C] dark:text-[#C4CCD9] dark:hover:text-[#F5F2EB]'
                            }`}
                          >
                            {genre.label}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                </div>

                {renderCustomStationPanel(false)}

                {/* Station Directory List */}
                <div className="ios-glass-card mt-6 overflow-hidden rounded-3xl">
                  {isLoadingStations && stations.length === 0 ? (
                    <div className="divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                      {Array.from({ length: 6 }).map((_, idx) => (
                        <div key={idx} className="flex items-center justify-between px-5 py-4">
                          <div className="flex items-center gap-4">
                            <div className="h-10 w-10 animate-pulse rounded-lg bg-black/10 dark:bg-white/10" />
                            <div className="space-y-2">
                              <div className="h-4 w-48 animate-pulse rounded bg-black/10 dark:bg-white/10" />
                              <div className="h-3 w-32 animate-pulse rounded bg-black/5 dark:bg-white/5" />
                            </div>
                          </div>
                          <div className="h-4 w-20 animate-pulse rounded bg-black/10 dark:bg-white/10" />
                        </div>
                      ))}
                    </div>
                  ) : filteredStations.length === 0 ? (
                    <div className="flex flex-col items-center justify-center px-6 py-16 text-center">
                      <Radio
                        className="h-8 w-8 text-[#4B5262] dark:text-[#9CA3AF]"
                        aria-hidden="true"
                      />
                      <h3 className="mt-3 text-base font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                        {activeNav === 'favorites'
                          ? '尚未收藏任何电台'
                          : regionFilter === 'custom'
                            ? '尚未添加任何自定义电台源'
                            : '没有找到符合条件的电台'}
                      </h3>
                      <p className="mt-1 max-w-sm text-sm text-[#3F4554] dark:text-[#C4CCD9]">
                        {activeNav === 'favorites'
                          ? '点击任意电台右侧的心形按钮，即可将其收入您的个人收听清单。'
                          : regionFilter === 'custom'
                            ? '请在上方表单填写自定义电台名称与直播流地址，添加后即可随时收听与删除。'
                            : '可以尝试切换地区频段、放宽流派筛选，或清空搜索关键词。'}
                      </p>
                      <button
                        type="button"
                        onClick={resetFilters}
                        className="ios-glass-control mt-5 flex h-10 items-center gap-2 rounded-full px-4 text-xs font-medium text-[#18191C] dark:text-[#F5F2EB]"
                      >
                        <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>浏览全部电台</span>
                      </button>
                    </div>
                  ) : (
                    <div className="divide-y divide-black/[0.11] dark:divide-white/[0.13]">
                      {filteredStations.map((station) => {
                        const isCurrent =
                          player.sourceMode === 'radio' && activeStation?.id === station.id;
                        const isLive = isCurrent && player.status === 'playing';
                        const isBuffering = isCurrent && player.status === 'connecting';
                        const isFav = player.favorites.includes(station.id);

                        return (
                          <div
                            key={station.id}
                            className={`flex items-center justify-between gap-4 px-6 py-3.5 transition-colors ${
                              isCurrent
                                ? 'bg-[#E13B2B]/[0.07] dark:bg-[#E13B2B]/[0.12]'
                                : 'hover:bg-black/[0.025] dark:hover:bg-white/[0.03]'
                            }`}
                          >
                            <div className="flex min-w-0 flex-1 items-center gap-5">
                              <button
                                type="button"
                                onClick={() => player.playStation(station)}
                                aria-label={
                                  isLive ? `暂停 ${station.name}` : `播放 ${station.name}`
                                }
                                className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full transition-transform active:scale-90 focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                                  isCurrent
                                    ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                                    : 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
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

                              <div className="w-24 shrink-0">
                                <span
                                  className={`font-mono-tuner text-xs font-medium ${
                                    isCurrent
                                      ? 'text-[#E13B2B]'
                                      : 'text-[#374151] dark:text-[#D1D5DB]'
                                  }`}
                                >
                                  {station.frequency}
                                </span>
                              </div>

                              <div className="min-w-0 flex-1">
                                <button
                                  type="button"
                                  onClick={() => player.playStation(station)}
                                  className="truncate text-left text-sm font-semibold text-[#18191C] hover:underline focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB]"
                                >
                                  {station.name}
                                </button>

                                <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-[#3F4554] dark:text-[#C4CCD9]">
                                  <span>{station.regionLabel}</span>
                                  <span aria-hidden="true">·</span>
                                  <span>{station.city}</span>
                                  <span aria-hidden="true">·</span>
                                  <span>{station.genreLabel}</span>
                                  <span aria-hidden="true">·</span>
                                  <span className="truncate">{station.currentProgram}</span>
                                </div>
                              </div>
                            </div>

                            <div className="flex items-center gap-4 shrink-0">
                              <span className="font-mono-tuner hidden lg:inline text-xs text-[#4B5262] dark:text-[#9CA3AF]">
                                {station.codec} · {station.bitrate} kbps
                              </span>

                              <button
                                type="button"
                                onClick={() => setDetailStation(station)}
                                aria-label={`查看 ${station.name} 节目单`}
                                className="flex h-10 items-center gap-1.5 rounded-full px-3 text-xs text-[#3F4554] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#C4CCD9] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
                              >
                                <CalendarClock className="h-4 w-4" aria-hidden="true" />
                                <span>节目单</span>
                              </button>

                              <button
                                type="button"
                                onClick={() => player.toggleFavorite(station.id)}
                                aria-label={
                                  isFav ? `取消收藏 ${station.name}` : `收藏 ${station.name}`
                                }
                                className="flex h-10 w-10 items-center justify-center rounded-full text-[#3F4554] transition-colors hover:bg-black/5 hover:text-[#18191C] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#C4CCD9] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
                              >
                                <Heart
                                  className={`h-4 w-4 ${
                                    isFav ? 'fill-[#E13B2B] text-[#E13B2B]' : ''
                                  }`}
                                />
                              </button>

                              {station.isCustom && (
                                <button
                                  type="button"
                                  onClick={() => handleDeleteCustomStation(station)}
                                  aria-label={`删除自定义电台 ${station.name}`}
                                  title="删除此自定义电台"
                                  className="flex h-10 w-10 items-center justify-center rounded-full text-[#DC2626] transition-colors hover:bg-[#DC2626]/10 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F87171]"
                                >
                                  <Trash2 className="h-4 w-4" aria-hidden="true" />
                                </button>
                              )}
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              </section>
            </div>
          </>
        )}

        {/* Quiet Editorial Footer (Desktop) */}
        <footer className="hidden border-t border-black/[0.08] py-8 text-xs text-[#4B5262] dark:border-white/[0.08] dark:text-[#9CA3AF] md:block">
          <div className="flex items-center justify-between gap-4">
            <p>星海调频 · 全球华语音乐广播与个人 WebDAV 曲库收听平台</p>
            <div className="flex flex-wrap items-center gap-5">
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('mainland')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                中国大陆
              </button>
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('hongkong')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                港澳
              </button>
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('taiwan')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                台湾
              </button>
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('news')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                新闻时事
              </button>
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('southeast_asia')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                新马华语
              </button>
              <button
                type="button"
                onClick={() => handleDesktopRegionSelect('europe_americas')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                欧美
              </button>
              <button
                type="button"
                onClick={() => handleSelectNav('tv')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
              >
                华语电视
              </button>
              <button
                type="button"
                onClick={() => handleSelectNav('library')}
                className="hover:text-[#18191C] dark:hover:text-[#D1D5DB]"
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
        subscribeProgress={player.subscribeProgress}
        getProgressSnapshot={player.getProgressSnapshot}
        status={player.status}
        errorMessage={player.errorMessage}
        isReconnecting={player.isReconnecting}
        reconnectAttempt={player.reconnectAttempt}
        reconnectSecondsLeft={player.reconnectSecondsLeft}
        volume={player.volume}
        isMuted={player.isMuted}
        isFavorite={activeStation ? player.favorites.includes(activeStation.id) : false}
        sleepSecondsLeft={player.sleepSecondsLeft}
        channelMode={player.channelMode}
        airplayAvailable={player.airplayAvailable}
        airplayActive={player.airplayActive}
        activeNav={activeNav}
        onSelectNav={handleSelectNav}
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
        onOpenNowPlaying={() => setNowPlayingOpen(true)}
        onOpenAirPlay={player.openAirPlayPicker}
      />

      <NowPlayingSheet
        isOpen={nowPlayingOpen}
        sourceMode={player.sourceMode}
        station={activeStation}
        stations={stations}
        track={player.currentTrack}
        subscribeProgress={player.subscribeProgress}
        getProgressSnapshot={player.getProgressSnapshot}
        status={player.status}
        errorMessage={player.errorMessage}
        isReconnecting={player.isReconnecting}
        reconnectAttempt={player.reconnectAttempt}
        reconnectSecondsLeft={player.reconnectSecondsLeft}
        volume={player.volume}
        isMuted={player.isMuted}
        isFavorite={activeStation ? player.favorites.includes(activeStation.id) : false}
        sleepSecondsLeft={player.sleepSecondsLeft}
        audioSettings={player.audioSettings}
        channelMode={player.channelMode}
        directReason={player.directReason}
        activeStreamQuality={player.activeStreamQuality}
        airplayAvailable={player.airplayAvailable}
        airplayActive={player.airplayActive}
        onEqPresetChange={player.setEqPreset}
        onBoostDbChange={player.setBoostDb}
        onPreferHighQualityChange={player.setPreferHighQuality}
        onSmartIosRoutingChange={player.setSmartIosRouting}
        onClose={() => setNowPlayingOpen(false)}
        onTogglePlayPause={player.togglePlayPause}
        onPrev={player.playPrev}
        onNext={player.playNext}
        onRandom={player.playRandom}
        onSelectStation={player.playStation}
        onSeekTrack={player.seekTrack}
        onVolumeChange={player.setVolume}
        onToggleMute={player.toggleMute}
        onToggleFavorite={player.toggleFavorite}
        onSetSleepTimer={player.setSleepTimer}
        onOpenDetail={() => activeStation && setDetailStation(activeStation)}
        onOpenAirPlay={player.openAirPlayPicker}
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
        onDeleteCustom={handleDeleteCustomStation}
      />

      <PlaybackSettingsModal
        isOpen={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        volume={player.volume}
        isMuted={player.isMuted}
        channelMode={player.channelMode}
        onVolumeChange={player.setVolume}
        onToggleMute={player.toggleMute}
        audioSettings={player.audioSettings}
        onEqPresetChange={player.setEqPreset}
        onBoostDbChange={player.setBoostDb}
        onPreferHighQualityChange={player.setPreferHighQuality}
        onSmartIosRoutingChange={player.setSmartIosRouting}
        streamRouting={player.streamRouting}
        serverCnProxyOrigin={serverRoutingConfig?.cnProxyOrigin || null}
        effectiveCnProxyOrigin={player.effectiveCnProxyOrigin}
        onUpdateStreamRouting={player.updateStreamRouting}
        sleepSecondsLeft={player.sleepSecondsLeft}
        onSetSleepTimer={player.setSleepTimer}
        themePreference={themePreference}
        isDark={isDark}
        onSetTheme={setTheme}
        ecoGlass={ecoGlass}
        onSetEcoGlass={setEcoGlass}
      />
    </div>
  );
}
