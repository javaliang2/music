import crypto from 'crypto';
import dns from 'dns/promises';
import net from 'net';
import path from 'path/posix';
import { Readable } from 'stream';
import type { Request, Response } from 'express';
import { XMLParser } from 'fast-xml-parser';
import { Agent, fetch as undiciFetch, type Dispatcher } from 'undici';
import type { WebDavEntry, WebDavFolderItem, WebDavTrack } from '../src/types/webdav.ts';

interface WebDavSession {
  id: string;
  clientIp: string;
  serverBaseUrl: string;
  serverOrigin: string;
  basePath: string;
  username: string;
  authHeader: string;
  createdAt: number;
  lastUsedAt: number;
}

interface ValidatedStreamToken {
  sessionId: string;
  path: string;
  exp: number;
}

const SESSION_TTL_MS = 12 * 60 * 60 * 1000;
const STREAM_TOKEN_TTL_MS = 2 * 60 * 60 * 1000;
const MAX_SESSIONS = 200;
const MAX_SESSIONS_PER_IP = 5;
const sessions = new Map<string, WebDavSession>();
const STREAM_TOKEN_SECRET = crypto.randomBytes(32);

const propfindXmlParser = new XMLParser({
  ignoreAttributes: false,
  removeNSPrefix: true,
  parseTagValue: false,
  trimValues: true,
  isArray: (tagName) => tagName === 'response' || tagName === 'propstat',
});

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

export function getClientIp(req: Request): string {
  const ip = req.ip || req.socket.remoteAddress || 'unknown';
  return ip.replace(/^::ffff:/, '');
}

function cleanupExpiredSessions(clientIp?: string): void {
  const now = Date.now();
  for (const [id, session] of sessions.entries()) {
    if (now - session.lastUsedAt > SESSION_TTL_MS) {
      sessions.delete(id);
    }
  }

  if (clientIp) {
    const ipSessions = Array.from(sessions.values())
      .filter((s) => s.clientIp === clientIp)
      .sort((a, b) => a.lastUsedAt - b.lastUsedAt);
    while (ipSessions.length >= MAX_SESSIONS_PER_IP) {
      const oldestForIp = ipSessions.shift();
      if (oldestForIp) {
        sessions.delete(oldestForIp.id);
      }
    }
  }

  if (sessions.size >= MAX_SESSIONS) {
    const oldest = Array.from(sessions.values()).sort((a, b) => a.lastUsedAt - b.lastUsedAt);
    const toRemove = sessions.size - MAX_SESSIONS + 1;
    for (let i = 0; i < toRemove && i < oldest.length; i++) {
      sessions.delete(oldest[i].id);
    }
  }
}

export function isPrivateIpAddress(ip: string): boolean {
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

interface ResolvedEndpoint {
  parsedUrl: URL;
  addresses: { address: string; family: 4 | 6 }[];
}

export async function validateAndResolveRemoteUrl(
  rawUrl: string,
  label = 'WebDAV 服务器'
): Promise<ResolvedEndpoint> {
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
    !host ||
    host === 'localhost' ||
    host.endsWith('.localhost') ||
    host.endsWith('.local') ||
    host.endsWith('.internal')
  ) {
    throw new Error('不允许连接本地或内网保留域名');
  }

  const ipType = net.isIP(host);
  if (ipType === 4 || ipType === 6) {
    if (isPrivateIpAddress(host)) {
      throw new Error('出于安全限制，不允许连接私有或回环 IP 地址');
    }
    return {
      parsedUrl: parsed,
      addresses: [{ address: host, family: ipType }],
    };
  }

  try {
    const records = await dns.lookup(host, { all: true });
    if (!records || records.length === 0) {
      throw new Error(`无法解析${label}域名`);
    }
    const safeRecords: { address: string; family: 4 | 6 }[] = [];
    for (const rec of records) {
      if (isPrivateIpAddress(rec.address)) {
        throw new Error('目标域名解析到受限的私有网络地址');
      }
      safeRecords.push({
        address: rec.address,
        family: rec.family === 6 ? 6 : 4,
      });
    }
    return { parsedUrl: parsed, addresses: safeRecords };
  } catch (err) {
    if (err instanceof Error && err.message.includes('受限')) {
      throw err;
    }
    throw new Error(`无法解析${label}域名，请检查地址是否正确`);
  }
}

export async function validateSafeRemoteUrl(rawUrl: string, label = 'WebDAV 服务器'): Promise<URL> {
  const { parsedUrl } = await validateAndResolveRemoteUrl(rawUrl, label);
  return parsedUrl;
}

