import crypto from 'crypto';
import dns from 'dns/promises';
import net from 'net';
import path from 'path/posix';
import { Readable } from 'stream';
import type { Request, Response } from 'express';
import type { WebDavEntry, WebDavFolderItem, WebDavTrack } from '../src/types/webdav.ts';

interface WebDavSession {
  id: string;
  serverBaseUrl: string;
  serverOrigin: string;
  basePath: string;
  username: string;
  authHeader: string;
  createdAt: number;
  lastUsedAt: number;
}

const SESSION_TTL_MS = 12 * 60 * 60 * 1000;
const MAX_SESSIONS = 200;
const sessions = new Map<string, WebDavSession>();

const AUDIO_EXTENSIONS: Record<string, string> = {
  mp3: 'audio/mpeg',
  flac: 'audio/flac',
  wav: 'audio/wav',
  m4a: 'audio/mp4',
  alac: 'audio/mp4',
  aac: 'audio/aac',
  aiff: 'audio/aiff',
  aif: 'audio/aiff',
  caf: 'audio/x-caf',
  ogg: 'audio/ogg',
  opus: 'audio/opus',
  weba: 'audio/webm',
  webm: 'audio/webm',
};

function cleanupExpiredSessions(): void {
  const now = Date.now();
  for (const [id, session] of sessions.entries()) {
    if (now - session.lastUsedAt > SESSION_TTL_MS) {
      sessions.delete(id);
    }
  }
  if (sessions.size > MAX_SESSIONS) {
    const oldest = Array.from(sessions.values()).sort((a, b) => a.lastUsedAt - b.lastUsedAt);
    for (let i = 0; i < oldest.length - MAX_SESSIONS; i++) {
      sessions.delete(oldest[i].id);
    }
  }
}

function isPrivateIpAddress(ip: string): boolean {
  if (net.isIPv4(ip)) {
    const parts = ip.split('.').map((n) => parseInt(n, 10));
    if (parts.length !== 4 || parts.some(Number.isNaN)) return true;
    const [a, b] = parts;
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
    return false;
  }
  if (net.isIPv6(ip)) {
    const lower = ip.toLowerCase();
    if (
      lower === '::1' ||
      lower === '::' ||
      lower.startsWith('fe80:') ||
      lower.startsWith('fc') ||
      lower.startsWith('fd')
    ) {
      return true;
    }
    if (lower.startsWith('::ffff:')) {
      const mapped = lower.slice(7);
      if (net.isIPv4(mapped)) {
        return isPrivateIpAddress(mapped);
      }
      return true;
    }
    return false;
  }
  return true;
}

export async function validateSafeRemoteUrl(rawUrl: string, label = 'WebDAV 服务器'): Promise<URL> {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    throw new Error(`${label}地址格式无效`);
  }

  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error(`仅支持 http 或 https 协议的${label}地址`);
  }

  const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
  if (
    host === 'localhost' ||
    host.endsWith('.localhost') ||
    host.endsWith('.local') ||
    host.endsWith('.internal')
  ) {
    throw new Error('不允许连接本地或内网保留域名');
  }

  if (net.isIP(host)) {
    if (isPrivateIpAddress(host)) {
      throw new Error('出于安全限制，不允许连接私有或回环 IP 地址');
    }
    return parsed;
  }

  try {
    const records = await dns.lookup(host, { all: true });
    if (!records || records.length === 0) {
      throw new Error(`无法解析${label}域名`);
    }
    for (const rec of records) {
      if (isPrivateIpAddress(rec.address)) {
        throw new Error('目标域名解析到受限的私有网络地址');
      }
    }
  } catch (err) {
    if (err instanceof Error && err.message.includes('受限')) {
      throw err;
    }
    throw new Error(`无法解析${label}域名，请检查地址是否正确`);
  }

  return parsed;
}

function normalizeVirtualPath(inputPath: string): string {
  const cleaned = (inputPath || '/').replace(/\\/g, '/').trim();
  const segments = cleaned
    .split('/')
    .filter((seg) => seg.length > 0 && seg !== '.');

  for (const seg of segments) {
    if (seg === '..') {
      throw new Error('非法目录路径');
    }
  }

  return '/' + segments.join('/');
}

