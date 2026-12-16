import { useDeferredValue, useMemo, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ChevronRight,
  Disc3,
  Eye,
  EyeOff,
  Folder,
  Loader2,
  Pause,
  Play,
  RefreshCw,
  Search,
  Shuffle,
  Unplug,
  X,
} from 'lucide-react';
import type { PlaybackStatus } from '../types/radio.ts';
import type { WebDavConnectionInfo, WebDavEntry, WebDavTrack } from '../types/webdav.ts';

interface PersonalLibrarySectionProps {
  session: WebDavConnectionInfo | null;
  currentPath: string;
  entries: WebDavEntry[];
  isLoading: boolean;
  error: string | null;
  activeTrack: WebDavTrack | null;
  playbackStatus: PlaybackStatus;
  isWebDavPlaying: boolean;
  onConnect: (payload: {
    serverUrl: string;
    basePath: string;
    username: string;
    password: string;
  }) => Promise<void>;
  onNavigateFolder: (path: string) => Promise<void>;
  onRefresh: () => Promise<void>;
  onDisconnect: () => Promise<void>;
  onPlayTrack: (track: WebDavTrack, queue: WebDavTrack[]) => void;
}

const PRESET_PROVIDERS = [
  {
    id: 'alist',
    label: 'Alist / OpenList',
    serverUrl: 'https://your-alist-domain.com/dav',
    basePath: '/音乐',
  },
  {
    id: 'jianguoyun',
    label: '坚果云',
    serverUrl: 'https://dav.jianguoyun.com/dav/',
    basePath: '/我的音乐',
  },
  {
    id: 'nas',
    label: '群晖 / Nextcloud',
    serverUrl: 'https://nas.example.com:5006',
    basePath: '/music',
  },
];

