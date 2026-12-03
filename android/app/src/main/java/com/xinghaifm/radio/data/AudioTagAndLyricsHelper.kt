package com.xinghaifm.radio.data

import android.content.Context
import android.net.Uri
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.LyricLine
import com.xinghaifm.radio.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class ParsedAudioTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val replayGainTrackDb: Float? = null,
    val embeddedLyrics: String? = null,
    val embeddedArtworkBytes: ByteArray? = null,
)

class AudioTagAndLyricsHelper(private val context: Context) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun loadLyricsForTrack(track: AudioTrack, inlineLyrics: String? = null): List<LyricLine> =
        withContext(Dispatchers.IO) {
            val lrcUri = track.lrcUri
            if (!lrcUri.isNullOrBlank()) {
                val sidecarText = readTextFromUri(lrcUri)
                if (!sidecarText.isNullOrBlank()) {
                    val parsed = parseLrcText(sidecarText)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            val rawEmbedded = inlineLyrics ?: readHeaderTags(track)?.embeddedLyrics
            if (!rawEmbedded.isNullOrBlank()) {
                val parsed = parseLrcText(rawEmbedded)
                if (parsed.isNotEmpty()) return@withContext parsed
                return@withContext rawEmbedded.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .map { LyricLine(timeMs = -1L, text = it) }
            }
            emptyList()
        }

    suspend fun readHeaderTags(track: AudioTrack): ParsedAudioTags? = withContext(Dispatchers.IO) {
        val bytes = readHeaderBytes(track, maxBytes = 262_144) ?: return@withContext null
        if (bytes.size < 10) return@withContext null

        return@withContext when {
            bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte() ->
                parseId3v2Tags(bytes)
            bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() &&
                bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte() ->
                parseFlacTags(bytes)
            else -> null
        }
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
                    .header("User-Agent", "XinghaiFM-Android/1.1.2")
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
                    .header("User-Agent", "XinghaiFM-Android/1.1.2")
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
