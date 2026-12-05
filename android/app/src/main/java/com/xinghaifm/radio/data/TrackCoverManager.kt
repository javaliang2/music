package com.xinghaifm.radio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

fun trackCoverCacheKey(track: AudioTrack): String {
    val cleanTitle = cleanTrackMetadataForSearch(track.title)
    val cleanArtist = cleanTrackMetadataForSearch(track.artist)
    val cleanAlbum = cleanTrackMetadataForSearch(track.album)

    val identity = when {
        cleanArtist.isNotBlank() && cleanAlbum.isNotBlank() ->
            "alb:${cleanArtist.lowercase()}|${cleanAlbum.lowercase()}"
        cleanArtist.isNotBlank() && cleanTitle.isNotBlank() ->
            "trk:${cleanArtist.lowercase()}|${cleanTitle.lowercase()}"
        cleanTitle.isNotBlank() ->
            "ttl:${cleanTitle.lowercase()}"
        else -> "id:${track.id}"
    }
    return sha256Prefix(identity)
}

internal fun cleanTrackMetadataForSearch(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("""^\d{1,3}[\s._-]+"""), "")
        .replace(Regex("""\[[^\]]*]"""), " ")
        .replace(Regex("""【[^】]*】"""), " ")
        .replace(Regex("""[（(](?:feat\.?|ft\.?|live|remaster(?:ed)?|flac|320k|lossless|hq|sq|现场|伴奏|纯音乐|版)[^)）]*[)）]""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""\s+-\s+(?:live|现场|伴奏).*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

private fun sha256Prefix(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray(StandardCharsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(it) }
}

class TrackCoverManager(private val context: Context) {

    private val cacheFolder: File = File(context.cacheDir, "track_covers").apply {
        if (!exists()) mkdirs()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(9, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val failedNetworkKeys = ConcurrentHashMap.newKeySet<String>()

    fun cacheStats(): Pair<Int, Long> {
        val files = cacheFolder.listFiles()?.filter { it.isFile && it.length() > MIN_VALID_BYTES } ?: emptyList()
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache() {
        failedNetworkKeys.clear()
        cacheFolder.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    fun resetNegativeCache() {
        failedNetworkKeys.clear()
    }

    private val tagHelper = AudioTagAndLyricsHelper(context)

    fun getCachedCoverBytes(track: AudioTrack): ByteArray? {
        val file = cacheFileForKey(trackCoverCacheKey(track))
        if (!file.exists() || file.length() <= MIN_VALID_BYTES) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    suspend fun loadDiskCacheForTracks(tracks: List<AudioTrack>): Map<String, ImageBitmap> =
        withContext(Dispatchers.IO) {
            val map = mutableMapOf<String, ImageBitmap>()
            tracks.forEach { track ->
                val key = trackCoverCacheKey(track)
                if (key in map) return@forEach
                val file = cacheFileForKey(key)
                if (file.exists() && file.length() > MIN_VALID_BYTES) {
                    decodeSampledFile(file, MAX_COVER_PX)?.let { bmp ->
                        map[key] = bmp.asImageBitmap()
                    }
                }
            }
            map
        }

    suspend fun resolveCover(
        track: AudioTrack,
        allowNetwork: Boolean,
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = trackCoverCacheKey(track)
        val cachedFile = cacheFileForKey(key)
        val now = System.currentTimeMillis()

        if (cachedFile.exists() &&
            cachedFile.length() > MIN_VALID_BYTES &&
            (now - cachedFile.lastModified()) <= CACHE_TTL_MS
        ) {
            decodeSampledFile(cachedFile, MAX_COVER_PX)?.let { return@withContext it.asImageBitmap() }
        }

        // 1. Embedded ID3/FLAC artwork (local via MediaMetadataRetriever, WebDAV via header Range request)
        if (track.source == TrackSource.LOCAL) {
            extractEmbeddedArtworkBytes(track.uri)?.let { bytes ->
                saveCompressedBitmap(key, bytes)?.let { return@withContext it }
            }
        } else {
            tagHelper.readHeaderTags(track)?.embeddedArtworkBytes?.let { bytes ->
                saveCompressedBitmap(key, bytes)?.let { return@withContext it }
            }
        }

        if (!allowNetwork || key in failedNetworkKeys) {
            return@withContext null
        }

        val cleanTitle = cleanTrackMetadataForSearch(track.title)
        val cleanArtist = cleanTrackMetadataForSearch(track.artist)
        val cleanAlbum = cleanTrackMetadataForSearch(track.album)

        if (!isSearchableQuery(cleanTitle, cleanArtist, cleanAlbum)) {
            failedNetworkKeys.add(key)
            return@withContext null
        }

        // 2. Primary network source: iTunes Search API (fast, clean square artwork)
        val artworkUrl = searchItunesArtwork(cleanTitle, cleanArtist, cleanAlbum)
            ?: searchMusicBrainzArtwork(cleanTitle, cleanArtist, cleanAlbum)

        if (artworkUrl != null) {
            downloadAndCache(key, artworkUrl)?.let { return@withContext it }
        }

        failedNetworkKeys.add(key)
        null
    }

    private fun isSearchableQuery(title: String, artist: String, album: String): Boolean {
        val primary = title.ifBlank { album }
        if (primary.length < 2 && artist.length < 2) return false
        val lower = primary.lowercase()
        val genericPrefixes = listOf("track", "audio", "recording", "voice", "rec_", "sound", "test")
        if (artist.isBlank() && genericPrefixes.any { lower.startsWith(it) && lower.length <= 12 }) {
            return false
        }
        return true
    }

    private fun extractEmbeddedArtworkBytes(uriString: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uriString))
            retriever.embeddedPicture
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun searchItunesArtwork(
        title: String,
        artist: String,
        album: String,
    ): String? {
        val primaryArtist = artist
            .split(Regex("""\s*[/、&,]\s*|\s+feat\.?\s+|\s+ft\.?\s+""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        val queries = buildList {
            if (primaryArtist.isNotBlank() && album.isNotBlank()) add("$primaryArtist $album")
            if (primaryArtist.isNotBlank() && title.isNotBlank()) add("$primaryArtist $title")
            if (title.isNotBlank()) add(title)
            if (album.isNotBlank() && album != title) add(album)
        }.distinct()

        val normArtist = primaryArtist.lowercase()
        val normTitle = title.lowercase()
        val normAlbum = album.lowercase()
        val minRequiredScore = if (normArtist.isNotBlank() || normTitle.isNotBlank()) 3 else 2

        for (country in listOf("CN", "HK", "US")) {
            for (query in queries.take(2)) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val entity = if (album.isNotBlank() && query == "$primaryArtist $album") "album" else "song"
                val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=$entity&limit=6&country=$country"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .build()

                val hit = try {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        if (body.isBlank()) return@use null
                        val results = JSONObject(body).optJSONArray("results") ?: return@use null
                        var bestUrl: String? = null
                        var bestScore = -1
                        for (i in 0 until results.length()) {
                            val item = results.optJSONObject(i) ?: continue
                            val art100 = item.optString("artworkUrl100")
                            if (!art100.startsWith("https://")) continue

                            val resArtist = item.optString("artistName").lowercase()
                            val resTrack = item.optString("trackName").lowercase()
                            val resAlbum = item.optString("collectionName").lowercase()

                            var score = 0
                            if (normArtist.isNotBlank() && (resArtist.contains(normArtist) || normArtist.contains(resArtist))) {
                                score += 4
                            }
                            if (normTitle.isNotBlank() && (resTrack.contains(normTitle) || normTitle.contains(resTrack))) {
                                score += 3
                            }
                            if (normAlbum.isNotBlank() && (resAlbum.contains(normAlbum) || normAlbum.contains(resAlbum))) {
                                score += 2
                            }
                            if (score >= minRequiredScore && score > bestScore) {
                                bestScore = score
                                bestUrl = art100.replace("100x100bb", "600x600bb")
                            }
                        }
                        bestUrl
                    }
                } catch (_: Exception) {
                    null
                }
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun searchMusicBrainzArtwork(
        title: String,
        artist: String,
        album: String,
    ): String? {
        val luceneParts = buildList {
            if (album.isNotBlank()) add("release:\"${escapeLucene(album)}\"")
            else if (title.isNotBlank()) add("release:\"${escapeLucene(title)}\"")
            if (artist.isNotBlank()) add("artist:\"${escapeLucene(artist)}\"")
        }
        if (luceneParts.isEmpty()) return null

        val encoded = URLEncoder.encode(luceneParts.joinToString(" AND "), "UTF-8")
        val apiUrl = "https://musicbrainz.org/ws/2/release/?query=$encoded&fmt=json&limit=3"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                val releases = JSONObject(body).optJSONArray("releases") ?: return null
                for (i in 0 until releases.length()) {
                    val release = releases.optJSONObject(i) ?: continue
                    val mbid = release.optString("id")
                    if (mbid.isNotBlank()) {
                        return@use "https://coverartarchive.org/release/$mbid/front-500"
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun escapeLucene(text: String): String =
        text.replace("\"", " ").replace(":", " ").trim()

    private fun downloadAndCache(key: String, url: String): ImageBitmap? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                saveCompressedBitmap(key, bytes)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCompressedBitmap(key: String, rawBytes: ByteArray): ImageBitmap? {
        if (rawBytes.size <= MIN_VALID_BYTES) return null
        val bitmap = decodeSampledBytes(rawBytes, MAX_COVER_PX) ?: return null
        val targetFile = cacheFileForKey(key)
        val tempFile = File(cacheFolder, "${targetFile.name}.tmp")
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)
        FileOutputStream(tempFile).use { fos ->
            fos.write(out.toByteArray())
            fos.flush()
        }
        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        return bitmap.asImageBitmap()
    }

    private fun cacheFileForKey(key: String): File = File(cacheFolder, "tc_$key.jpg")

    private fun decodeSampledFile(file: File, maxDim: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
        else {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }
    } catch (_: Exception) {
        null
    }

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
        else {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    } catch (_: Exception) {
        null
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        while ((width / sample) > maxDim * 2 || (height / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    companion object {
        private val USER_AGENT = "XinghaiFM-Android/${BuildConfig.VERSION_NAME} (https://github.com)"
        private const val CACHE_TTL_MS = 30L * 24 * 3600 * 1000
        private const val MIN_VALID_BYTES = 2_048
        private const val MAX_COVER_PX = 512
    }
}