function formatFileSize(bytes: number): string {
  if (!bytes || bytes <= 0) return '';
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function PersonalLibrarySection({
  session,
  currentPath,
  entries,
  isLoading,
  error,
  activeTrack,
  playbackStatus,
  isWebDavPlaying,
  onConnect,
  onNavigateFolder,
  onRefresh,
  onDisconnect,
  onPlayTrack,
}: PersonalLibrarySectionProps) {
  const [serverUrl, setServerUrl] = useState('');
  const [basePath, setBasePath] = useState('/');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const deferredSearch = useDeferredValue(searchQuery);

  const folders = useMemo(
    () => entries.filter((e): e is Extract<WebDavEntry, { type: 'folder' }> => e.type === 'folder'),
    [entries]
  );

  const tracks = useMemo(
    () => entries.filter((e): e is WebDavTrack => e.type === 'track'),
    [entries]
  );

  const filteredFolders = useMemo(() => {
    const q = deferredSearch.trim().toLowerCase();
    if (!q) return folders;
    return folders.filter((f) => f.name.toLowerCase().includes(q));
  }, [folders, deferredSearch]);

  const filteredTracks = useMemo(() => {
    const q = deferredSearch.trim().toLowerCase();
    if (!q) return tracks;
    return tracks.filter((t) =>
      `${t.title} ${t.artist} ${t.name} ${t.extension}`.toLowerCase().includes(q)
    );
  }, [tracks, deferredSearch]);

  const breadcrumbs = useMemo(() => {
    if (currentPath === '/' || !currentPath) return [];
    const parts = currentPath.split('/').filter(Boolean);
    return parts.map((name, idx) => ({
      name,
      path: '/' + parts.slice(0, idx + 1).join('/'),
    }));
  }, [currentPath]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    await onConnect({
      serverUrl: serverUrl.trim(),
      basePath: basePath.trim() || '/',
      username: username.trim(),
      password,
    });
  };

  const applyPreset = (preset: (typeof PRESET_PROVIDERS)[number]) => {
    setServerUrl(preset.serverUrl);
    setBasePath(preset.basePath);
  };

  const handlePlayAll = () => {
    if (filteredTracks.length === 0) return;
    onPlayTrack(filteredTracks[0], filteredTracks);
  };

  const handleShufflePlay = () => {
    if (filteredTracks.length === 0) return;
    const shuffled = [...filteredTracks].sort(() => Math.random() - 0.5);
    onPlayTrack(shuffled[0], shuffled);
  };

  const parentPath = useMemo(() => {
    if (breadcrumbs.length <= 1) return '/';
    return breadcrumbs[breadcrumbs.length - 2].path;
  }, [breadcrumbs]);

  if (!session) {
    return (
      <section className="py-4 md:py-8" aria-label="个人 WebDAV 曲库">
        <div className="flex flex-col justify-between gap-4 border-b border-black/10 pb-5 dark:border-white/10 md:flex-row md:items-end">
          <h1 className="font-serif-editorial text-2xl font-bold tracking-tight text-[#18191C] dark:text-[#F5F2EB] md:text-3xl">
            个人曲库
          </h1>

          <div className="no-scrollbar flex flex-nowrap items-center gap-2 overflow-x-auto pb-0.5 sm:flex-wrap">
            {PRESET_PROVIDERS.map((preset) => {
              const isSelected = serverUrl.trim() === preset.serverUrl;
              return (
                <button
                  key={preset.id}
                  type="button"
                  onClick={() => applyPreset(preset)}
                  className={`min-h-10 rounded-full px-3.5 py-2 text-xs font-medium whitespace-nowrap shrink-0 transition-transform active:scale-95 focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                    isSelected
                      ? 'ios-glass-btn-primary text-white dark:text-[#F5F2EB]'
                      : 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                  }`}
                >
                  {preset.label}
                </button>
              );
            })}
          </div>
        </div>

        <form
          onSubmit={handleSubmit}
          className="ios-glass-card mt-6 rounded-[28px] p-5 sm:p-7"
        >
          <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
            <div className="md:col-span-8">
              <label
                htmlFor="webdav-url"
                className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
              >
                WebDAV 地址
              </label>
              <input
                id="webdav-url"
                type="url"
                inputMode="url"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                required
                value={serverUrl}
                onChange={(e) => setServerUrl(e.target.value)}
                placeholder="https://dav.example.com/dav"
                className="ios-glass-inset mt-1.5 h-11 w-full rounded-2xl px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#6B7280]"
              />
            </div>

            <div className="md:col-span-4">
              <label
                htmlFor="webdav-path"
                className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
              >
                根目录路径
              </label>
              <input
                id="webdav-path"
                type="text"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                value={basePath}
                onChange={(e) => setBasePath(e.target.value)}
                placeholder="/"
                className="ios-glass-inset mt-1.5 h-11 w-full rounded-2xl px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#6B7280]"
              />
            </div>
          </div>

          <div className="mt-4 grid grid-cols-1 items-end gap-4 md:grid-cols-12">
            <div className="md:col-span-4">
              <label
                htmlFor="webdav-user"
                className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
              >
                用户名
              </label>
              <input
                id="webdav-user"
                type="text"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="账号"
                className="ios-glass-inset mt-1.5 h-11 w-full rounded-2xl px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#6B7280]"
              />
            </div>

            <div className="md:col-span-5">
              <label
                htmlFor="webdav-pass"
                className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
              >
                密码
              </label>
              <div className="relative mt-1.5">
                <input
                  id="webdav-pass"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="访问密码或应用密码"
                  className="ios-glass-inset h-11 w-full rounded-2xl pr-11 pl-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#6B7280]"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? '隐藏密码' : '显示密码'}
                  className="absolute top-1/2 right-1.5 flex h-9 w-9 -translate-y-1/2 items-center justify-center rounded-full text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>

            <div className="md:col-span-3">
              <button
                type="submit"
                disabled={isLoading}
                className="ios-glass-btn-primary flex h-11 w-full items-center justify-center gap-2 rounded-2xl px-5 text-sm font-semibold text-white whitespace-nowrap transition-transform active:scale-[0.98] disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
              >
                {isLoading ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                    <span>连接中…</span>
                  </>
                ) : (
                  <span>连接曲库</span>
                )}
              </button>
            </div>
          </div>

          {error && (
            <div
              role="alert"
              className="mt-4 flex items-start gap-2.5 rounded-2xl border border-[#DC2626]/40 bg-[#DC2626]/10 px-3.5 py-3 text-xs text-[#B91C1C] dark:text-[#FCA5A5]"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-[#DC2626] dark:text-[#F87171]" />
              <span>{error}</span>
            </div>
          )}
        </form>
      </section>
    );
  }

  return (
    <section className="py-4 md:py-8" aria-label="个人 WebDAV 曲库">
      {/* Connected Header */}
      <div className="flex flex-col justify-between gap-4 border-b border-black/10 pb-5 dark:border-white/10 md:flex-row md:items-end">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
            <span className="font-mono-tuner truncate text-[#374151] dark:text-[#D1D5DB]">
              {session.serverOrigin}
            </span>
            {session.username && (
              <>
                <span aria-hidden="true">·</span>
                <span>{session.username}</span>
              </>
            )}
            <span aria-hidden="true">·</span>
            <span className="font-mono-tuner tabular-nums">
              {folders.length} 目录 · {tracks.length} 曲目
            </span>
          </div>
          <h1 className="font-serif-editorial mt-1.5 text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB] md:text-3xl">
            个人曲库
          </h1>
        </div>

        <div className="flex flex-wrap items-center gap-2.5 shrink-0">
          <button
            type="button"
            onClick={onRefresh}
            disabled={isLoading}
            className="ios-glass-control flex h-10 items-center gap-2 rounded-full px-4 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 dark:text-[#F5F2EB]"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isLoading ? 'animate-spin' : ''}`} />
            <span>刷新</span>
          </button>

          <button
            type="button"
            onClick={onDisconnect}
            className="ios-glass-control flex h-10 items-center gap-2 rounded-full px-4 text-xs font-medium text-[#374151] whitespace-nowrap shrink-0 transition-transform active:scale-95 hover:text-[#18191C] dark:text-[#D1D5DB] dark:hover:text-[#F5F2EB]"
          >
            <Unplug className="h-3.5 w-3.5" />
            <span>断开</span>
          </button>
        </div>
      </div>

      {/* Breadcrumbs + Action Toolbar */}
      <div className="mt-5 flex flex-col justify-between gap-3.5 md:flex-row md:items-center md:gap-4">
        <div className="no-scrollbar -mx-4 flex flex-nowrap items-center gap-1.5 overflow-x-auto px-4 pb-0.5 text-sm sm:mx-0 sm:flex-wrap sm:px-0">
          {currentPath !== '/' && (
            <button
              type="button"
              onClick={() => onNavigateFolder(parentPath)}
              className="ios-glass-control mr-1 flex h-10 shrink-0 items-center gap-1 rounded-full px-3 text-xs text-[#18191C] whitespace-nowrap transition-transform active:scale-95 dark:text-[#F5F2EB] sm:h-9"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              <span>上一级</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => onNavigateFolder('/')}
            className={`min-h-9 shrink-0 rounded-full px-3 py-1.5 text-xs font-medium whitespace-nowrap transition-colors ${
              currentPath === '/'
                ? 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
            }`}
          >
            根目录
          </button>

          {breadcrumbs.map((crumb, idx) => {
            const isLast = idx === breadcrumbs.length - 1;
            return (
              <div key={crumb.path} className="flex shrink-0 items-center gap-1">
                <ChevronRight
                  className="h-3.5 w-3.5 shrink-0 text-[#717784] dark:text-[#6B7280]"
                  aria-hidden="true"
                />
                <button
                  type="button"
                  onClick={() => onNavigateFolder(crumb.path)}
                  className={`min-h-9 rounded-full px-3 py-1.5 text-xs font-medium whitespace-nowrap transition-colors ${
                    isLast
                      ? 'ios-glass-control text-[#18191C] dark:text-[#F5F2EB]'
                      : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
                  }`}
                >
                  {crumb.name}
                </button>
              </div>
            );
          })}
        </div>

        <div className="flex flex-col gap-2.5 sm:flex-row sm:flex-wrap sm:items-center sm:gap-3">
          {filteredTracks.length > 0 && (
            <div className="grid grid-cols-2 gap-2.5 sm:flex sm:items-center">
              <button
                type="button"
                onClick={handlePlayAll}
                className="ios-glass-btn-primary flex h-11 items-center justify-center gap-2 rounded-full px-4 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-[0.98] dark:text-[#F5F2EB] sm:h-10"
              >
                <Play className="h-3.5 w-3.5" />
                <span className="tabular-nums">播放全部 ({filteredTracks.length})</span>
              </button>
              <button
                type="button"
                onClick={handleShufflePlay}
                className="ios-glass-control flex h-11 items-center justify-center gap-1.5 rounded-full px-4 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-[0.98] dark:text-[#F5F2EB] sm:h-10"
              >
                <Shuffle className="h-3.5 w-3.5" />
                <span>随机播放</span>
              </button>
            </div>
          )}

          <div className="relative w-full sm:w-64">
            <Search
              className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#5A606D] dark:text-[#9CA3AF] sm:left-3 sm:h-3.5 sm:w-3.5"
              aria-hidden="true"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="筛选目录或曲目…"
              aria-label="筛选个人曲库"
              className="ios-glass-control h-11 w-full rounded-full pr-9 pl-10 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:text-[#F5F2EB] dark:placeholder-[#6B7280] sm:h-10 sm:pl-9 sm:text-xs"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                aria-label="清空筛选"
                className="absolute top-1/2 right-1.5 flex h-9 w-9 -translate-y-1/2 items-center justify-center rounded-full text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
        </div>
      </div>

      {error && (
        <div
          role="alert"
          className="mt-4 flex items-center gap-2.5 rounded-2xl border border-[#DC2626]/40 bg-[#DC2626]/12 px-4 py-3 text-xs text-[#B91C1C] dark:text-[#FCA5A5]"
        >
          <AlertCircle className="h-4 w-4 shrink-0 text-[#DC2626] dark:text-[#F87171]" />
          <span>{error}</span>
        </div>
      )}

      {/* Directory Listing */}
      <div className="ios-glass-card mt-5 overflow-hidden rounded-3xl">
        {isLoading ? (
          <div className="divide-y divide-black/[0.06] dark:divide-white/[0.08]">
            {Array.from({ length: 6 }).map((_, i) => (
              <div key={i} className="flex items-center justify-between px-6 py-4">
                <div className="flex items-center gap-3.5">
                  <div className="h-10 w-10 animate-pulse rounded-xl bg-black/10 dark:bg-white/10" />
                  <div className="space-y-1.5">
                    <div className="h-3.5 w-44 animate-pulse rounded bg-black/10 dark:bg-white/10" />
                    <div className="h-3 w-24 animate-pulse rounded bg-black/5 dark:bg-white/5" />
                  </div>
                </div>
                <div className="h-3 w-16 animate-pulse rounded bg-black/10 dark:bg-white/10" />
              </div>
            ))}
          </div>
        ) : filteredFolders.length === 0 && filteredTracks.length === 0 ? (
          <div className="flex flex-col items-center justify-center px-6 py-14 text-center">
            <Disc3 className="h-8 w-8 text-[#717784] dark:text-[#6B7280]" aria-hidden="true" />
            <h3 className="mt-3 text-sm font-semibold text-[#18191C] dark:text-[#F5F2EB]">
              {searchQuery.trim()
                ? `未找到匹配「${searchQuery.trim()}」的目录或曲目`
                : '当前目录为空'}
            </h3>
            <div className="mt-4 flex items-center gap-2.5">
              {searchQuery.trim() ? (
                <button
                  type="button"
                  onClick={() => setSearchQuery('')}
                  className="ios-glass-control flex h-10 items-center rounded-full px-4 text-xs font-medium text-[#18191C] dark:text-[#F5F2EB]"
                >
                  清空筛选
                </button>
              ) : (
                <>
                  {currentPath !== '/' && (
                    <button
                      type="button"
                      onClick={() => onNavigateFolder('/')}
                      className="ios-glass-control flex h-10 items-center rounded-full px-4 text-xs font-medium text-[#18191C] dark:text-[#F5F2EB]"
                    >
                      返回根目录
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={onRefresh}
                    className="ios-glass-control flex h-10 items-center gap-1.5 rounded-full px-4 text-xs font-medium text-[#18191C] dark:text-[#F5F2EB]"
                  >
                    <RefreshCw className="h-3.5 w-3.5" />
                    <span>刷新</span>
                  </button>
                </>
              )}
            </div>
          </div>
        ) : (
          <div className="divide-y divide-black/[0.06] dark:divide-white/[0.08]">
            {/* Subfolders */}
            {filteredFolders.map((folder) => (
              <button
                key={folder.path}
                type="button"
                onClick={() => {
                  setSearchQuery('');
                  onNavigateFolder(folder.path);
                }}
                className="station-row-cv flex min-h-[54px] w-full items-center justify-between gap-4 px-4 py-2.5 text-left transition-colors hover:bg-black/[0.03] dark:hover:bg-white/[0.04] sm:px-6"
              >
                <div className="flex min-w-0 items-center gap-3.5">
                  <div className="ios-glass-control flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-[#374151] dark:text-[#D1D5DB]">
                    <Folder className="h-4 w-4" aria-hidden="true" />
                  </div>
                  <span className="truncate text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                    {folder.name}
                  </span>
                </div>
                <ChevronRight
                  className="h-4 w-4 shrink-0 text-[#717784] dark:text-[#6B7280]"
                  aria-hidden="true"
                />
              </button>
            ))}

            {/* Audio Tracks */}
            {filteredTracks.map((track, idx) => {
              const isCurrent = isWebDavPlaying && activeTrack?.id === track.id;
              const isLive = isCurrent && playbackStatus === 'playing';
              const isBuffering = isCurrent && playbackStatus === 'connecting';
              const sizeText = formatFileSize(track.sizeBytes);

              return (
                <div
                  key={track.id}
                  className={`station-row-cv flex min-h-[60px] items-center justify-between gap-3 px-4 py-2.5 transition-colors active:bg-black/[0.04] dark:active:bg-white/[0.04] sm:gap-4 sm:px-6 ${
                    isCurrent
                      ? 'bg-[#E13B2B]/[0.07] dark:bg-[#E13B2B]/[0.12]'
                      : 'hover:bg-black/[0.03] dark:hover:bg-white/[0.04]'
                  }`}
                >
                  <div className="flex min-w-0 flex-1 items-center gap-3 sm:gap-5">
                    <button
                      type="button"
                      onClick={() => onPlayTrack(track, filteredTracks)}
                      aria-label={isLive ? `暂停 ${track.title}` : `播放 ${track.title}`}
                      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full transition-transform active:scale-90 focus-visible:outline-2 focus-visible:outline-[#E13B2B] sm:h-10 sm:w-10 ${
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

                    <span className="font-mono-tuner hidden w-8 shrink-0 text-xs tabular-nums text-[#717784] dark:text-[#6B7280] sm:inline">
                      {String(idx + 1).padStart(2, '0')}
                    </span>

                    <div className="min-w-0 flex-1">
                      <button
                        type="button"
                        onClick={() => onPlayTrack(track, filteredTracks)}
                        className={`block max-w-full truncate text-left text-sm font-semibold hover:underline focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                          isCurrent ? 'text-[#E13B2B]' : 'text-[#18191C] dark:text-[#F5F2EB]'
                        }`}
                      >
                        {track.title}
                      </button>

                      <div className="mt-0.5 flex flex-wrap items-center gap-x-2 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                        {track.artist && (
                          <>
                            <span className="max-w-[140px] truncate sm:max-w-none">
                              {track.artist}
                            </span>
                            <span aria-hidden="true">·</span>
                          </>
                        )}
                        <span className="font-mono-tuner">{track.extension}</span>
                        {sizeText && (
                          <>
                            <span className="hidden sm:inline" aria-hidden="true">
                              ·
                            </span>
                            <span className="font-mono-tuner hidden tabular-nums sm:inline">
                              {sizeText}
                            </span>
                          </>
                        )}
                      </div>
                    </div>
                  </div>

                  {isCurrent && (
                    <span className="font-mono-tuner shrink-0 text-[11px] font-medium text-[#E13B2B] md:text-xs">
                      {isLive ? '播放中' : isBuffering ? '缓冲中' : '已暂停'}
                    </span>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
