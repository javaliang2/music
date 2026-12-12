package com.xinghaifm.radio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.R
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class CoverLocation(
    val key: String,
    val wikiTitle: String,
    val commonsQuery: String,
    @DrawableRes val fallbackRes: Int,
) {
    BEIJING("beijing", "Beijing", "Beijing skyline night architecture", R.drawable.cover_beijing),
    SHANGHAI("shanghai", "Shanghai", "Shanghai Bund Lujiazui skyline", R.drawable.cover_shanghai),
    GUANGZHOU("guangzhou", "Guangzhou", "Guangzhou Canton Tower Pearl River", R.drawable.cover_guangzhou),
    SHENZHEN("shenzhen", "Shenzhen", "Shenzhen skyline night city", R.drawable.cover_guangzhou),
    CHENGDU("chengdu", "Chengdu", "Chengdu night cityscape", R.drawable.cover_guangzhou),
    HANGZHOU("hangzhou", "West_Lake", "West Lake Hangzhou pagoda", R.drawable.cover_guofeng),
    SUZHOU("suzhou", "Suzhou", "Suzhou classical garden canal", R.drawable.cover_guofeng),
    ANHUI("anhui", "Huangshan", "Huangshan mountain mist China", R.drawable.cover_guofeng),
    HONGKONG("hongkong", "Victoria_Peak", "Victoria Harbour Hong Kong night", R.drawable.cover_hongkong),
    HONGKONG_NEON("hongkong_neon", "Causeway_Bay", "Hong Kong street neon night", R.drawable.cover_hongkong),
    TAIPEI("taipei", "Taipei", "Taipei 101 skyline twilight", R.drawable.cover_taipei),
    TAIPEI_NIGHT("taipei_night", "Ximending", "Taipei cityscape evening", R.drawable.cover_taipei),
    TAICHUNG("taichung", "Taichung", "Taichung city architecture", R.drawable.cover_taipei),
    TAOYUAN("taoyuan", "Taoyuan_City", "Taiwan coastal sunset landscape", R.drawable.cover_taipei),
    MACAU("macau", "Ruins_of_Saint_Paul's", "Macau Grand Lisboa skyline night", R.drawable.cover_macau),
    SINGAPORE("singapore", "Marina_Bay_Sands", "Singapore Marina Bay skyline night", R.drawable.cover_singapore),
    KUALA_LUMPUR("kuala_lumpur", "Kuala_Lumpur", "Kuala Lumpur Petronas Towers night", R.drawable.cover_kuala_lumpur),
    SARAWAK("sarawak", "Kuching", "Kuching waterfront Sarawak", R.drawable.cover_kuala_lumpur),
    TORONTO("toronto", "Toronto", "Toronto CN Tower skyline night", R.drawable.cover_north_america),
    VANCOUVER("vancouver", "Vancouver", "Vancouver harbour skyline dusk", R.drawable.cover_north_america),
    NEW_YORK("new_york", "New_York_City", "New York Manhattan skyline night", R.drawable.cover_north_america),
    SAN_FRANCISCO("san_francisco", "Golden_Gate_Bridge", "Golden Gate Bridge San Francisco dusk", R.drawable.cover_north_america),
    CALIFORNIA("california", "Los_Angeles", "Los Angeles skyline sunset", R.drawable.cover_north_america),
    SYDNEY("sydney", "Sydney_Opera_House", "Sydney Opera House Harbour night", R.drawable.cover_sydney),
    MELBOURNE("melbourne", "Melbourne", "Melbourne Yarra River skyline", R.drawable.cover_sydney),
    AUCKLAND("auckland", "Auckland", "Auckland Sky Tower harbour", R.drawable.cover_sydney),
    CYPRUS("cyprus", "Nicosia", "Mediterranean coast twilight", R.drawable.cover_studio),
    JAZZ_SCENE("jazz_scene", "Jazz_club", "Saxophone jazz concert stage", R.drawable.cover_shanghai),
    GUOFENG_SCENE("guofeng_scene", "Guzheng", "Chinese classical pavilion lantern", R.drawable.cover_guofeng),
    INDIE_SCENE("indie_scene", "Acoustic_guitar", "Acoustic guitar vinyl record music", R.drawable.cover_taipei),
    NEWS_SCENE("news_scene", "Broadcasting", "Radio broadcast studio microphone", R.drawable.cover_studio),
    STUDIO("studio", "Vinyl_record", "Vinyl turntable warm lighting", R.drawable.cover_studio),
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
        cityLower.contains("苏州") -> CoverLocation.SUZHOU
        cityLower.contains("杭州") -> CoverLocation.HANGZHOU
        cityLower.contains("安徽") -> CoverLocation.ANHUI
        station.genre == GenreCategory.GUOFENG -> CoverLocation.GUOFENG_SCENE
        cityLower.contains("深圳") -> CoverLocation.SHENZHEN
        cityLower.contains("成都") -> CoverLocation.CHENGDU
        cityLower.contains("广州") || cityLower.contains("kwangtung") -> CoverLocation.GUANGZHOU
        cityLower.contains("澳门") || cityLower.contains("macau") -> CoverLocation.MACAU
        cityLower.contains("香港") || cityLower.contains("hong kong") ||
            station.region == RegionCode.HONGKONG -> {
            if (station.genre == GenreCategory.CANTOPOP) CoverLocation.HONGKONG_NEON else CoverLocation.HONGKONG
        }
        cityLower.contains("台中") -> CoverLocation.TAICHUNG
        cityLower.contains("桃园") -> CoverLocation.TAOYUAN
        cityLower.contains("台北") || cityLower.contains("taipei") ||
            station.region == RegionCode.TAIWAN -> {
            if (station.genre == GenreCategory.INDIE) CoverLocation.TAIPEI_NIGHT else CoverLocation.TAIPEI
        }
        cityLower.contains("新加坡") || cityLower.contains("singapore") -> CoverLocation.SINGAPORE
        cityLower.contains("bidayuh") -> CoverLocation.SARAWAK
        cityLower.contains("吉隆坡") || cityLower.contains("马来西亚") -> CoverLocation.KUALA_LUMPUR
        cityLower.contains("奥克兰") || cityLower.contains("新西兰") ||
            nameLower.contains("auckland") -> CoverLocation.AUCKLAND
        cityLower.contains("墨尔本") || nameLower.contains("melbourne") -> CoverLocation.MELBOURNE
        cityLower.contains("悉尼") || cityLower.contains("澳洲") ||
            nameLower.contains("sydney") -> CoverLocation.SYDNEY
        cityLower.contains("多伦多") -> CoverLocation.TORONTO
        cityLower.contains("温哥华") || cityLower.contains("british columbia") ||
            cityLower.contains("加拿大") -> CoverLocation.VANCOUVER
        cityLower.contains("纽约") || cityLower.contains("new york") -> CoverLocation.NEW_YORK
        cityLower.contains("旧金山") -> CoverLocation.SAN_FRANCISCO
        cityLower.contains("california") || cityLower.contains("美国") -> CoverLocation.CALIFORNIA
        cityLower.contains("塞浦路斯") || cityLower.contains("欧洲") -> CoverLocation.CYPRUS
        station.genre == GenreCategory.JAZZ -> CoverLocation.JAZZ_SCENE
        station.genre == GenreCategory.INDIE -> CoverLocation.INDIE_SCENE
        station.genre == GenreCategory.NEWS || station.region == RegionCode.NEWS -> CoverLocation.NEWS_SCENE
        station.region == RegionCode.EUROPE_AMERICAS -> CoverLocation.NEW_YORK
        station.region == RegionCode.AMERICAS_OCEANIA -> CoverLocation.VANCOUVER
        station.region == RegionCode.SOUTHEAST_ASIA -> CoverLocation.SINGAPORE
        station.region == RegionCode.MAINLAND -> CoverLocation.BEIJING
        else -> CoverLocation.STUDIO
    }
}

