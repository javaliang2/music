package com.xinghaifm.radio.data

import android.content.Context
import android.net.Uri
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.LyricLine
import com.xinghaifm.radio.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class ParsedAudioTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val replayGainTrackDb: Float? = null,
    val embeddedLyrics: String? = null,
    val embeddedArtworkBytes: ByteArray? = null,
)

data class LyricsLoadResult(
    val lines: List<LyricLine> = emptyList(),
    val sourceLabel: String? = null,
)

class AudioTagAndLyricsHelper(private val context: Context) {

    private val lyricsCacheFolder: File = File(context.cacheDir, "track_lyrics").apply {
        if (!exists()) mkdirs()
    }

    private val failedNetworkKeys = ConcurrentHashMap.newKeySet<String>()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun cacheStats(): Pair<Int, Long> {
        val files = lyricsCacheFolder.listFiles()?.filter { it.isFile && it.length() > MIN_LYRICS_CACHE_BYTES } ?: emptyList()
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache() {
        failedNetworkKeys.clear()
        lyricsCacheFolder.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    fun resetNegativeCache() {
        failedNetworkKeys.clear()
    }

    suspend fun loadLyricsForTrack(
        track: AudioTrack,
        inlineLyrics: String? = null,
        allowNetwork: Boolean = true,
        forceRefresh: Boolean = false,
    ): LyricsLoadResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            readLocalOrEmbeddedLyrics(track, inlineLyrics)?.let { return@withContext it }
        }

        // 3. Disk cache for previously matched online lyrics
        val key = trackLyricsCacheKey(track)
        val cacheFile = File(lyricsCacheFolder, "lrc_$key.txt")
        val now = System.currentTimeMillis()
        if (!forceRefresh &&
            cacheFile.exists() &&
            cacheFile.length() > MIN_LYRICS_CACHE_BYTES &&
            (now - cacheFile.lastModified()) <= LYRICS_CACHE_TTL_MS
        ) {
            val decoded = runCatching { decodeCachedPayload(cacheFile.readText(StandardCharsets.UTF_8)) }.getOrNull()
            if (decoded != null) {
                val parsed = parseLyricsAnyFormat(decoded.second)
                if (parsed.isNotEmpty()) {
                    return@withContext LyricsLoadResult(parsed, decoded.first ?: "缓存歌词")
                }
            }
        }

        if (!allowNetwork) {
            return@withContext LyricsLoadResult()
        }
        if (!forceRefresh && key in failedNetworkKeys) {
            return@withContext LyricsLoadResult()
        }

        // 4. Online fallback lookup (LRCLIB synced LRC -> Lyrics.ovh plain lyrics)
        val cleanTitle = cleanTrackMetadataForSearch(track.title)
        val cleanArtist = cleanTrackMetadataForSearch(track.artist)
        val cleanAlbum = cleanTrackMetadataForSearch(track.album)
        if (!isSearchableLyricsQuery(cleanTitle, cleanArtist)) {
            failedNetworkKeys.add(key)
            return@withContext if (forceRefresh) {
                readLocalOrEmbeddedLyrics(track, inlineLyrics) ?: LyricsLoadResult()
            } else {
                LyricsLoadResult()
            }
        }

        val fetched = fetchFromLrcLib(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            durationMs = track.durationMs,
        ) ?: fetchFromLyricsOvh(
            title = cleanTitle,
            artist = cleanArtist,
        )

        if (fetched != null) {
            val (rawText, sourceLabel, isInstrumental) = fetched
            if (isInstrumental) {
                return@withContext LyricsLoadResult(
                    lines = listOf(LyricLine(timeMs = -1L, text = "纯音乐 · 请欣赏")),
                    sourceLabel = sourceLabel,
                )
            }
            val parsed = parseLyricsAnyFormat(rawText)
            if (parsed.isNotEmpty()) {
                failedNetworkKeys.remove(key)
                writeLyricsCache(cacheFile, sourceLabel, rawText)
                return@withContext LyricsLoadResult(parsed, sourceLabel)
            }
        }

        failedNetworkKeys.add(key)
        if (forceRefresh) {
            readLocalOrEmbeddedLyrics(track, inlineLyrics) ?: LyricsLoadResult()
        } else {
            LyricsLoadResult()
        }
    }

