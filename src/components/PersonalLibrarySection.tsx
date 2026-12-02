import { useMemo, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ChevronRight,
  Disc3,
  Eye,
  EyeOff,
  Folder,
  HardDrive,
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
    hint: 'Alist 默认 WebDAV 端点通常以 /dav 结尾，可使用管理员或只读账号登录。',
  },
  {
    id: 'jianguoyun',
    label: '坚果云 Jianguoyun',
    serverUrl: 'https://dav.jianguoyun.com/dav/',
    basePath: '/我的音乐',
    hint: '坚果云需在网页端「账户信息 → 安全选项」生成第三方应用专用密码。',
  },
  {
    id: 'nas',
    label: 'Nextcloud / 群晖 NAS',
    serverUrl: 'https://nas.example.com:5006',
    basePath: '/music',
    hint: '群晖 HTTPS WebDAV 默认端口为 5006；Nextcloud 地址格式为 /remote.php/dav/files/用户名。',
  },
];

function formatFileSize(bytes: number): string {
  if (!bytes || bytes <= 0) return '未知大小';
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
  const [selectedPresetHint, setSelectedPresetHint] = useState(PRESET_PROVIDERS[0].hint);
  const [searchQuery, setSearchQuery] = useState('');

  const folders = useMemo(
    () => entries.filter((e): e is Extract<WebDavEntry, { type: 'folder' }> => e.type === 'folder'),
    [entries]
  );

  const tracks = useMemo(
    () => entries.filter((e): e is WebDavTrack => e.type === 'track'),
    [entries]
  );

  const filteredFolders = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return folders;
    return folders.filter((f) => f.name.toLowerCase().includes(q));
  }, [folders, searchQuery]);

  const filteredTracks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return tracks;
    return tracks.filter((t) =>
      `${t.title} ${t.artist} ${t.name} ${t.extension}`.toLowerCase().includes(q)
    );
  }, [tracks, searchQuery]);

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
    setSelectedPresetHint(preset.hint);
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
      <section className="py-5 md:py-14" aria-label="WebDAV 个人音乐库连接">
        <div className="grid grid-cols-1 gap-7 lg:grid-cols-12 lg:gap-10">
          {/* Left: Editorial Overview & Supported Providers */}
          <div className="lg:col-span-5">
            <div className="flex items-center gap-2 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
              <HardDrive className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
              <span>WebDAV 私人云端曲库</span>
            </div>

            <h1 className="font-serif-editorial mt-2.5 text-2xl font-bold tracking-tight text-[#18191C] text-balance dark:text-[#F5F2EB] sm:text-4xl">
              连接你的个人音乐库
            </h1>
            <p className="mt-4 text-[15px] leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
              通过标准 WebDAV 协议直连私有云盘或 NAS 中的音乐文件夹，支持在线播放 FLAC、MP3、AAC、M4A、WAV 与 OGG 音频并随时与广播电台无缝切换。
            </p>

            <div className="mt-6 border-t border-black/10 pt-5 dark:border-white/10 sm:mt-8 sm:pt-6">
              <div className="mb-3 text-xs font-medium text-[#374151] dark:text-[#D1D5DB]">
                常见服务地址模板
              </div>
              <div className="no-scrollbar flex flex-nowrap gap-2 overflow-x-auto pb-1 sm:flex-wrap">
                {PRESET_PROVIDERS.map((preset) => (
                  <button
                    key={preset.id}
                    type="button"
                    onClick={() => applyPreset(preset)}
                    className="min-h-10 rounded-xl border border-black/10 bg-white px-3.5 py-2 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-all active:scale-95 hover:border-black/25 hover:bg-[#EFECE6] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:border-white/30 dark:hover:bg-[#1B1E24] md:rounded-lg"
                  >
                    {preset.label}
                  </button>
                ))}
              </div>
              <p className="mt-3 text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                {selectedPresetHint}
              </p>
            </div>

            <div className="mt-6 grid grid-cols-2 border-y border-black/10 divide-x divide-black/10 py-4 text-xs dark:border-white/10 dark:divide-white/10 sm:mt-8">
              <div className="pr-4">
                <div className="text-[#5A606D] dark:text-[#9CA3AF]">支持音频格式</div>
                <div className="font-mono-tuner mt-1 font-medium text-[#18191C] dark:text-[#F5F2EB]">
                  FLAC · MP3 · M4A · WAV
                </div>
              </div>
              <div className="pl-4">
                <div className="text-[#5A606D] dark:text-[#9CA3AF]">凭据与隐私</div>
                <div className="mt-1 font-medium text-[#18191C] dark:text-[#F5F2EB]">
                  仅内存会话中继，不落盘保存密码
                </div>
              </div>
            </div>
          </div>

          {/* Right: WebDAV Connection Form */}
          <div className="lg:col-span-7">
            <form
              onSubmit={handleSubmit}
              className="rounded-2xl border border-black/10 bg-white p-5 shadow-xs dark:border-white/10 dark:bg-[#121418] dark:shadow-none sm:rounded-xl sm:p-8"
            >
              <h2 className="font-serif-editorial text-xl font-semibold text-[#18191C] dark:text-[#F5F2EB]">
                配置 WebDAV 连接
              </h2>
              <p className="mt-1 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                需要公网可访问的 HTTPS / HTTP WebDAV 地址（本机局域网地址需通过内网穿透暴露）。
              </p>

              <div className="mt-6 space-y-5">
                <div>
                  <label
                    htmlFor="webdav-url"
                    className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
                  >
                    WebDAV 服务器地址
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
                    className="mt-1.5 h-11 w-full rounded-xl border border-black/15 bg-[#F7F6F3] px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:border-white/15 dark:bg-[#0B0C0E] dark:text-[#F5F2EB] dark:placeholder-[#6B7280] sm:rounded-lg"
                  />
                </div>

                <div>
                  <label
                    htmlFor="webdav-path"
                    className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
                  >
                    音乐根目录路径（选填）
                  </label>
                  <input
                    id="webdav-path"
                    type="text"
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    value={basePath}
                    onChange={(e) => setBasePath(e.target.value)}
                    placeholder="/Music 或 /"
                    className="mt-1.5 h-11 w-full rounded-xl border border-black/15 bg-[#F7F6F3] px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:border-white/15 dark:bg-[#0B0C0E] dark:text-[#F5F2EB] dark:placeholder-[#6B7280] sm:rounded-lg"
                  />
                </div>

                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                  <div>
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
                      placeholder="WebDAV 账号"
                      className="mt-1.5 h-11 w-full rounded-xl border border-black/15 bg-[#F7F6F3] px-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:border-white/15 dark:bg-[#0B0C0E] dark:text-[#F5F2EB] dark:placeholder-[#6B7280] sm:rounded-lg"
                    />
                  </div>

                  <div>
                    <label
                      htmlFor="webdav-pass"
                      className="block text-xs font-medium text-[#374151] dark:text-[#D1D5DB]"
                    >
                      访问密码 / 应用密码
                    </label>
                    <div className="relative mt-1.5">
                      <input
                        id="webdav-pass"
                        type={showPassword ? 'text' : 'password'}
                        autoComplete="current-password"
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        placeholder="输入密码"
                        className="h-11 w-full rounded-lg border border-black/15 bg-[#F7F6F3] pr-11 pl-3.5 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:border-white/15 dark:bg-[#0B0C0E] dark:text-[#F5F2EB] dark:placeholder-[#6B7280]"
                      />
                      <button
                        type="button"
                        onClick={() => setShowPassword((prev) => !prev)}
                        aria-label={showPassword ? '隐藏密码' : '显示密码'}
                        className="absolute top-1/2 right-2 -translate-y-1/2 rounded p-2 text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
                      >
                        {showPassword ? (
                          <EyeOff className="h-4 w-4" />
                        ) : (
                          <Eye className="h-4 w-4" />
                        )}
                      </button>
                    </div>
                  </div>
                </div>

                {error && (
                  <div
                    role="alert"
                    className="flex items-start gap-2.5 rounded-lg border border-[#DC2626]/40 bg-[#DC2626]/10 px-3.5 py-3 text-xs text-[#B91C1C] dark:text-[#FCA5A5]"
                  >
                    <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-[#DC2626] dark:text-[#F87171]" />
                    <span>{error}</span>
                  </div>
                )}

                <div className="pt-2">
                  <button
                    type="submit"
                    disabled={isLoading}
                    className="flex h-11 w-full items-center justify-center gap-2 rounded-lg bg-[#E13B2B] px-5 text-sm font-semibold text-white transition-colors hover:bg-[#C93122] disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB] dark:focus-visible:outline-[#F5F2EB]"
                  >
                    {isLoading ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                        <span>正在验证并读取曲库目录…</span>
                      </>
                    ) : (
                      <span>连接个人曲库</span>
                    )}
                  </button>
                </div>
              </div>
            </form>
          </div>
        </div>
      </section>
    );
  }

  return (
    <section className="py-5 md:py-12" aria-label="个人 WebDAV 音乐库">
      {/* Connected Header */}
      <div className="flex flex-col justify-between gap-4 border-b border-black/10 pb-5 dark:border-white/10 md:flex-row md:items-end md:pb-6">
        <div>
          <div className="flex flex-wrap items-center gap-2 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
            <span className="font-medium text-[#E13B2B]">WebDAV 已连接</span>
            <span aria-hidden="true">·</span>
            <span className="font-mono-tuner text-[#374151] dark:text-[#D1D5DB]">
              {session.serverOrigin}
            </span>
            <span aria-hidden="true">·</span>
            <span>{session.username}</span>
          </div>
          <h1 className="font-serif-editorial mt-1.5 text-2xl font-bold text-[#18191C] dark:text-[#F5F2EB] md:mt-2 md:text-3xl">
            个人音乐库
          </h1>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            onClick={onRefresh}
            disabled={isLoading}
            className="flex h-10 items-center gap-2 rounded-lg border border-black/10 bg-white px-3.5 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 hover:bg-[#EFECE6] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:bg-[#1C1F24]"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${isLoading ? 'animate-spin' : ''}`} />
            <span>刷新目录</span>
          </button>

          <button
            type="button"
            onClick={onDisconnect}
            className="flex h-10 items-center gap-2 rounded-lg border border-black/10 px-3.5 text-xs font-medium text-[#374151] whitespace-nowrap shrink-0 hover:border-[#E13B2B]/60 hover:text-[#18191C] dark:border-white/15 dark:text-[#D1D5DB] dark:hover:text-[#F5F2EB]"
          >
            <Unplug className="h-3.5 w-3.5" />
            <span>断开连接</span>
          </button>
        </div>
      </div>

      {/* Breadcrumbs + Action Toolbar */}
      <div className="mt-5 flex flex-col justify-between gap-3.5 md:mt-6 md:flex-row md:items-center md:gap-4">
        <div className="no-scrollbar -mx-4 flex flex-nowrap items-center gap-1.5 overflow-x-auto px-4 pb-0.5 text-sm sm:mx-0 sm:flex-wrap sm:px-0">
          {currentPath !== '/' && (
            <button
              type="button"
              onClick={() => onNavigateFolder(parentPath)}
              className="mr-1 flex h-10 shrink-0 items-center gap-1 rounded-xl border border-black/10 bg-white px-3 text-xs text-[#18191C] whitespace-nowrap transition-transform active:scale-95 hover:bg-[#EFECE6] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:bg-[#1C1F24] sm:h-9 sm:rounded-lg"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              <span>上一级</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => onNavigateFolder('/')}
            className={`min-h-9 shrink-0 rounded-lg px-2.5 py-1.5 text-xs font-medium whitespace-nowrap transition-colors ${
              currentPath === '/'
                ? 'bg-black/10 text-[#18191C] dark:bg-white/10 dark:text-[#F5F2EB]'
                : 'text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]'
            }`}
          >
            曲库根目录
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
                  className={`min-h-9 rounded-lg px-2.5 py-1.5 text-xs font-medium whitespace-nowrap transition-colors ${
                    isLast
                      ? 'bg-black/10 text-[#18191C] dark:bg-white/10 dark:text-[#F5F2EB]'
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
                className="flex h-11 items-center justify-center gap-2 rounded-xl bg-[#E13B2B] px-4 text-xs font-semibold text-white whitespace-nowrap shrink-0 transition-transform active:scale-[0.98] hover:bg-[#C93122] dark:text-[#F5F2EB] sm:h-10 sm:rounded-lg"
              >
                <Play className="h-3.5 w-3.5" />
                <span>播放全部 ({filteredTracks.length})</span>
              </button>
              <button
                type="button"
                onClick={handleShufflePlay}
                className="flex h-11 items-center justify-center gap-1.5 rounded-xl border border-black/10 bg-white px-3.5 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-[0.98] hover:bg-[#EFECE6] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:bg-[#1C1F24] sm:h-10 sm:rounded-lg"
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
              placeholder="筛选目录或歌曲…"
              aria-label="筛选个人曲库"
              className="h-11 w-full rounded-xl border border-black/10 bg-white pr-9 pl-10 text-sm text-[#18191C] placeholder-[#717784] focus:border-[#E13B2B] focus:outline-none dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:placeholder-[#6B7280] sm:h-10 sm:rounded-lg sm:pl-9 sm:text-xs"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                aria-label="清空筛选"
                className="absolute top-1/2 right-1.5 flex h-9 w-9 -translate-y-1/2 items-center justify-center rounded-lg text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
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
          className="mt-4 flex items-center gap-2.5 rounded-lg border border-[#DC2626]/40 bg-[#DC2626]/10 px-4 py-3 text-xs text-[#B91C1C] dark:text-[#FCA5A5]"
        >
          <AlertCircle className="h-4 w-4 shrink-0 text-[#DC2626] dark:text-[#F87171]" />
          <span>{error}</span>
        </div>
      )}

      {/* Directory Listing */}
      <div className="mt-5 overflow-hidden rounded-2xl border border-black/10 bg-white dark:border-white/10 dark:bg-[#111317] md:mt-6 md:rounded-xl">
        {isLoading ? (
          <div className="divide-y divide-black/8 dark:divide-white/8">
            {Array.from({ length: 6 }).map((_, i) => (
              <div key={i} className="flex items-center justify-between px-6 py-4">
                <div className="flex items-center gap-3.5">
                  <div className="h-9 w-9 animate-pulse rounded-lg bg-black/10 dark:bg-white/10" />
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
          <div className="flex flex-col items-center justify-center px-6 py-16 text-center">
            <Disc3 className="h-8 w-8 text-[#717784] dark:text-[#6B7280]" aria-hidden="true" />
            <h3 className="mt-3 text-base font-semibold text-[#18191C] dark:text-[#F5F2EB]">
              当前目录暂无文件夹或音频文件
            </h3>
            <p className="mt-1 max-w-sm text-xs text-[#5A606D] dark:text-[#9CA3AF]">
              支持识别 MP3、FLAC、M4A、AAC、WAV、OGG、OPUS 格式文件，您可以进入子文件夹或刷新目录重试。
            </p>
          </div>
        ) : (
          <div className="divide-y divide-black/8 dark:divide-white/8">
            {/* Subfolders */}
            {filteredFolders.map((folder) => (
              <button
                key={folder.path}
                type="button"
                onClick={() => {
                  setSearchQuery('');
                  onNavigateFolder(folder.path);
                }}
                className="flex min-h-[58px] w-full items-center justify-between gap-4 px-4 py-3 text-left transition-colors hover:bg-black/[0.03] dark:hover:bg-white/[0.03] sm:px-6"
              >
                <div className="flex min-w-0 items-center gap-3.5">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg border border-black/10 bg-[#EFECE6] text-[#374151] dark:border-white/10 dark:bg-[#171A20] dark:text-[#D1D5DB]">
                    <Folder className="h-4 w-4" aria-hidden="true" />
                  </div>
                  <div className="min-w-0">
                    <div className="truncate text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      {folder.name}
                    </div>
                    <div className="mt-0.5 text-xs text-[#5A606D] dark:text-[#9CA3AF]">文件夹</div>
                  </div>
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

              return (
                <div
                  key={track.id}
                  className={`flex min-h-[62px] items-center justify-between gap-3 px-4 py-3 transition-colors active:bg-black/[0.04] dark:active:bg-white/[0.04] sm:gap-4 sm:px-6 ${
                    isCurrent
                      ? 'bg-[#EFECE6]/70 dark:bg-[#181B22]'
                      : 'hover:bg-black/[0.03] dark:hover:bg-white/[0.03]'
                  }`}
                >
                  <div className="flex min-w-0 flex-1 items-center gap-3 sm:gap-5">
                    <button
                      type="button"
                      onClick={() => onPlayTrack(track, filteredTracks)}
                      aria-label={isLive ? `暂停 ${track.title}` : `播放 ${track.title}`}
                      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full transition-transform active:scale-90 focus-visible:outline-2 focus-visible:outline-[#E13B2B] ${
                        isCurrent
                          ? 'bg-[#E13B2B] text-white dark:text-[#F5F2EB]'
                          : 'border border-black/10 bg-[#F7F6F3] text-[#18191C] hover:border-black/25 dark:border-white/15 dark:bg-[#191C22] dark:text-[#F5F2EB] dark:hover:border-white/30'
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

                    <span className="font-mono-tuner hidden w-8 shrink-0 text-xs text-[#717784] dark:text-[#6B7280] sm:inline">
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
                        <span className="truncate max-w-[140px] sm:max-w-none">{track.artist}</span>
                        <span aria-hidden="true">·</span>
                        <span className="font-mono-tuner">{track.extension}</span>
                        <span className="hidden sm:inline" aria-hidden="true">
                          ·
                        </span>
                        <span className="font-mono-tuner hidden sm:inline">
                          {formatFileSize(track.sizeBytes)}
                        </span>
                      </div>
                    </div>
                  </div>

                  {isCurrent && (
                    <span className="font-mono-tuner shrink-0 text-[11px] font-medium text-[#E13B2B] md:text-xs">
                      {isLive ? '正在播放' : isBuffering ? '缓冲中' : '已暂停'}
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