function createPinnedAgent(addresses: { address: string; family: 4 | 6 }[]): Agent {
  return new Agent({
    connect: {
      lookup: (_hostname, options, callback) => {
        const opts = (options || {}) as { family?: number; all?: boolean };
        const matched =
          opts.family === 4 || opts.family === 6
            ? addresses.filter((item) => item.family === opts.family)
            : addresses;
        const pool = matched.length > 0 ? matched : addresses;

        if (opts.all) {
          callback(null, pool);
          return;
        }
        const first = pool[0];
        callback(null, first.address, first.family);
      },
    },
  });
}

export interface PinnedFetchResult {
  response: Awaited<ReturnType<typeof undiciFetch>>;
  finalUrl: string;
  closeAgent: () => void;
}

export async function fetchWithPinnedSsrf(
  initialUrl: string,
  options: {
    method: 'GET' | 'HEAD' | 'PROPFIND';
    signal: AbortSignal;
    headers: Record<string, string>;
    body?: string;
    label?: string;
    maxRedirects?: number;
    stripAuthOnCrossOrigin?: boolean;
  }
): Promise<PinnedFetchResult> {
  const label = options.label || 'WebDAV 服务器';
  const maxRedirects = options.maxRedirects ?? 4;
  let currentUrl = initialUrl;
  let currentHeaders = { ...options.headers };

  for (let hop = 0; hop <= maxRedirects; hop++) {
    const resolved = await validateAndResolveRemoteUrl(currentUrl, label);
    const agent = createPinnedAgent(resolved.addresses);

    try {
      const attempt = await undiciFetch(resolved.parsedUrl.toString(), {
        method: options.method,
        signal: options.signal,
        redirect: 'manual',
        headers: currentHeaders,
        body: options.body,
        dispatcher: agent as unknown as Dispatcher,
      });

      if (attempt.status >= 300 && attempt.status < 400) {
        await attempt.body?.cancel().catch(() => {});
        await agent.close().catch(() => {});
        const location = attempt.headers.get('location');
        if (!location) {
          throw new Error(`${label}重定向缺少目标地址`);
        }
        const nextUrl = new URL(location, currentUrl);
        if (options.stripAuthOnCrossOrigin && nextUrl.origin !== resolved.parsedUrl.origin) {
          const { Authorization: _dropAuth, authorization: _dropLower, ...rest } = currentHeaders;
          currentHeaders = rest;
        }
        currentUrl = nextUrl.toString();
        continue;
      }

      let closed = false;
      const closeAgent = () => {
        if (closed) return;
        closed = true;
        agent.close().catch(() => {});
      };

      return {
        response: attempt,
        finalUrl: currentUrl,
        closeAgent,
      };
    } catch (err) {
      await agent.close().catch(() => {});
      throw err;
    }
  }

  throw new Error(`${label}重定向次数过多`);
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

export function createWebDavStreamToken(sessionId: string, virtualPath: string): string {
  const normalizedPath = normalizeVirtualPath(virtualPath);
  const payload = Buffer.from(
    JSON.stringify({
      sid: sessionId,
      path: normalizedPath,
      exp: Date.now() + STREAM_TOKEN_TTL_MS,
    }),
    'utf8'
  ).toString('base64url');
  const sig = crypto
    .createHmac('sha256', STREAM_TOKEN_SECRET)
    .update(payload)
    .digest('hex')
    .slice(0, 32);
  return `${payload}.${sig}`;
}

function verifyWebDavStreamToken(token: string): ValidatedStreamToken | null {
  const dotIdx = token.indexOf('.');
  if (dotIdx <= 0) return null;
  const payload = token.slice(0, dotIdx);
  const sig = token.slice(dotIdx + 1);
  if (!payload || sig.length !== 32) return null;

  const expected = crypto
    .createHmac('sha256', STREAM_TOKEN_SECRET)
    .update(payload)
    .digest('hex')
    .slice(0, 32);
  const a = Buffer.from(expected, 'utf8');
  const b = Buffer.from(sig, 'utf8');
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
    return null;
  }

  try {
    const parsed = JSON.parse(Buffer.from(payload, 'base64url').toString('utf8')) as {
      sid?: unknown;
      path?: unknown;
      exp?: unknown;
    };
    if (
      typeof parsed.sid !== 'string' ||
      typeof parsed.path !== 'string' ||
      typeof parsed.exp !== 'number'
    ) {
      return null;
    }
    if (Date.now() > parsed.exp) {
      return null;
    }
    return {
      sessionId: parsed.sid,
      path: normalizeVirtualPath(parsed.path),
      exp: parsed.exp,
    };
  } catch {
    return null;
  }
}

function readTextValue(node: unknown): string {
  if (typeof node === 'string') return node.trim();
  if (typeof node === 'number' || typeof node === 'boolean') return String(node);
  if (node && typeof node === 'object' && '#text' in node) {
    const inner = (node as Record<string, unknown>)['#text'];
    return typeof inner === 'string' ? inner.trim() : '';
  }
  return '';
}