    private suspend fun readLocalOrEmbeddedLyrics(
        track: AudioTrack,
        inlineLyrics: String? = null,
    ): LyricsLoadResult? {
        val lrcUri = track.lrcUri
        if (!lrcUri.isNullOrBlank()) {
            val sidecarText = readTextFromUri(lrcUri)
            if (!sidecarText.isNullOrBlank()) {
                val parsed = parseLyricsAnyFormat(sidecarText)
                if (parsed.isNotEmpty()) {
                    return LyricsLoadResult(parsed, "本地 .lrc")
                }
            }
        }
        val rawEmbedded = inlineLyrics ?: readHeaderTags(track)?.embeddedLyrics
        if (!rawEmbedded.isNullOrBlank()) {
            val parsed = parseLyricsAnyFormat(rawEmbedded)
            if (parsed.isNotEmpty()) {
                return LyricsLoadResult(parsed, "内嵌歌词")
            }
        }
        return null
    }

    private data class FetchedLyrics(
        val rawText: String,
        val sourceLabel: String,
        val isInstrumental: Boolean = false,
    )

    private fun fetchFromLrcLib(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): FetchedLyrics? {
        val primaryArtist = extractPrimaryArtist(artist)
        val durationSec = (durationMs / 1000L).toInt()

        // Step A: Exact /api/get when both title and artist are present
        if (title.isNotBlank() && primaryArtist.isNotBlank()) {
            val url = buildString {
                append("https://lrclib.net/api/get?track_name=")
                append(encodeUrlComponent(title))
                append("&artist_name=")
                append(encodeUrlComponent(primaryArtist))
                if (album.isNotBlank()) {
                    append("&album_name=")
                    append(encodeUrlComponent(album))
                }
                if (durationSec in 20..3600) {
                    append("&duration=")
                    append(durationSec)
                }
            }
            val exactObj = executeJsonGet(url)?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (exactObj != null) {
                extractLrcLibResult(exactObj)?.let { return it }
            }
        }

        // Step B: Fuzzy /api/search sorted by metadata & duration match + synced preference
        val searchUrls = buildList {
            if (title.isNotBlank() && primaryArtist.isNotBlank()) {
                add(
                    "https://lrclib.net/api/search?track_name=${encodeUrlComponent(title)}&artist_name=${encodeUrlComponent(primaryArtist)}"
                )
                add("https://lrclib.net/api/search?q=${encodeUrlComponent("$primaryArtist $title")}")
            } else if (title.isNotBlank()) {
                add("https://lrclib.net/api/search?q=${encodeUrlComponent(title)}")
            }
        }.distinct()

        val normTitle = title.lowercase()
        val normArtist = primaryArtist.lowercase()
        val normAlbum = album.lowercase()
        val minRequiredScore = if (normArtist.isNotBlank()) 6 else 4

        for (searchUrl in searchUrls) {
            val body = executeJsonGet(searchUrl) ?: continue
            val arr = runCatching { JSONArray(body) }.getOrNull() ?: continue
            var bestCandidate: FetchedLyrics? = null
            var bestScore = Int.MIN_VALUE

            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val extracted = extractLrcLibResult(item) ?: continue

                val resTrack = item.optString("trackName").lowercase()
                val resArtist = item.optString("artistName").lowercase()
                val resAlbum = item.optString("albumName").lowercase()
                val resDur = item.optDouble("duration", -1.0)

                var score = 0
                val titleMatched = normTitle.isNotBlank() &&
                    (resTrack.contains(normTitle) || normTitle.contains(resTrack))
                if (!titleMatched) continue
                score += if (resTrack == normTitle) 5 else 3

                if (normArtist.isNotBlank()) {
                    if (resArtist.contains(normArtist) || normArtist.contains(resArtist)) {
                        score += if (resArtist == normArtist) 6 else 4
                    } else {
                        score -= 4
                    }
                }
                if (normAlbum.isNotBlank() && (resAlbum.contains(normAlbum) || normAlbum.contains(resAlbum))) {
                    score += 2
                }
                if (durationSec > 0 && resDur > 0) {
                    val diff = abs(resDur - durationSec)
                    if (diff <= 6.0) score += 3
                    else if (diff > 25.0) score -= 4
                }
                if (item.optString("syncedLyrics").isNotBlank()) {
                    score += 4
                }

                if (score >= minRequiredScore && score > bestScore) {
                    bestScore = score
                    bestCandidate = extracted
                }
            }
            if (bestCandidate != null) return bestCandidate
        }
        return null
    }

    private fun extractLrcLibResult(obj: JSONObject): FetchedLyrics? {
        val synced = obj.optString("syncedLyrics").trim()
        if (synced.isNotBlank() && parseLrcText(synced).isNotEmpty()) {
            return FetchedLyrics(rawText = synced, sourceLabel = "LRCLIB 同步")
        }
        val plain = obj.optString("plainLyrics").trim()
        if (plain.isNotBlank()) {
            return FetchedLyrics(rawText = plain, sourceLabel = "LRCLIB 在线")
        }
        if (obj.optBoolean("instrumental", false)) {
            return FetchedLyrics(rawText = "", sourceLabel = "LRCLIB · 纯音乐", isInstrumental = true)
        }
        return null
    }

    private fun fetchFromLyricsOvh(title: String, artist: String): FetchedLyrics? {
        val primaryArtist = extractPrimaryArtist(artist)
        if (primaryArtist.isBlank() || title.isBlank()) return null
        val url = "https://api.lyrics.ovh/v1/${encodeUrlComponent(primaryArtist)}/${encodeUrlComponent(title)}"
        val body = executeJsonGet(url) ?: return null
        val lyrics = runCatching { JSONObject(body).optString("lyrics").trim() }.getOrNull()
        if (lyrics.isNullOrBlank()) return null
        return FetchedLyrics(rawText = lyrics, sourceLabel = "Lyrics.ovh")
    }

    private fun executeJsonGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", LYRICS_USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeLyricsCache(file: File, sourceLabel: String, rawText: String) {
        runCatching {
            val payload = "$CACHE_SOURCE_PREFIX$sourceLabel\n$rawText"
            val tmp = File(lyricsCacheFolder, "${file.name}.tmp")
            tmp.writeText(payload, StandardCharsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun decodeCachedPayload(text: String): Pair<String?, String> {
        val firstNewline = text.indexOf('\n')
        return if (firstNewline > 0 && text.startsWith(CACHE_SOURCE_PREFIX)) {
            val src = text.substring(CACHE_SOURCE_PREFIX.length, firstNewline).trim().takeIf { it.isNotEmpty() }
            val body = text.substring(firstNewline + 1)
            src to body
        } else {
            null to text
        }
    }

    private fun parseLyricsAnyFormat(raw: String): List<LyricLine> {
        val synced = parseLrcText(raw)
        if (synced.isNotEmpty()) return synced
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith(CACHE_SOURCE_PREFIX) }
            .map { LyricLine(timeMs = -1L, text = it) }
            .toList()
    }

    private fun trackLyricsCacheKey(track: AudioTrack): String {
        val cleanTitle = cleanTrackMetadataForSearch(track.title).lowercase()
        val cleanArtist = extractPrimaryArtist(cleanTrackMetadataForSearch(track.artist)).lowercase()
        val identity = when {
            cleanArtist.isNotBlank() && cleanTitle.isNotBlank() -> "lrc:$cleanArtist|$cleanTitle"
            cleanTitle.isNotBlank() -> "lrc_t:$cleanTitle"
            else -> "lrc_id:${track.id}"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(StandardCharsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun extractPrimaryArtist(artist: String): String {
        if (artist.isBlank()) return ""
        return artist
            .split(Regex("""\s*[/、&,]\s*|\s+feat\.?\s+|\s+ft\.?\s+""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
    }

    private fun isSearchableLyricsQuery(title: String, artist: String): Boolean {
        if (title.length < 2) return false
        val lower = title.lowercase()
        val genericPrefixes = listOf("track", "audio", "recording", "voice", "rec_", "sound", "test")
        if (artist.isBlank() && genericPrefixes.any { lower.startsWith(it) && lower.length <= 12 }) {
            return false
        }
        return true
    }

    private fun encodeUrlComponent(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    suspend fun readHeaderTags(track: AudioTrack): ParsedAudioTags? = withContext(Dispatchers.IO) {
        var bytes = readHeaderBytes(track, maxBytes = INITIAL_TAG_HEADER_BYTES) ?: return@withContext null
        if (bytes.size < 10) return@withContext null

        val isId3 = bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        val isFlac = bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()

        if (bytes.size >= INITIAL_TAG_HEADER_BYTES) {
            if (isId3) {
                val declaredEnd = (10 + readSyncSafeInt(bytes, 6)).coerceAtMost(MAX_TAG_HEADER_BYTES)
                if (declaredEnd > bytes.size) {
                    bytes = readHeaderBytes(track, maxBytes = declaredEnd) ?: bytes
                }
            } else if (isFlac && !hasCompleteFlacMetadata(bytes)) {
                bytes = readHeaderBytes(track, maxBytes = MAX_TAG_HEADER_BYTES) ?: bytes
            }
        }

        return@withContext when {
            isId3 -> parseId3v2Tags(bytes)
            isFlac -> parseFlacTags(bytes)
            else -> null
        }
    }

    private fun hasCompleteFlacMetadata(bytes: ByteArray): Boolean {
        var pos = 4
        while (pos + 4 <= bytes.size) {
            val headerByte = bytes[pos].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            if (length < 0 || pos + length > bytes.size) return false
            pos += length
            if (isLast) return true
        }
        return false
    }

    private fun readHeaderBytes(track: AudioTrack, maxBytes: Int): ByteArray? {
        return try {
            if (track.source == TrackSource.LOCAL) {
                context.contentResolver.openInputStream(Uri.parse(track.uri))?.use { stream ->
                    readUpTo(stream, maxBytes)
                }
            } else {
                val reqBuilder = Request.Builder()
                    .url(track.uri)
                    .header("Range", "bytes=0-${maxBytes - 1}")
                    .header("User-Agent", "XinghaiFM-Android/${BuildConfig.VERSION_NAME}")
                WebDavAuthHolder.authHeaderForUrl(track.uri)?.let { auth ->
                    reqBuilder.header("Authorization", auth)
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) return null
                    resp.body?.byteStream()?.use { stream ->
                        readUpTo(stream, maxBytes)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun readTextFromUri(uriStr: String): String? {
        return try {
            if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                val reqBuilder = Request.Builder()
                    .url(uriStr)
                    .header("User-Agent", "XinghaiFM-Android/${BuildConfig.VERSION_NAME}")
                WebDavAuthHolder.authHeaderForUrl(uriStr)?.let { auth ->
                    reqBuilder.header("Authorization", auth)
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val raw = resp.body?.bytes() ?: return null
                    decodeTextBytesAuto(raw)
                }
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                    val raw = readUpTo(stream, 256 * 1024)
                    decodeTextBytesAuto(raw)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeTextBytesAuto(raw: ByteArray): String {
        if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) {
            return String(raw, 3, raw.size - 3, StandardCharsets.UTF_8)
        }
        if (raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) {
            return String(raw, 2, raw.size - 2, StandardCharsets.UTF_16LE)
        }
        if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) {
            return String(raw, 2, raw.size - 2, StandardCharsets.UTF_16BE)
        }
        val utf8 = String(raw, StandardCharsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(raw, Charset.forName("GB18030")) }.getOrDefault(utf8)
    }

    private fun parseId3v2Tags(bytes: ByteArray): ParsedAudioTags? {
        if (bytes.size < 10) return null
        val majorVersion = bytes[3].toInt() and 0xFF
        if (majorVersion < 2 || majorVersion > 4) return null
        val flags = bytes[5].toInt() and 0xFF
        val tagSize = readSyncSafeInt(bytes, 6)
        val endPos = minOf(bytes.size, 10 + tagSize)
        var pos = 10

        // Skip extended header if present (v2.3 / v2.4)
        if ((flags and 0x40) != 0 && pos + 4 <= endPos) {
            val extSize = if (majorVersion == 4) readSyncSafeInt(bytes, pos) else readIntBE(bytes, pos) + 4
            pos += extSize.coerceAtLeast(4)
        }

        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var replayGainDb: Float? = null
        var lyrics: String? = null
        var artwork: ByteArray? = null

        val headerSize = if (majorVersion == 2) 6 else 10
        while (pos + headerSize <= endPos) {
            if (bytes[pos] == 0.toByte()) break
            val frameId: String
            val frameSize: Int
            if (majorVersion == 2) {
                frameId = String(bytes, pos, 3, StandardCharsets.ISO_8859_1)
                frameSize = ((bytes[pos + 3].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 4].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 5].toInt() and 0xFF)
                pos += 6
            } else {
                frameId = String(bytes, pos, 4, StandardCharsets.ISO_8859_1)
                frameSize = if (majorVersion == 4) readSyncSafeInt(bytes, pos + 4) else readIntBE(bytes, pos + 4)
                pos += 10
            }
            if (frameSize <= 0 || pos + frameSize > bytes.size) break
            val payloadEnd = pos + frameSize

            when (frameId) {
                "TIT2", "TT2" -> title = decodeId3TextFrame(bytes, pos, payloadEnd)?.takeIf { it.isNotBlank() }
                "TPE1", "TP1" -> artist = decodeId3TextFrame(bytes, pos, payloadEnd)?.takeIf { it.isNotBlank() }
                "TALB", "TAL" -> album = decodeId3TextFrame(bytes, pos, payloadEnd)?.takeIf { it.isNotBlank() }
                "TXXX", "TXX" -> {
                    val pair = decodeId3DescriptionValue(bytes, pos, payloadEnd)
                    if (pair != null && pair.first.equals("REPLAYGAIN_TRACK_GAIN", ignoreCase = true)) {
                        replayGainDb = parseReplayGainDb(pair.second)
                    }
                }
                "USLT", "ULT" -> {
                    if (lyrics == null) {
                        lyrics = decodeUsltFrame(bytes, pos, payloadEnd)?.takeIf { it.isNotBlank() }
                    }
                }
                "APIC", "PIC" -> {
                    if (artwork == null) {
                        artwork = extractApicBytes(bytes, pos, payloadEnd, isV2 = majorVersion == 2)
                    }
                }
            }
            pos = payloadEnd
        }

        return ParsedAudioTags(
            title = title,
            artist = artist,
            album = album,
            replayGainTrackDb = replayGainDb,
            embeddedLyrics = lyrics,
            embeddedArtworkBytes = artwork,
        )
    }

    private fun parseFlacTags(bytes: ByteArray): ParsedAudioTags? {
        var pos = 4
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var replayGainDb: Float? = null
        var lyrics: String? = null
        var artwork: ByteArray? = null

        while (pos + 4 <= bytes.size) {
            val headerByte = bytes[pos].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val blockType = headerByte and 0x7F
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            if (length < 0 || pos + length > bytes.size) break
            val blockEnd = pos + length

            if (blockType == 4) { // VORBIS_COMMENT
                var cur = pos
                if (cur + 4 <= blockEnd) {
                    val vendorLen = readIntLE(bytes, cur)
                    cur += 4 + vendorLen.coerceAtLeast(0)
                    if (cur + 4 <= blockEnd) {
                        val commentCount = readIntLE(bytes, cur).coerceIn(0, 512)
                        cur += 4
                        for (i in 0 until commentCount) {
                            if (cur + 4 > blockEnd) break
                            val len = readIntLE(bytes, cur)
                            cur += 4
                            if (len <= 0 || cur + len > blockEnd) break
                            val entry = String(bytes, cur, len, StandardCharsets.UTF_8)
                            cur += len
                            val eq = entry.indexOf('=')
                            if (eq > 0) {
                                val k = entry.substring(0, eq).trim().uppercase()
                                val v = entry.substring(eq + 1).trim()
                                when (k) {
                                    "TITLE" -> if (title == null && v.isNotBlank()) title = v
                                    "ARTIST" -> if (artist == null && v.isNotBlank()) artist = v
                                    "ALBUM" -> if (album == null && v.isNotBlank()) album = v
                                    "REPLAYGAIN_TRACK_GAIN" -> if (replayGainDb == null) replayGainDb = parseReplayGainDb(v)
                                    "LYRICS", "UNSYNCEDLYRICS", "USLT" -> if (lyrics == null && v.isNotBlank()) lyrics = v
                                }
                            }
                        }
                    }
                }
            } else if (blockType == 6 && artwork == null) { // PICTURE
                var cur = pos
                if (cur + 8 <= blockEnd) {
                    cur += 4 // picture type
                    val mimeLen = readIntBE(bytes, cur)
                    cur += 4 + mimeLen.coerceAtLeast(0)
                    if (cur + 4 <= blockEnd) {
                        val descLen = readIntBE(bytes, cur)
                        cur += 4 + descLen.coerceAtLeast(0)
                        cur += 16 // width, height, depth, indexed colors
                        if (cur + 4 <= blockEnd) {
                            val dataLen = readIntBE(bytes, cur)
                            cur += 4
                            if (dataLen > 512 && cur + dataLen <= blockEnd) {
                                artwork = bytes.copyOfRange(cur, cur + dataLen)
                            }
                        }
                    }
                }
            }

            pos = blockEnd
            if (isLast) break
        }

        return ParsedAudioTags(
            title = title,
            artist = artist,
            album = album,
            replayGainTrackDb = replayGainDb,
            embeddedLyrics = lyrics,
            embeddedArtworkBytes = artwork,
        )
    }

    private fun decodeId3TextFrame(bytes: ByteArray, start: Int, end: Int): String? {
        if (start >= end) return null
        val encoding = bytes[start].toInt() and 0xFF
        return decodeId3String(bytes, start + 1, end, encoding)?.trim('\u0000', ' ')
    }

    private fun decodeId3DescriptionValue(bytes: ByteArray, start: Int, end: Int): Pair<String, String>? {
        if (start + 1 >= end) return null
        val encoding = bytes[start].toInt() and 0xFF
        val sep = findNullTerminator(bytes, start + 1, end, encoding) ?: return null
        val step = if (encoding == 1 || encoding == 2) 2 else 1
        val desc = decodeId3String(bytes, start + 1, sep, encoding)?.trim().orEmpty()
        val valueStart = (sep + step).coerceAtMost(end)
        val value = decodeId3String(bytes, valueStart, end, encoding)?.trim('\u0000', ' ').orEmpty()
        return desc to value
    }

    private fun decodeUsltFrame(bytes: ByteArray, start: Int, end: Int): String? {
        if (start + 4 >= end) return null
        val encoding = bytes[start].toInt() and 0xFF
        val sep = findNullTerminator(bytes, start + 4, end, encoding) ?: return null
        val step = if (encoding == 1 || encoding == 2) 2 else 1
        val textStart = (sep + step).coerceAtMost(end)
        return decodeId3String(bytes, textStart, end, encoding)?.trim('\u0000', ' ')
    }

    private fun extractApicBytes(bytes: ByteArray, start: Int, end: Int, isV2: Boolean): ByteArray? {
        if (start + 4 >= end) return null
        val encoding = bytes[start].toInt() and 0xFF
        var cur = start + 1
        if (isV2) {
            cur += 3 // image format
        } else {
            val mimeEnd = findNullTerminator(bytes, cur, end, 0) ?: return null
            cur = mimeEnd + 1
        }
        if (cur >= end) return null
        cur += 1 // picture type
        val descEnd = findNullTerminator(bytes, cur, end, encoding) ?: return null
        val step = if (encoding == 1 || encoding == 2) 2 else 1
        cur = descEnd + step
        if (cur >= end || (end - cur) < 512) return null
        return bytes.copyOfRange(cur, end)
    }

    private fun findNullTerminator(bytes: ByteArray, start: Int, end: Int, encoding: Int): Int? {
        return if (encoding == 1 || encoding == 2) {
            var i = start
            while (i + 1 < end) {
                if (bytes[i] == 0.toByte() && bytes[i + 1] == 0.toByte()) return i
                i += 2
            }
            null
        } else {
            var i = start
            while (i < end) {
                if (bytes[i] == 0.toByte()) return i
                i++
            }
            null
        }
    }

    private fun decodeId3String(bytes: ByteArray, start: Int, end: Int, encoding: Int): String? {
        if (start >= end) return ""
        val len = end - start
        return when (encoding) {
            0 -> String(bytes, start, len, StandardCharsets.ISO_8859_1)
            1 -> String(bytes, start, len, StandardCharsets.UTF_16)
            2 -> String(bytes, start, len, StandardCharsets.UTF_16BE)
            3 -> String(bytes, start, len, StandardCharsets.UTF_8)
            else -> String(bytes, start, len, StandardCharsets.UTF_8)
        }
    }

    private fun parseReplayGainDb(raw: String): Float? {
        val cleaned = raw.lowercase().replace("db", "").trim()
        return cleaned.toFloatOrNull()?.coerceIn(-18f, 12f)
    }

    private fun readSyncSafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun readIntBE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun readIntLE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    companion object {
        private val LYRICS_USER_AGENT = "XinghaiFM-Android/${BuildConfig.VERSION_NAME} (https://github.com)"
        private const val INITIAL_TAG_HEADER_BYTES = 262_144
        private const val MAX_TAG_HEADER_BYTES = 2 * 1024 * 1024
        private const val LYRICS_CACHE_TTL_MS = 30L * 24 * 3600 * 1000
        private const val MIN_LYRICS_CACHE_BYTES = 12L
        private const val CACHE_SOURCE_PREFIX = "#XFM_SRC:"
        private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

        fun parseLrcText(raw: String): List<LyricLine> {
            val result = mutableListOf<LyricLine>()
            raw.lineSequence().forEach { line ->
                val matches = LRC_TAG_REGEX.findAll(line).toList()
                if (matches.isEmpty()) return@forEach
                val text = LRC_TAG_REGEX.replace(line, "").trim()
                if (text.isBlank()) return@forEach
                matches.forEach { m ->
                    val min = m.groupValues[1].toLongOrNull() ?: return@forEach
                    val sec = m.groupValues[2].toLongOrNull() ?: return@forEach
                    val msPart = m.groupValues[3]
                    val ms = when (msPart.length) {
                        0 -> 0L
                        1 -> (msPart.toLongOrNull() ?: 0L) * 100L
                        2 -> (msPart.toLongOrNull() ?: 0L) * 10L
                        else -> (msPart.take(3).toLongOrNull() ?: 0L)
                    }
                    result.add(LyricLine(timeMs = min * 60_000L + sec * 1000L + ms, text = text))
                }
            }
            return result.sortedBy { it.timeMs }
        }
    }
}