function encodePathSegments(virtualPath: string): string {
  const normalized = normalizeVirtualPath(virtualPath);
  if (normalized === '/') return '/';
  return (
    '/' +
    normalized
      .slice(1)
      .split('/')
      .map((seg) => encodeURIComponent(seg))
      .join('/')
  );
}

function buildTargetUrl(session: WebDavSession, virtualPath: string, isFolder = false): string {
  const basePrefix = session.basePath === '/' ? '' : session.basePath;
  const subPath = normalizeVirtualPath(virtualPath);
  const fullVirtual = subPath === '/' ? basePrefix || '/' : `${basePrefix}${subPath}`;
  const encodedFull = encodePathSegments(fullVirtual);

  const serverUrl = new URL(session.serverBaseUrl);
  const serverPathname = serverUrl.pathname.replace(/\/+$/, '');
  let joined = `${serverPathname}${encodedFull === '/' ? '/' : encodedFull}`;
  if (isFolder && !joined.endsWith('/')) {
    joined += '/';
  }
  return `${serverUrl.origin}${joined}`;
}

function decodeXmlEntities(str: string): string {
  return str
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&#(\d+);/g, (_m, dec) => String.fromCharCode(parseInt(dec, 10)))
    .replace(/&#x([0-9a-fA-F]+);/g, (_m, hex) => String.fromCharCode(parseInt(hex, 16)));
}

function extractTagText(xmlFragment: string, tagName: string): string {
  const regex = new RegExp(
    `<(?:[a-zA-Z0-9_-]+:)?${tagName}(?:\\s[^>]*)?>([\\s\\S]*?)<\\/(?:[a-zA-Z0-9_-]+:)?${tagName}>`,
    'i'
  );
  const match = xmlFragment.match(regex);
  return match ? decodeXmlEntities(match[1].trim()) : '';
}

function hasCollectionTag(xmlFragment: string): boolean {
  return /<(?:[a-zA-Z0-9_-]+:)?collection(?:\s*\/?>|\s[^>]*>)/i.test(xmlFragment);
}

function parseTrackMetadata(fileName: string): { title: string; artist: string; ext: string } {
  const dotIdx = fileName.lastIndexOf('.');
  const ext = dotIdx > -1 ? fileName.slice(dotIdx + 1).toLowerCase() : '';
  const stem = dotIdx > -1 ? fileName.slice(0, dotIdx) : fileName;

  const dashParts = stem.split(/\s+-\s+/);
  if (dashParts.length >= 2) {
    return {
      artist: dashParts[0].trim() || '个人曲库',
      title: dashParts.slice(1).join(' - ').trim() || stem,
      ext,
    };
  }
  return {
    artist: '个人曲库',
    title: stem.trim() || fileName,
    ext,
  };
}

function parsePropfindXml(
  xml: string,
  session: WebDavSession,
  currentSubPath: string
): WebDavEntry[] {
  const responseRegex =
    /<(?:[a-zA-Z0-9_-]+:)?response(?:\s[^>]*)?>([\s\S]*?)<\/(?:[a-zA-Z0-9_-]+:)?response>/gi;

  const currentFullPath = normalizeVirtualPath(
    `${session.basePath === '/' ? '' : session.basePath}${currentSubPath === '/' ? '' : currentSubPath}`
  );
  const serverRootPathname = new URL(session.serverBaseUrl).pathname.replace(/\/+$/, '');
  const expectedSelfRaw = normalizeVirtualPath(`${serverRootPathname}${currentFullPath}`);

  const folders: WebDavFolderItem[] = [];
  const tracks: WebDavTrack[] = [];

  let match: RegExpExecArray | null;
  while ((match = responseRegex.exec(xml)) !== null) {
    const block = match[1];
    const hrefRaw = extractTagText(block, 'href');
    if (!hrefRaw) continue;

    let hrefPathname = hrefRaw;
    try {
      if (hrefRaw.startsWith('http://') || hrefRaw.startsWith('https://')) {
        hrefPathname = new URL(hrefRaw).pathname;
      }
    } catch {
      continue;
    }

    let decodedHrefPath: string;
    try {
      decodedHrefPath = normalizeVirtualPath(decodeURIComponent(hrefPathname));
    } catch {
      continue;
    }

    // Skip the queried directory itself
    if (decodedHrefPath === expectedSelfRaw) continue;

    // Derive virtual path relative to session.serverBaseUrl + session.basePath
    const fullPrefix = normalizeVirtualPath(
      `${serverRootPathname}${session.basePath === '/' ? '' : session.basePath}`
    );
    let relativePath = decodedHrefPath;
    if (fullPrefix !== '/' && decodedHrefPath.startsWith(fullPrefix)) {
      relativePath = decodedHrefPath.slice(fullPrefix.length) || '/';
    } else if (serverRootPathname && decodedHrefPath.startsWith(serverRootPathname)) {
      relativePath = decodedHrefPath.slice(serverRootPathname.length) || '/';
    }
    relativePath = normalizeVirtualPath(relativePath);
    if (relativePath === currentSubPath) continue;

    const displayName = extractTagText(block, 'displayname');
    const lastSegment = path.basename(decodedHrefPath) || displayName;
    const itemName = displayName || lastSegment;
    if (!itemName || itemName.startsWith('.')) continue;

    const lastModified = extractTagText(block, 'getlastmodified') || undefined;
    const isFolder = hasCollectionTag(block) || hrefPathname.endsWith('/');

    if (isFolder) {
      folders.push({
        type: 'folder',
        name: itemName,
        path: relativePath,
        lastModified,
      });
    } else {
      const { title, artist, ext } = parseTrackMetadata(itemName);
      const mimeType = AUDIO_EXTENSIONS[ext];
      if (!mimeType) continue;

      const sizeStr = extractTagText(block, 'getcontentlength');
      const sizeBytes = sizeStr ? parseInt(sizeStr, 10) : 0;

      tracks.push({
        type: 'track',
        id: `wd-${crypto.createHash('sha1').update(relativePath).digest('hex').slice(0, 12)}`,
        name: itemName,
        title,
        artist,
        path: relativePath,
        extension: ext.toUpperCase(),
        mimeType,
        sizeBytes: Number.isFinite(sizeBytes) ? sizeBytes : 0,
        lastModified,
      });
    }
  }

  folders.sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'));
  tracks.sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'));
  return [...folders, ...tracks];
}

async function fetchPropfind(session: WebDavSession, virtualPath: string): Promise<WebDavEntry[]> {
  const targetUrl = buildTargetUrl(session, virtualPath, true);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10000);

  try {
    const res = await fetch(targetUrl, {
      method: 'PROPFIND',
      signal: controller.signal,
      redirect: 'manual',
      headers: {
        Authorization: session.authHeader,
        Depth: '1',
        'Content-Type': 'application/xml; charset=utf-8',
        'User-Agent': 'SoundIsleFM-WebDAV/1.0',
      },
      body: `<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:displayname/>
    <D:getcontentlength/>
    <D:getcontenttype/>
    <D:getlastmodified/>
    <D:resourcetype/>
  </D:prop>
</D:propfind>`,
    });

    if (res.status === 401 || res.status === 403) {
      throw new Error('WebDAV 认证失败，请检查用户名与密码（部分网盘需使用应用专用密码）');
    }
    if (res.status === 404) {
      throw new Error('指定的目录路径在 WebDAV 服务器上不存在');
    }
    if (res.status >= 300 && res.status < 400) {
      throw new Error('WebDAV 服务器返回重定向，请填写最终的规范 WebDAV 地址');
    }
    if (!res.ok && res.status !== 207) {
      throw new Error(`WebDAV 服务响应异常 (HTTP ${res.status})`);
    }

    const xml = await res.text();
    return parsePropfindXml(xml, session, normalizeVirtualPath(virtualPath));
  } catch (err) {
    if (err instanceof Error && err.name === 'AbortError') {
      throw new Error('连接 WebDAV 服务器超时，请检查服务器地址是否可公网访问');
    }
    throw err;
  } finally {
    clearTimeout(timer);
  }
}