function selectPropFromResponse(responseObj: Record<string, unknown>): Record<string, unknown> {
  const propstats = responseObj.propstat;
  const list = Array.isArray(propstats) ? propstats : propstats ? [propstats] : [];
  let fallbackProp: Record<string, unknown> = {};

  for (const item of list) {
    if (!item || typeof item !== 'object') continue;
    const rec = item as Record<string, unknown>;
    const prop =
      rec.prop && typeof rec.prop === 'object' ? (rec.prop as Record<string, unknown>) : null;
    if (!prop) continue;
    if (Object.keys(fallbackProp).length === 0) {
      fallbackProp = prop;
    }
    const statusText = readTextValue(rec.status);
    if (statusText.includes(' 200 ')) {
      return prop;
    }
  }
  return fallbackProp;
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
  const parsed = propfindXmlParser.parse(xml) as {
    multistatus?: { response?: Record<string, unknown>[] };
  };
  const responses = Array.isArray(parsed?.multistatus?.response)
    ? parsed.multistatus.response
    : [];

  const currentFullPath = normalizeVirtualPath(
    `${session.basePath === '/' ? '' : session.basePath}${currentSubPath === '/' ? '' : currentSubPath}`
  );
  const serverRootPathname = new URL(session.serverBaseUrl).pathname.replace(/\/+$/, '');
  const expectedSelfRaw = normalizeVirtualPath(`${serverRootPathname}${currentFullPath}`);

  const folders: WebDavFolderItem[] = [];
  const tracks: WebDavTrack[] = [];

  for (const responseObj of responses) {
    if (!responseObj || typeof responseObj !== 'object') continue;
    const hrefRaw = readTextValue(responseObj.href);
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

    const prop = selectPropFromResponse(responseObj);
    const displayName = readTextValue(prop.displayname);
    const lastSegment = path.basename(decodedHrefPath) || displayName;
    const itemName = displayName || lastSegment;
    if (!itemName || itemName.startsWith('.')) continue;

    const lastModified = readTextValue(prop.getlastmodified) || undefined;
    const resourceType = prop.resourcetype;
    const hasCollection =
      Boolean(resourceType && typeof resourceType === 'object' && 'collection' in resourceType);
    const isFolder = hasCollection || hrefPathname.endsWith('/');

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

      const sizeStr = readTextValue(prop.getcontentlength);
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
        streamToken: createWebDavStreamToken(session.id, relativePath),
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
  let closeAgent: (() => void) | null = null;

  try {
    const result = await fetchWithPinnedSsrf(targetUrl, {
      method: 'PROPFIND',
      signal: controller.signal,
      maxRedirects: 0,
      headers: {
        Authorization: session.authHeader,
        Depth: '1',
        'Content-Type': 'application/xml; charset=utf-8',
        'User-Agent': 'XinghaiFM-WebDAV/1.0',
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
    closeAgent = result.closeAgent;
    const res = result.response;

    if (res.status === 401 || res.status === 403) {
      await res.body?.cancel().catch(() => {});
      throw new Error('WebDAV 认证失败，请检查用户名与密码（部分网盘需使用应用专用密码）');
    }
    if (res.status === 404) {
      await res.body?.cancel().catch(() => {});
      throw new Error('指定的目录路径在 WebDAV 服务器上不存在');
    }
    if (!res.ok && res.status !== 207) {
      await res.body?.cancel().catch(() => {});
      throw new Error(`WebDAV 服务响应异常 (HTTP ${res.status})`);
    }

    const xml = await res.text();
    return parsePropfindXml(xml, session, normalizeVirtualPath(virtualPath));
  } catch (err) {
    if (err instanceof Error && err.name === 'AbortError') {
      throw new Error('连接 WebDAV 服务器超时，请检查服务器地址是否可公网访问');
    }
    if (err instanceof Error && err.message.includes('重定向次数过多')) {
      throw new Error('WebDAV 服务器返回重定向，请填写最终的规范 WebDAV 地址');
    }
    throw err;
  } finally {
    clearTimeout(timer);
    closeAgent?.();
  }
}

function getSessionFromBearer(req: Request): WebDavSession | null {
  const auth = req.headers.authorization || '';
  if (!auth.startsWith('Bearer ')) return null;
  const token = auth.slice(7).trim();
  const session = sessions.get(token);
  if (!session) return null;
  if (Date.now() - session.lastUsedAt > SESSION_TTL_MS) {
    sessions.delete(token);
    return null;
  }
  session.lastUsedAt = Date.now();
  return session;
}

export async function handleWebDavConnect(req: Request, res: Response): Promise<void> {
  const clientIp = getClientIp(req);
  cleanupExpiredSessions(clientIp);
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
    const { parsedUrl } = await validateAndResolveRemoteUrl(serverUrlRaw);
    const normalizedBase = normalizeVirtualPath(basePathRaw);
    const serverBaseUrl = `${parsedUrl.origin}${parsedUrl.pathname.replace(/\/+$/, '')}`;
    const authHeader =
      username || password
        ? `Basic ${Buffer.from(`${username}:${password}`, 'utf8').toString('base64')}`
        : '';

    const tempSession: WebDavSession = {
      id: crypto.randomBytes(24).toString('hex'),
      clientIp,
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

export function handleWebDavStreamToken(req: Request, res: Response): void {
  const session = getSessionFromBearer(req);
  if (!session) {
    res.status(401).json({ error: 'WebDAV 会话已失效，请重新连接曲库' });
    return;
  }

  const body = req.body as Record<string, unknown> | undefined;
  const trackPathRaw = typeof body?.path === 'string' ? body.path : '';
  try {
    const normalizedPath = normalizeVirtualPath(trackPathRaw);
    const dotIdx = normalizedPath.lastIndexOf('.');
    const ext = dotIdx > -1 ? normalizedPath.slice(dotIdx + 1).toLowerCase() : '';
    if (!AUDIO_EXTENSIONS[ext]) {
      res.status(400).json({ error: '不支持的音频格式' });
      return;
    }
    const streamToken = createWebDavStreamToken(session.id, normalizedPath);
    res.setHeader('Cache-Control', 'no-store');
    res.json({ streamToken });
  } catch {
    res.status(400).json({ error: '非法文件路径' });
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
  const streamTokenRaw = typeof req.query.token === 'string' ? req.query.token.trim() : '';
  const verified = verifyWebDavStreamToken(streamTokenRaw);
  if (!verified) {
    res.status(401).json({ error: 'WebDAV 播放凭证无效或已过期' });
    return;
  }

  const session = sessions.get(verified.sessionId);
  if (!session || Date.now() - session.lastUsedAt > SESSION_TTL_MS) {
    if (session) sessions.delete(session.id);
    res.status(401).json({ error: 'WebDAV 会话已过期' });
    return;
  }
  session.lastUsedAt = Date.now();

  let targetUrl: string;
  let ext = '';
  try {
    const normalizedPath = normalizeVirtualPath(verified.path);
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
  let closeAgent: (() => void) | null = null;

  const cleanup = () => {
    clearTimeout(connectTimer);
    controller.abort();
    nodeStream?.destroy();
    closeAgent?.();
  };

  res.on('close', () => {
    if (!res.writableEnded) {
      cleanup();
    } else {
      closeAgent?.();
    }
  });

  const upstreamHeaders: Record<string, string> = {
    'User-Agent': 'XinghaiFM-WebDAV/1.0',
  };
  if (session.authHeader) {
    upstreamHeaders.Authorization = session.authHeader;
  }
  if (typeof req.headers.range === 'string') {
    upstreamHeaders.Range = req.headers.range;
  }

  const isHeadRequest = req.method === 'HEAD';

  try {
    const result = await fetchWithPinnedSsrf(targetUrl, {
      method: isHeadRequest ? 'HEAD' : 'GET',
      signal: controller.signal,
      headers: upstreamHeaders,
      maxRedirects: 4,
      stripAuthOnCrossOrigin: true,
    });
    closeAgent = result.closeAgent;
    const upstream = result.response;

    clearTimeout(connectTimer);

    if (upstream.status === 416) {
      await upstream.body?.cancel().catch(() => {});
      const contentRange = upstream.headers.get('content-range');
      if (contentRange) res.setHeader('Content-Range', contentRange);
      res.status(416).end();
      closeAgent();
      return;
    }

    if (!upstream.ok && upstream.status !== 206) {
      await upstream.body?.cancel().catch(() => {});
      res.status(upstream.status === 401 ? 401 : 502).json({ error: '音频文件读取失败' });
      closeAgent();
      return;
    }

    res.status(upstream.status);
    res.setHeader('Content-Type', AUDIO_EXTENSIONS[ext] || 'audio/mpeg');
    res.setHeader('X-Content-Type-Options', 'nosniff');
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
      closeAgent();
      return;
    }

    if (!upstream.body) {
      res.status(502).end();
      closeAgent();
      return;
    }

    nodeStream = Readable.fromWeb(
      upstream.body as unknown as import('stream/web').ReadableStream
    );
    nodeStream.on('error', () => {
      closeAgent?.();
      if (!res.headersSent) res.status(502).end();
      else res.end();
    });
    nodeStream.on('end', () => {
      closeAgent?.();
    });
    nodeStream.pipe(res);
  } catch {
    clearTimeout(connectTimer);
    closeAgent?.();
    if (!res.headersSent) {
      res.status(504).json({ error: 'WebDAV 音频流连接超时' });
    }
  }
}