fun stationCoverKey(stationId: String): String = "st_$stationId"

data class CoverCacheSummary(
    val cachedCount: Int = 0,
    val totalCount: Int = StationCatalog.curatedStations.size,
    val totalBytes: Long = 0L,
)

class CoverCacheManager(context: Context) {

    private val cacheFolder: File = File(context.cacheDir, "station_covers").apply {
        if (!exists()) mkdirs()
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun loadDiskCache(stations: List<RadioStation> = StationCatalog.curatedStations): Pair<Map<String, ImageBitmap>, CoverCacheSummary> {
        val result = mutableMapOf<String, ImageBitmap>()
        var bytes = 0L

        CoverLocation.entries.forEach { loc ->
            val file = cacheFileForKey(loc.key)
            if (file.exists() && file.length() > MIN_VALID_BYTES) {
                decodeSampledFile(file, MAX_COVER_DIMENSION_PX)?.let { bmp ->
                    result[loc.key] = bmp.asImageBitmap()
                    bytes += file.length()
                }
            }
        }

        var stationCached = 0
        stations.forEach { st ->
            val key = stationCoverKey(st.id)
            val file = cacheFileForKey(key)
            if (file.exists() && file.length() > MIN_VALID_BYTES) {
                decodeSampledFile(file, MAX_COVER_DIMENSION_PX)?.let { bmp ->
                    result[key] = bmp.asImageBitmap()
                    bytes += file.length()
                    stationCached += 1
                }
            }
        }

        return result to CoverCacheSummary(
            cachedCount = stationCached,
            totalCount = stations.size,
            totalBytes = bytes,
        )
    }

    fun getCachedCoverBytes(station: RadioStation): ByteArray? {
        val stFile = cacheFileForKey(stationCoverKey(station.id))
        if (stFile.exists() && stFile.length() > MIN_VALID_BYTES) {
            return runCatching { stFile.readBytes() }.getOrNull()
        }
        val locFile = cacheFileForKey(resolveCoverLocation(station).key)
        if (locFile.exists() && locFile.length() > MIN_VALID_BYTES) {
            return runCatching { locFile.readBytes() }.getOrNull()
        }
        return null
    }

    fun clearCache(totalStations: Int = StationCatalog.curatedStations.size): Pair<Map<String, ImageBitmap>, CoverCacheSummary> {
        cacheFolder.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
        return emptyMap<String, ImageBitmap>() to CoverCacheSummary(
            cachedCount = 0,
            totalCount = totalStations,
            totalBytes = 0L,
        )
    }

    suspend fun syncMissingCovers(
        stations: List<RadioStation>,
        forceRefresh: Boolean = false,
        onUpdate: (Map<String, ImageBitmap>, CoverCacheSummary) -> Unit,
    ) = coroutineScope {
        val now = System.currentTimeMillis()
        val workingMap = if (forceRefresh) {
            mutableMapOf()
        } else {
            loadDiskCache(stations).first.toMutableMap()
        }

        // Determine which per-station covers & location fallbacks need fetching
        val missingStations = stations.filter { st ->
            val key = stationCoverKey(st.id)
            if (forceRefresh) return@filter true
            val file = cacheFileForKey(key)
            !file.exists() ||
                file.length() <= MIN_VALID_BYTES ||
                (now - file.lastModified()) > CACHE_TTL_MS ||
                key !in workingMap
        }

        val missingLocations = CoverLocation.entries.filter { loc ->
            if (forceRefresh) return@filter true
            val file = cacheFileForKey(loc.key)
            !file.exists() ||
                file.length() <= MIN_VALID_BYTES ||
                (now - file.lastModified()) > CACHE_TTL_MS ||
                loc.key !in workingMap
        }

        if (missingStations.isEmpty() && missingLocations.isEmpty()) {
            onUpdate(workingMap.toMap(), buildSummary(workingMap, stations))
            return@coroutineScope
        }

        // 1. Fetch Wikipedia landmark thumbnails for every CoverLocation
        val wikiLocationUrls = fetchWikimediaPageImages(CoverLocation.entries.toList())

        // 2. Fetch diverse Wikimedia Commons photo pools per active CoverLocation query
        val neededLocations = (missingStations.map { resolveCoverLocation(it) } + missingLocations).distinct()
        val commonsPools = mutableMapOf<CoverLocation, List<String>>()

        neededLocations.chunked(3).forEach { batch ->
            val fetched = batch.map { loc ->
                async(Dispatchers.IO) {
                    loc to fetchCommonsImagePool(loc.commonsQuery, limit = 12)
                }
            }.awaitAll()
            fetched.forEach { (loc, urls) ->
                if (urls.isNotEmpty()) {
                    commonsPools[loc] = urls
                }
            }
            delay(150L)
        }

        // Global fallback pool combining all discovered photography
        val globalPool = (commonsPools.values.flatten() + wikiLocationUrls.values).distinct()

        // Download fallback location covers first
        for (loc in missingLocations) {
            val url = commonsPools[loc]?.firstOrNull() ?: wikiLocationUrls[loc] ?: continue
            when (val res = downloadAndCacheImage(loc.key, url)) {
                is DownloadResult.Success -> {
                    workingMap[loc.key] = res.bitmap
                    onUpdate(workingMap.toMap(), buildSummary(workingMap, stations))
                }
                DownloadResult.RateLimited -> break
                DownloadResult.Failed -> Unit
            }
            delay(120L)
        }

        // Download unique per-station covers in small concurrent batches
        var rateLimited = false
        missingStations.chunked(3).forEach { batch ->
            if (rateLimited) return@forEach
            val results = batch.mapIndexed { idx, st ->
                async(Dispatchers.IO) {
                    val loc = resolveCoverLocation(st)
                    val locPool = commonsPools[loc].orEmpty()
                    val candidateUrl = when {
                        locPool.isNotEmpty() -> {
                            val pick = abs(st.id.hashCode() + idx) % locPool.size
                            locPool[pick]
                        }
                        wikiLocationUrls[loc] != null -> wikiLocationUrls[loc]!!
                        globalPool.isNotEmpty() -> {
                            val pick = abs(st.id.hashCode()) % globalPool.size
                            globalPool[pick]
                        }
                        else -> null
                    }
                    if (candidateUrl == null) {
                        st to DownloadResult.Failed
                    } else {
                        st to downloadAndCacheImage(stationCoverKey(st.id), candidateUrl)
                    }
                }
            }.awaitAll()

            var anySuccess = false
            results.forEach { (st, outcome) ->
                when (outcome) {
                    is DownloadResult.Success -> {
                        workingMap[stationCoverKey(st.id)] = outcome.bitmap
                        anySuccess = true
                    }
                    DownloadResult.RateLimited -> {
                        rateLimited = true
                    }
                    DownloadResult.Failed -> Unit
                }
            }
            if (anySuccess) {
                onUpdate(workingMap.toMap(), buildSummary(workingMap, stations))
            }
            delay(180L)
        }
    }

    private fun buildSummary(map: Map<String, ImageBitmap>, stations: List<RadioStation>): CoverCacheSummary {
        var bytes = 0L
        map.keys.forEach { key ->
            val file = cacheFileForKey(key)
            if (file.exists()) bytes += file.length()
        }
        val stationCount = stations.count { stationCoverKey(it.id) in map }
        return CoverCacheSummary(
            cachedCount = stationCount,
            totalCount = stations.size,
            totalBytes = bytes,
        )
    }

    private fun cacheFileForKey(key: String): File {
        val safeKey = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(cacheFolder, "$safeKey.jpg")
    }

    private fun fetchCommonsImagePool(queryText: String, limit: Int): List<String> {
        val encoded = URLEncoder.encode("$queryText filetype:bitmap", "UTF-8")
        val apiUrl =
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=$limit&prop=imageinfo&iiprop=url|mime&iiurlwidth=640&format=json&gsrsearch=$encoded"

        val request = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
                val urls = mutableListOf<String>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = info.optString("mime").lowercase()
                    if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") continue
                    val thumbUrl = info.optString("thumburl").ifBlank { info.optString("url") }
                    if (thumbUrl.startsWith("https://")) {
                        urls.add(thumbUrl)
                    }
                }
                urls.distinct()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchWikimediaPageImages(locations: List<CoverLocation>): Map<CoverLocation, String> {
        val result = mutableMapOf<CoverLocation, String>()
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

    private fun downloadAndCacheImage(cacheKey: String, url: String): DownloadResult {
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

                val targetFile = cacheFileForKey(cacheKey)
                val tempFile = File(cacheFolder, "${targetFile.name}.tmp")
                val outBytes = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, outBytes)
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
        private val USER_AGENT = "XinghaiFM-Android/${BuildConfig.VERSION_NAME} (https://github.com)"
        private const val CACHE_TTL_MS = 14L * 24 * 3600 * 1000
        private const val MIN_VALID_BYTES = 4_096
        private const val MAX_COVER_DIMENSION_PX = 640
    }
}