function getSessionFromBearer(req: Request): WebDavSession | null {
  const auth = req.headers.authorization || '';
  if (!auth.startsWith('Bearer ')) return null;
  const token = auth.slice(7).trim();
  const session = sessions.get(token);
  if (!session) return null;
  session.lastUsedAt = Date.now();
  return session;
}

export async function handleWebDavConnect(req: Request, res: Response): Promise<void> {
  cleanupExpiredSessions();
  const body = req.body as Record<string, unknown> | undefined;
  const serverUrlRaw = typeof body?.serverUrl === 'string' ? body.serverUrl : '';
  const basePathRaw = typeof body?.basePath === 'string' ? body.basePath : '/';
  const username = typeof body?.username === 'string' ? body.username.trim() : '';
  const password = typeof body?.password === 'string' ? body.password : '';

  if (!serverUrlRaw) {
    res.status(400).json({ error: '请填写 WebDAV 服务器地址' });
    return;
  }

  try {
    const parsedUrl = await validateSafeRemoteUrl(serverUrlRaw);
    const normalizedBase = normalizeVirtualPath(basePathRaw);
    const serverBaseUrl = `${parsedUrl.origin}${parsedUrl.pathname.replace(/\/+$/, '')}`;
    const authHeader =
      username || password
        ? `Basic ${Buffer.from(`${username}:${password}`, 'utf8').toString('base64')}`
        : '';

    const tempSession: WebDavSession = {
      id: crypto.randomBytes(24).toString('hex'),
      serverBaseUrl,
      serverOrigin: parsedUrl.origin,
      basePath: normalizedBase,
      username: username || '匿名访客',
      authHeader,
      createdAt: Date.now(),
      lastUsedAt: Date.now(),
    };

    const entries = await fetchPropfind(tempSession, '/');
    sessions.set(tempSession.id, tempSession);

    res.json({
      session: {
        sessionId: tempSession.id,
        serverOrigin: tempSession.serverOrigin,
        basePath: tempSession.basePath,
        username: tempSession.username,
      },
      entries,
    });
  } catch (err) {
    const msg = err instanceof Error ? err.message : '连接 WebDAV 失败';
    res.status(400).json({ error: msg });
  }
}

