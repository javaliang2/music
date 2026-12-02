package com.xinghaifm.radio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xinghaifm.radio.R
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class CoverLocation(
    val key: String,
    val wikiTitle: String,
    @DrawableRes val fallbackRes: Int,
) {
    BEIJING("beijing", "Beijing", R.drawable.cover_beijing),
    SHANGHAI("shanghai", "Shanghai", R.drawable.cover_shanghai),
    GUANGZHOU("guangzhou", "Guangzhou", R.drawable.cover_guangzhou),
    SHENZHEN("shenzhen", "Shenzhen", R.drawable.cover_guangzhou),
    CHENGDU("chengdu", "Chengdu", R.drawable.cover_guangzhou),
    HANGZHOU("hangzhou", "West_Lake", R.drawable.cover_guofeng),
    ANHUI("anhui", "Huangshan", R.drawable.cover_guofeng),
    HONGKONG("hongkong", "Victoria_Peak", R.drawable.cover_hongkong),
    TAIPEI("taipei", "Taipei", R.drawable.cover_taipei),
    TAICHUNG("taichung", "Taichung", R.drawable.cover_taipei),
    TAOYUAN("taoyuan", "Taoyuan_City", R.drawable.cover_taipei),
    MACAU("macau", "Ruins_of_Saint_Paul's", R.drawable.cover_macau),
    SINGAPORE("singapore", "Marina_Bay_Sands", R.drawable.cover_singapore),
    KUALA_LUMPUR("kuala_lumpur", "Kuala_Lumpur", R.drawable.cover_kuala_lumpur),
    SARAWAK("sarawak", "Kuching", R.drawable.cover_kuala_lumpur),
    TORONTO("toronto", "Toronto", R.drawable.cover_north_america),
    VANCOUVER("vancouver", "Vancouver", R.drawable.cover_north_america),
    NEW_YORK("new_york", "New_York_City", R.drawable.cover_north_america),
    SAN_FRANCISCO("san_francisco", "Golden_Gate_Bridge", R.drawable.cover_north_america),
    SYDNEY("sydney", "Sydney_Opera_House", R.drawable.cover_sydney),
    AUCKLAND("auckland", "Auckland", R.drawable.cover_sydney),
    CYPRUS("cyprus", "Nicosia", R.drawable.cover_studio),
    STUDIO("studio", "Global_city", R.drawable.cover_studio),
}

fun resolveCoverLocation(station: RadioStation): CoverLocation {
    when (station.artworkKey) {
        "beijing" -> return CoverLocation.BEIJING
        "shanghai" -> return CoverLocation.SHANGHAI
        "guofeng" -> return CoverLocation.HANGZHOU
        "hongkong" -> return CoverLocation.HONGKONG
        "taipei" -> return CoverLocation.TAIPEI
        "guangzhou" -> return CoverLocation.GUANGZHOU
        "macau" -> return CoverLocation.MACAU
        "singapore" -> return CoverLocation.SINGAPORE
        "kualalumpur" -> return CoverLocation.KUALA_LUMPUR
        "northamerica" -> return CoverLocation.VANCOUVER
        "sydney" -> return CoverLocation.SYDNEY
        "studio" -> return CoverLocation.STUDIO
    }

    val cityLower = station.city.lowercase()
    val nameLower = station.name.lowercase()
    return when {
        cityLower.contains("北京") || cityLower.contains("beijing") -> CoverLocation.BEIJING
        cityLower.contains("上海") || cityLower.contains("shanghai") -> CoverLocation.SHANGHAI
        cityLower.contains("杭州") || cityLower.contains("苏州") ||
            station.genre == GenreCategory.GUOFENG -> CoverLocation.HANGZHOU
        cityLower.contains("安徽") -> CoverLocation.ANHUI
        cityLower.contains("深圳") -> CoverLocation.SHENZHEN
        cityLower.contains("成都") -> CoverLocation.CHENGDU
        cityLower.contains("广州") || cityLower.contains("kwangtung") -> CoverLocation.GUANGZHOU
        cityLower.contains("香港") || cityLower.contains("hong kong") ||
            station.region == RegionCode.HONGKONG -> CoverLocation.HONGKONG
        cityLower.contains("台中") -> CoverLocation.TAICHUNG
        cityLower.contains("桃园") -> CoverLocation.TAOYUAN
        cityLower.contains("台北") || cityLower.contains("taipei") ||
            station.region == RegionCode.TAIWAN -> CoverLocation.TAIPEI
        cityLower.contains("澳门") || station.region == RegionCode.MACAU -> CoverLocation.MACAU
        cityLower.contains("新加坡") || cityLower.contains("singapore") -> CoverLocation.SINGAPORE
        cityLower.contains("bidayuh") -> CoverLocation.SARAWAK
        cityLower.contains("吉隆坡") || cityLower.contains("马来西亚") -> CoverLocation.KUALA_LUMPUR
        cityLower.contains("奥克兰") || cityLower.contains("新西兰") ||
            nameLower.contains("auckland") -> CoverLocation.AUCKLAND
        cityLower.contains("悉尼") || cityLower.contains("澳洲") ||
            nameLower.contains("sydney") || nameLower.contains("melbourne") -> CoverLocation.SYDNEY
        cityLower.contains("多伦多") -> CoverLocation.TORONTO
        cityLower.contains("温哥华") || cityLower.contains("british columbia") ||
            cityLower.contains("加拿大") -> CoverLocation.VANCOUVER
        cityLower.contains("纽约") || cityLower.contains("new york") -> CoverLocation.NEW_YORK
        cityLower.contains("旧金山") || cityLower.contains("california") ||
            cityLower.contains("美国") -> CoverLocation.SAN_FRANCISCO
        cityLower.contains("塞浦路斯") || cityLower.contains("欧洲") -> CoverLocation.CYPRUS
        station.region == RegionCode.AMERICAS_OCEANIA -> CoverLocation.VANCOUVER
        station.region == RegionCode.SOUTHEAST_ASIA -> CoverLocation.SINGAPORE
        station.region == RegionCode.MAINLAND -> CoverLocation.BEIJING
        else -> CoverLocation.STUDIO
    }
}

