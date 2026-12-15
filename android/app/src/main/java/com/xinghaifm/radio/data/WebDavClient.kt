package com.xinghaifm.radio.data

import android.util.Log
import android.util.Xml
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.WebDavConnection
import com.xinghaifm.radio.model.WebDavEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

object WebDavAuthHolder {
    @Volatile
    private var activeOrigin: String? = null

    @Volatile
    private var activeCredentialHeader: String? = null

    @Volatile
    private var activeAllowCleartextHttp: Boolean = false

    fun setCredentials(
        serverUrl: String,
        username: String,
        password: String,
        allowCleartextHttp: Boolean = false,
    ) {
        val origin = extractOrigin(serverUrl)
        val isCleartext = origin?.startsWith("http://") == true
        if (origin == null || (isCleartext && !allowCleartextHttp)) {
            clear()
            return
        }
        activeOrigin = origin
        activeAllowCleartextHttp = allowCleartextHttp
        activeCredentialHeader = if (username.isNotBlank() || password.isNotBlank()) {
            Credentials.basic(username, password, StandardCharsets.UTF_8)
        } else {
            null
        }
    }

    fun clear() {
        activeOrigin = null
        activeCredentialHeader = null
        activeAllowCleartextHttp = false
    }

    fun authHeaderForUrl(url: String): String? {
        val origin = activeOrigin ?: return null
        val cred = activeCredentialHeader ?: return null
        val targetOrigin = extractOrigin(url) ?: return null
        if (targetOrigin.startsWith("http://") && !activeAllowCleartextHttp) return null
        if (targetOrigin == origin) return cred
        // Allow seamless same-host http -> https upgrade on standard ports
        val originUri = parseOriginUri(origin) ?: return null
        val targetUri = parseOriginUri(targetOrigin) ?: return null
        val isHttpToHttpsUpgrade = originUri.scheme.equals("http", ignoreCase = true) &&
            targetUri.scheme.equals("https", ignoreCase = true) &&
            originUri.host.equals(targetUri.host, ignoreCase = true) &&
            (originUri.port <= 0 || originUri.port == 80) &&
            (targetUri.port <= 0 || targetUri.port == 443)
        return if (isHttpToHttpsUpgrade) cred else null
    }

    private fun parseOriginUri(origin: String): URI? = try {
        URI(origin)
    } catch (_: Exception) {
        null
    }

    private fun extractOrigin(rawUrl: String): String? = try {
        val uri = URI(rawUrl.trim())
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val port = uri.port
        val isDefaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        if (port > 0 && !isDefaultPort) "$scheme://$host:$port" else "$scheme://$host"
    } catch (_: Exception) {
        null
    }
}

class WebDavClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val audioExtensions = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus", "wma", "alac", "ape"
    )

    private data class RawParsedItem(
        val rawHref: String,
        val displayName: String,
        val sizeBytes: Long,
        val isDirectory: Boolean,
    )

    suspend fun listDirectory(
        connection: WebDavConnection,
        relativePath: String,
    ): Result<Pair<String, List<WebDavEntry>>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = normalizeFolderPath(connection.basePath)
            val normalizedRel = normalizeFolderPath(relativePath)
            val serverRoot = connection.serverUrl.trim().trimEnd('/')
            val combinedPath = buildCombinedPath(normalizedBase, normalizedRel)
            val targetUrl = "$serverRoot$combinedPath"

            val (finalUrl, xml) = executePropfindWithRetry(connection, targetUrl)
            val effectiveServerRoot = deriveEffectiveServerRoot(serverRoot, combinedPath, finalUrl)
            val entries = parseMultiStatusXml(
                xml = xml,
                serverRoot = effectiveServerRoot,
                requestFullPath = combinedPath,
                basePath = normalizedBase,
            )
            normalizedRel to entries
        }
    }

    suspend fun listDirectoryRecursive(
        connection: WebDavConnection,
        startPath: String,
        maxDepth: Int = 4,
        maxTracks: Int = 500,
    ): Result<List<AudioTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val collected = mutableListOf<AudioTrack>()
            val queue = ArrayDeque<Pair<String, Int>>()
            val visited = hashSetOf<String>()
            queue.add(normalizeFolderPath(startPath) to 0)

            while (queue.isNotEmpty() && collected.size < maxTracks) {
                val (curPath, depth) = queue.removeFirst()
                if (!visited.add(curPath) || depth > maxDepth) continue
                val (_, entries) = listDirectory(connection, curPath).getOrThrow()
                entries.forEach { entry ->
                    if (entry.isDirectory) {
                        if (depth + 1 <= maxDepth) {
                            queue.add(entry.path to (depth + 1))
                        }
                    } else if (collected.size < maxTracks) {
                        collected.add(entry.toAudioTrack())
                    }
                }
            }
            collected
        }
    }

    private fun deriveEffectiveServerRoot(
        originalServerRoot: String,
        combinedPath: String,
        finalUrl: String,
    ): String {
        return try {
            val finalUri = URI(finalUrl)
            val scheme = finalUri.scheme ?: return originalServerRoot
            val host = finalUri.host ?: return originalServerRoot
            val portPart = if (finalUri.port > 0) ":${finalUri.port}" else ""
            val origin = "$scheme://$host$portPart"
            val finalPath = normalizeSlashPath(finalUri.rawPath.orEmpty(), isDir = true)
            val expectedSuffix = normalizeSlashPath(combinedPath, isDir = true)
            val rootPath = if (expectedSuffix == "/") {
                finalPath.trimEnd('/')
            } else if (finalPath.endsWith(expectedSuffix)) {
                finalPath.removeSuffix(expectedSuffix).trimEnd('/')
            } else {
                URI(originalServerRoot).rawPath.orEmpty().trimEnd('/')
            }
            if (rootPath.isEmpty()) origin else "$origin$rootPath"
        } catch (_: Exception) {
            originalServerRoot
        }
    }

    private suspend fun executePropfindWithRetry(
        connection: WebDavConnection,
        targetUrl: String,
    ): Pair<String, String> {
        val propfindXml = """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop>
                <D:displayname/>
                <D:getcontentlength/>
                <D:getcontenttype/>
                <D:resourcetype/>
              </D:prop>
            </D:propfind>
        """.trimIndent()
        val xmlMediaType = "application/xml; charset=utf-8".toMediaType()

        var lastError: Exception? = null
        for (attempt in 0..2) {
            try {
                var currentUrl = targetUrl
                for (hop in 0..3) {
                    val currentUri = try {
                        URI(currentUrl)
                    } catch (_: Exception) {
                        error("无效的 WebDAV 地址")
                    }
                    val currentScheme = currentUri.scheme?.lowercase()
                    if (currentScheme == "http" && !connection.allowCleartextHttp) {
                        error("安全限制：未授权允许 HTTP 明文传输，拒绝通过 http:// 发送 WebDAV 请求与凭据")
                    }
                    if (currentScheme != "http" && currentScheme != "https") {
                        error("不支持的 WebDAV 协议")
                    }

                    val reqBuilder = Request.Builder()
                        .url(currentUrl)
                        .method("PROPFIND", propfindXml.toRequestBody(xmlMediaType))
                        .header("Depth", "1")
                        .header("User-Agent", "XinghaiFM-Android/${BuildConfig.VERSION_NAME}")

                    if (connection.username.isNotBlank() || connection.password.isNotBlank()) {
                        reqBuilder.header(
                            "Authorization",
                            Credentials.basic(connection.username, connection.password, StandardCharsets.UTF_8)
                        )
                    }

                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.code in setOf(301, 302, 303, 307, 308)) {
                            val location = resp.header("Location")?.trim().orEmpty()
                            if (location.isEmpty()) {
                                error("WebDAV 服务器重定向缺少目标地址")
                            }
                            val nextUri = try {
                                currentUri.resolve(location)
                            } catch (_: Exception) {
                                error("WebDAV 服务器重定向地址无效")
                            }
                            val nextScheme = nextUri.scheme?.lowercase()
                            if (currentScheme == "https" && nextScheme == "http") {
                                error("安全限制：拒绝从 HTTPS 降级重定向到 HTTP")
                            }
                            if (!nextUri.host.equals(currentUri.host, ignoreCase = true)) {
                                error("安全限制：WebDAV 目录请求不支持跨域名重定向")
                            }
                            currentUrl = nextUri.toString()
                            return@use
                        }
                        if (resp.code == 401 || resp.code == 403) {
                            error("WebDAV 认证失败 (${resp.code})，请检查账号或应用专用密码")
                        }
                        if (!resp.isSuccessful && resp.code != 207) {
                            error("WebDAV 服务器返回 HTTP ${resp.code}")
                        }
                        return currentUrl to resp.body?.string().orEmpty()
                    }
                }
                error("WebDAV 服务器重定向次数过多")
            } catch (e: IOException) {
                lastError = e
                if (attempt < 2) delay(350L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("WebDAV 请求超时")
    }

    private fun parseMultiStatusXml(
        xml: String,
        serverRoot: String,
        requestFullPath: String,
        basePath: String,
    ): List<WebDavEntry> {
        if (xml.isBlank()) return emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        val rawItems = mutableListOf<RawParsedItem>()
        var inResponse = false
        var currentTag = ""
        var href = ""
        var displayName = ""
        var contentLength = 0L
        var isCollection = false
        var inResourceType = false

        val serverRootPath = try {
            URI(serverRoot).rawPath.orEmpty().trimEnd('/')
        } catch (_: Exception) {
            ""
        }

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name?.lowercase().orEmpty()
                    currentTag = name
                    when (name) {
                        "response" -> {
                            inResponse = true
                            href = ""
                            displayName = ""
                            contentLength = 0L
                            isCollection = false
                        }
                        "resourcetype" -> if (inResponse) inResourceType = true
                        "collection" -> if (inResponse && inResourceType) isCollection = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "href" -> href += text
                                "displayname" -> displayName += text
                                "getcontentlength" -> contentLength = text.toLongOrNull() ?: 0L
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name?.lowercase().orEmpty()
                    if (name == "resourcetype") inResourceType = false
                    if (name == "response" && inResponse) {
                        inResponse = false
                        if (href.isNotBlank()) {
                            rawItems.add(RawParsedItem(href, displayName, contentLength, isCollection))
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        val originRoot = try {
            val uri = URI(serverRoot)
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            "${uri.scheme}://${uri.host}$portPart"
        } catch (_: Exception) {
            serverRoot
        }

        // Collect sidecar .lrc URLs mapped by lowercase filename without extension
        val lrcMap = mutableMapOf<String, String>()
        rawItems.forEach { raw ->
            if (!raw.isDirectory) {
                val resolvedName = resolveRawName(raw.rawHref, raw.displayName, serverRootPath)
                if (resolvedName.substringAfterLast('.', "").lowercase() == "lrc") {
                    val baseName = resolvedName.substringBeforeLast('.').trim().lowercase()
                    if (baseName.isNotEmpty()) {
                        lrcMap[baseName] = resolveStreamUrl(raw.rawHref, originRoot)
                    }
                }
            }
        }

        val items = mutableListOf<WebDavEntry>()
        rawItems.forEach { raw ->
            val entry = buildEntry(
                rawHref = raw.rawHref,
                displayName = raw.displayName,
                sizeBytes = raw.sizeBytes,
                isDirectory = raw.isDirectory,
                serverRootPath = serverRootPath,
                requestFullPath = requestFullPath,
                basePath = basePath,
                originRoot = originRoot,
                lrcMap = lrcMap,
            )
            if (entry != null) items.add(entry)
        }

        return items.sortedWith(
            compareByDescending<WebDavEntry> { it.isDirectory }
                .thenBy { it.name.lowercase() }
        )
    }

    private fun resolveRawName(rawHref: String, displayName: String, serverRootPath: String): String {
        if (displayName.isNotBlank()) return displayName
        val hrefPath = try {
            if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
                URI(rawHref).rawPath.orEmpty()
            } else {
                rawHref
            }
        } catch (err: Exception) {
            Log.w("WebDavClient", "Failed to parse href URI: $rawHref", err)
            rawHref
        }
        val rel = stripPathPrefix(hrefPath, serverRootPath) ?: hrefPath
        return decodePathSegments(rel).trimEnd('/').substringAfterLast('/')
    }

    private fun resolveStreamUrl(rawHref: String, originRoot: String): String {
        return if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
            rawHref
        } else {
            "$originRoot/${rawHref.trimStart('/')}"
        }
    }

    private fun buildEntry(
        rawHref: String,
        displayName: String,
        sizeBytes: Long,
        isDirectory: Boolean,
        serverRootPath: String,
        requestFullPath: String,
        basePath: String,
        originRoot: String,
        lrcMap: Map<String, String>,
    ): WebDavEntry? {
        if (rawHref.isBlank()) return null
        val hrefPath = try {
            if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
                URI(rawHref).rawPath.orEmpty()
            } else {
                rawHref
            }
        } catch (err: Exception) {
            Log.w("WebDavClient", "Failed to parse entry URI: $rawHref", err)
            rawHref
        }

        val normalizedHrefPath = normalizeSlashPath(hrefPath, isDir = isDirectory)
        val normalizedReqPath = normalizeSlashPath("$serverRootPath$requestFullPath", isDir = true)

        // Skip self directory item returned in Depth: 1 PROPFIND
        if (normalizedHrefPath.trimEnd('/') == normalizedReqPath.trimEnd('/')) {
            return null
        }

        val relFromServer = stripPathPrefix(normalizedHrefPath, serverRootPath) ?: normalizedHrefPath

        val decodedRel = decodePathSegments(relFromServer)
        val basePrefix = if (basePath == "/") "" else basePath.trimEnd('/')
        val appRelativePath = stripPathPrefix(decodedRel, basePrefix) ?: decodedRel

        val fallbackName = decodedRel.trimEnd('/').substringAfterLast('/')
        val resolvedName = displayName.ifBlank { fallbackName }
        if (resolvedName.isBlank() || resolvedName.startsWith(".")) return null

        if (isDirectory) {
            return WebDavEntry(
                id = appRelativePath,
                name = resolvedName,
                path = normalizeFolderPath(appRelativePath),
                isDirectory = true,
            )
        }

        val ext = resolvedName.substringAfterLast('.', "").lowercase()
        if (ext !in audioExtensions) return null

        val cleanTitle = resolvedName.substringBeforeLast('.').trim().ifBlank { resolvedName }
        val parts = cleanTitle.split(" - ", limit = 2)
        val artist = if (parts.size == 2) parts[0].trim() else ""
        val title = if (parts.size == 2) parts[1].trim() else cleanTitle
        val streamUrl = resolveStreamUrl(rawHref, originRoot)
        val lrcUrl = lrcMap[cleanTitle.lowercase()] ?: lrcMap[title.lowercase()]

        return WebDavEntry(
            id = streamUrl,
            name = resolvedName,
            path = appRelativePath,
            isDirectory = false,
            sizeBytes = sizeBytes,
            extension = ext.uppercase(),
            streamUrl = streamUrl,
            title = title,
            artist = artist,
            lrcUrl = lrcUrl,
        )
    }

    private fun normalizeFolderPath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        return "/" + trimmed.trim('/') + "/"
    }

    private fun buildCombinedPath(base: String, rel: String): String {
        val b = base.trim('/')
        val r = rel.trim('/')
        val joined = listOf(b, r).filter { it.isNotEmpty() }.joinToString("/")
        return if (joined.isEmpty()) "/" else "/$joined/"
    }

    private fun normalizeSlashPath(path: String, isDir: Boolean): String {
        val cleaned = "/" + path.trim('/')
        return if (isDir && cleaned != "/") "$cleaned/" else cleaned
    }

    private fun stripPathPrefix(path: String, prefix: String): String? {
        val cleanPrefix = prefix.trimEnd('/')
        if (cleanPrefix.isEmpty() || cleanPrefix == "/") return null
        if (path == cleanPrefix) return "/"
        if (path.startsWith("$cleanPrefix/")) {
            return path.removePrefix(cleanPrefix).ifBlank { "/" }
        }
        return null
    }

    private fun decodePathSegments(path: String): String = try {
        URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    } catch (err: Exception) {
        Log.w("WebDavClient", "Failed to decode WebDAV path segment: $path", err)
        path
    }
}