export async function handleWebDavList(req: Request, res: Response): Promise<void> {
  const session = getSessionFromBearer(req);
  if (!session) {
    res.status(401).json({ error: 'WebDAV 会话已失效，请重新连接曲库' });
    return;
  }

  const body = req.body as Record<string, unknown> | undefined;
  const subPathRaw = typeof body?.path === 'string' ? body.path : '/';

  try {
    const subPath = normalizeVirtualPath(subPathRaw);
    const entries = await fetchPropfind(session, subPath);
    res.json({ path: subPath, entries });
  } catch (err) {
    const msg = err instanceof Error ? err.message : '读取目录失败';
    res.status(400).json({ error: msg });
  }
}

export function handleWebDavDisconnect(req: Request, res: Response): void {
  const auth = req.headers.authorization || '';
  if (auth.startsWith('Bearer ')) {
    const token = auth.slice(7).trim();
    sessions.delete(token);
  }
  res.json({ ok: true });
}

export async function handleWebDavStream(req: Request, res: Response): Promise<void> {
  const sessionId = typeof req.query.session === 'string' ? req.query.session.trim() : '';
  const trackPathRaw = typeof req.query.path === 'string' ? req.query.path : '';

  const session = sessions.get(sessionId);
  if (!session) {
    res.status(401).json({ error: 'WebDAV 会话已过期' });
    return;
  }
  session.lastUsedAt = Date.now();

  let targetUrl: string;
  let ext = '';
  try {
    const normalizedPath = normalizeVirtualPath(trackPathRaw);
    const dotIdx = normalizedPath.lastIndexOf('.');
    ext = dotIdx > -1 ? normalizedPath.slice(dotIdx + 1).toLowerCase() : '';
    if (!AUDIO_EXTENSIONS[ext]) {
      res.status(400).json({ error: '不支持的音频格式' });
      return;
    }
    targetUrl = buildTargetUrl(session, normalizedPath, false);
  } catch {
    res.status(400).json({ error: '非法文件路径' });
    return;
  }

  req.setTimeout(0);
  res.setTimeout(0);
  const controller = new AbortController();
  const connectTimer = setTimeout(() => controller.abort(), 15000);
  let nodeStream: Readable | null = null;

  res.on('close', () => {
    if (!res.writableEnded) {
      clearTimeout(connectTimer);
      controller.abort();
      nodeStream?.destroy();
    }
  });

  const upstreamHeaders: Record<string, string> = {
    'User-Agent': 'SoundIsleFM-WebDAV/1.0',
  };
  if (session.authHeader) {
    upstreamHeaders.Authorization = session.authHeader;
  }
  if (typeof req.headers.range === 'string') {
    upstreamHeaders.Range = req.headers.range;
  }

  const isHeadRequest = req.method === 'HEAD';

  try {
    let currentUrl = targetUrl;
    let currentHeaders: Record<string, string> = { ...upstreamHeaders };
    let upstream: globalThis.Response | null = null;

    for (let hop = 0; hop < 4; hop++) {
      await validateSafeRemoteUrl(currentUrl);
      const attempt = await fetch(currentUrl, {
        method: isHeadRequest ? 'HEAD' : 'GET',
        signal: controller.signal,
        redirect: 'manual',
        headers: currentHeaders,
      });

      if (attempt.status >= 300 && attempt.status < 400) {
        await attempt.body?.cancel().catch(() => {});
        const location = attempt.headers.get('location');
        if (!location) {
          clearTimeout(connectTimer);
          res.status(502).json({ error: 'WebDAV 重定向缺少目标地址' });
          return;
        }
        const nextUrl = new URL(location, currentUrl);
        await validateSafeRemoteUrl(nextUrl.toString());
        if (nextUrl.origin !== new URL(currentUrl).origin) {
          const { Authorization: _drop, ...rest } = currentHeaders;
          currentHeaders = rest;
        }
        currentUrl = nextUrl.toString();
        continue;
      }

      upstream = attempt;
      break;
    }

    clearTimeout(connectTimer);

    if (!upstream) {
      res.status(502).json({ error: 'WebDAV 重定向次数过多' });
      return;
    }

    if (!upstream.ok && upstream.status !== 206) {
      await upstream.body?.cancel().catch(() => {});
      res.status(upstream.status === 401 ? 401 : 502).json({ error: '音频文件读取失败' });
      return;
    }

    res.status(upstream.status);
    res.setHeader(
      'Content-Type',
      upstream.headers.get('content-type') || AUDIO_EXTENSIONS[ext] || 'audio/mpeg'
    );
    const contentLength = upstream.headers.get('content-length');
    if (contentLength) res.setHeader('Content-Length', contentLength);
    const contentRange = upstream.headers.get('content-range');
    if (contentRange) res.setHeader('Content-Range', contentRange);
    const etag = upstream.headers.get('etag');
    if (etag) res.setHeader('ETag', etag);
    const lastModified = upstream.headers.get('last-modified');
    if (lastModified) res.setHeader('Last-Modified', lastModified);
    res.setHeader('Accept-Ranges', upstream.headers.get('accept-ranges') || 'bytes');
    res.setHeader('Cache-Control', 'private, no-store');

    if (isHeadRequest) {
      await upstream.body?.cancel().catch(() => {});
      res.end();
      return;
    }

    if (!upstream.body) {
      res.status(502).end();
      return;
    }

    nodeStream = Readable.fromWeb(
      upstream.body as unknown as import('stream/web').ReadableStream
    );
    nodeStream.on('error', () => {
      if (!res.headersSent) res.status(502).end();
      else res.end();
    });
    nodeStream.pipe(res);
  } catch {
    clearTimeout(connectTimer);
    if (!res.headersSent) {
      res.status(504).json({ error: 'WebDAV 音频流连接超时' });
    }
  }
}