data class CoverCacheSummary(
    val cachedCount: Int = 0,
    val totalCount: Int = CoverLocation.entries.size,
    val totalBytes: Long = 0L,
)

class CoverCacheManager(context: Context) {

    private val cacheFolder: File = File(context.cacheDir, "station_covers").apply {
        if (!exists()) mkdirs()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun loadDiskCache(): Pair<Map<String, ImageBitmap>, CoverCacheSummary> {
        val result = mutableMapOf<String, ImageBitmap>()
        var bytes = 0L
        CoverLocation.entries.forEach { loc ->
            val file = cacheFileFor(loc)
            if (file.exists() && file.length() > MIN_VALID_BYTES) {
                val bmp = decodeSampledFile(file, MAX_COVER_DIMENSION_PX)
                if (bmp != null) {
                    result[loc.key] = bmp.asImageBitmap()
                    bytes += file.length()
                }
            }
        }
        return result to CoverCacheSummary(
            cachedCount = result.size,
            totalCount = CoverLocation.entries.size,
            totalBytes = bytes,
        )
    }

    fun clearCache(): Pair<Map<String, ImageBitmap>, CoverCacheSummary> {
        cacheFolder.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
        return emptyMap<String, ImageBitmap>() to CoverCacheSummary(
            cachedCount = 0,
            totalCount = CoverLocation.entries.size,
            totalBytes = 0L,
        )
    }

    suspend fun syncMissingCovers(
        stations: List<RadioStation>,
        forceRefresh: Boolean = false,
        onUpdate: (Map<String, ImageBitmap>, CoverCacheSummary) -> Unit,
    ) {
        val now = System.currentTimeMillis()
        val workingMap = if (forceRefresh) {
            mutableMapOf()
        } else {
            loadDiskCache().first.toMutableMap()
        }

        // Order distinct locations by priority in the station list
        val orderedLocations = buildList {
            val seen = mutableSetOf<CoverLocation>()
            stations.forEach { st ->
                val loc = resolveCoverLocation(st)
                if (seen.add(loc)) add(loc)
            }
            CoverLocation.entries.forEach { loc ->
                if (seen.add(loc)) add(loc)
            }
        }

        val toDownload = orderedLocations.filter { loc ->
            if (forceRefresh) return@filter true
            val file = cacheFileFor(loc)
            !file.exists() ||
                file.length() <= MIN_VALID_BYTES ||
                (now - file.lastModified()) > CACHE_TTL_MS ||
                loc.key !in workingMap
        }

        if (toDownload.isEmpty()) {
            onUpdate(workingMap.toMap(), buildSummary(workingMap))
            return
        }

        val resolvedUrls = fetchWikimediaImageUrls(toDownload)
        if (resolvedUrls.isEmpty()) {
            return
        }

        for (loc in toDownload) {
            val imageUrl = resolvedUrls[loc] ?: continue
            val outcome = downloadAndCacheImage(loc, imageUrl)
            when (outcome) {
                is DownloadResult.Success -> {
                    workingMap[loc.key] = outcome.bitmap
                    onUpdate(workingMap.toMap(), buildSummary(workingMap))
                }
                DownloadResult.RateLimited -> {
                    // Respect rate limit cleanly and stop remaining downloads until next launch
                    break
                }
                DownloadResult.Failed -> Unit
            }
            delay(280L)
        }
    }

    private fun buildSummary(map: Map<String, ImageBitmap>): CoverCacheSummary {
        var bytes = 0L
        map.keys.forEach { key ->
            val file = File(cacheFolder, "$key.jpg")
            if (file.exists()) bytes += file.length()
        }
        return CoverCacheSummary(
            cachedCount = map.size,
            totalCount = CoverLocation.entries.size,
            totalBytes = bytes,
        )
    }

    private fun cacheFileFor(loc: CoverLocation): File = File(cacheFolder, "${loc.key}.jpg")

    private fun fetchWikimediaImageUrls(locations: List<CoverLocation>): Map<CoverLocation, String> {
        val result = mutableMapOf<CoverLocation, String>()
        // Query up to 25 titles in a single Wikipedia API batch call
        locations.chunked(25).forEach { chunk ->
            val joinedTitles = chunk.joinToString("|") { it.wikiTitle }
            val encodedTitles = URLEncoder.encode(joinedTitles, "UTF-8")
            val apiUrl =
                "https://en.wikipedia.org/w/api.php?action=query&prop=pageimages&pithumbsize=640&pilicense=any&redirects=1&format=json&titles=$encodedTitles"

            val request = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@forEach
                    val body = response.body?.string() ?: return@forEach
                    val root = JSONObject(body)
                    val query = root.optJSONObject("query") ?: return@forEach

                    // Map normalized & redirected titles back to original requested titles
                    val aliasToCanonical = mutableMapOf<String, String>()
                    chunk.forEach { loc ->
                        aliasToCanonical[loc.wikiTitle] = loc.wikiTitle
                    }

                    val normalized = query.optJSONArray("normalized")
                    if (normalized != null) {
                        for (i in 0 until normalized.length()) {
                            val item = normalized.optJSONObject(i) ?: continue
                            val from = item.optString("from")
                            val to = item.optString("to")
                            if (from.isNotBlank() && to.isNotBlank()) {
                                aliasToCanonical[from] = to
                            }
                        }
                    }

                    val redirects = query.optJSONArray("redirects")
                    if (redirects != null) {
                        val redirectMap = mutableMapOf<String, String>()
                        for (i in 0 until redirects.length()) {
                            val item = redirects.optJSONObject(i) ?: continue
                            val from = item.optString("from")
                            val to = item.optString("to")
                            if (from.isNotBlank() && to.isNotBlank()) {
                                redirectMap[from] = to
                            }
                        }
                        aliasToCanonical.keys.toList().forEach { orig ->
                            var cur = aliasToCanonical[orig] ?: orig
                            repeat(4) {
                                cur = redirectMap[cur] ?: cur
                            }
                            aliasToCanonical[orig] = cur
                        }
                    }

                    val titleToThumb = mutableMapOf<String, String>()
                    val pages = query.optJSONObject("pages")
                    if (pages != null) {
                        val keys = pages.keys()
                        while (keys.hasNext()) {
                            val page = pages.optJSONObject(keys.next()) ?: continue
                            val title = page.optString("title")
                            val thumbUrl = page.optJSONObject("thumbnail")?.optString("source")
                            if (!thumbUrl.isNullOrBlank() &&
                                !thumbUrl.contains(".svg", ignoreCase = true) &&
                                !thumbUrl.contains(".pdf", ignoreCase = true)
                            ) {
                                titleToThumb[title] = thumbUrl
                            }
                        }
                    }

                    chunk.forEach { loc ->
                        val canonical = aliasToCanonical[loc.wikiTitle] ?: loc.wikiTitle
                        val thumb = titleToThumb[canonical]
                            ?: titleToThumb[loc.wikiTitle.replace('_', ' ')]
                        if (!thumb.isNullOrBlank()) {
                            result[loc] = thumb
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep offline / fallback covers silently on network failure
            }
        }
        return result
    }

    private sealed interface DownloadResult {
        data class Success(val bitmap: ImageBitmap) : DownloadResult
        data object RateLimited : DownloadResult
        data object Failed : DownloadResult
    }

    private fun downloadAndCacheImage(loc: CoverLocation, url: String): DownloadResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 429) return DownloadResult.RateLimited
                if (!response.isSuccessful) return DownloadResult.Failed
                val bytes = response.body?.bytes() ?: return DownloadResult.Failed
                if (bytes.size <= MIN_VALID_BYTES) return DownloadResult.Failed

                val bitmap = decodeSampledBytes(bytes, MAX_COVER_DIMENSION_PX)
                    ?: return DownloadResult.Failed

                val targetFile = cacheFileFor(loc)
                val tempFile = File(cacheFolder, "${loc.key}.jpg.tmp")
                val outBytes = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 84, outBytes)
                FileOutputStream(tempFile).use { fos ->
                    fos.write(outBytes.toByteArray())
                    fos.flush()
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                DownloadResult.Success(bitmap.asImageBitmap())
            }
        } catch (_: Exception) {
            DownloadResult.Failed
        }
    }

    private fun decodeSampledFile(file: File, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        while ((width / sample) > maxDim * 2 || (height / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    companion object {
        private const val USER_AGENT = "XinghaiFM-Android/1.0 (https://github.com)"
        private const val CACHE_TTL_MS = 14L * 24 * 3600 * 1000
        private const val MIN_VALID_BYTES = 4_096
        private const val MAX_COVER_DIMENSION_PX = 640
    }
}
