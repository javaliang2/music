package com.xinghaifm.radio.data

import android.net.Uri
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.model.TvChannel
import java.util.Locale
import java.util.zip.CRC32

object M3uParser {
    fun normalizeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return trimmed
    }

    private fun stableId(seed: String, prefix: String = "tv-custom"): String {
        val crc = CRC32()
        crc.update(seed.toByteArray(Charsets.UTF_8))
        return "$prefix-${crc.value.toString(36)}"
    }

    fun subscriptionIdForUrl(rawUrl: String): String {
        val normalized = normalizeHttpUrl(rawUrl) ?: rawUrl.trim()
        return stableId(normalized, prefix = "tv-sub")
    }

    fun defaultSubscriptionName(rawUrl: String): String {
        return runCatching {
            val uri = Uri.parse(rawUrl.trim())
            val lastSeg = uri.lastPathSegment
                ?.replace(Regex("""\.(m3u8|m3u|txt)$""", RegexOption.IGNORE_CASE), "")
                ?.takeIf { it.isNotBlank() }
            lastSeg ?: uri.host
        }.getOrNull().orEmpty().ifBlank { "M3U 订阅源" }.take(40)
    }

    fun createCustomChannel(name: String, rawUrl: String): TvChannel? {
        val url = normalizeHttpUrl(rawUrl) ?: return null
        val hostFallback = runCatching { Uri.parse(url).host }.getOrNull().orEmpty().ifBlank { "自定义频道" }
        val cleanName = name.trim().ifBlank { hostFallback }.take(80)
        return TvChannel(
            id = stableId("$cleanName\n$url"),
            name = cleanName,
            subtitle = "用户添加直播源（客户端直连）",
            category = "自定义源",
            region = "自定义",
            language = "中文 / 自选",
            resolution = if (url.contains(".m3u8", ignoreCase = true)) "HLS" else "LIVE",
            streamUrl = url,
            description = "由用户手动添加的自定义直播流地址，仅保存在本地设备。",
            isCustom = true,
            subscriptionId = null,
        )
    }

    fun parseM3uText(
        rawText: String,
        subscriptionId: String? = null,
        subscriptionName: String? = null,
        sourceUrl: String? = null,
    ): List<TvChannel> {
        val normalizedText = rawText.trimStart('\uFEFF')
        // Guard against subscribing directly to an HLS media segment playlist (.ts chunks)
        val isMediaSegmentPlaylist =
            normalizedText.contains("#EXT-X-TARGETDURATION", ignoreCase = true) &&
                !normalizedText.contains("#EXT-X-STREAM-INF", ignoreCase = true)
        if (isMediaSegmentPlaylist) {
            val validSource = sourceUrl?.let { normalizeHttpUrl(it) } ?: return emptyList()
            val singleName = subscriptionName?.takeIf { it.isNotBlank() } ?: defaultSubscriptionName(validSource)
            return listOf(
                TvChannel(
                    id = stableId("${subscriptionId.orEmpty()}\n$singleName\n$validSource"),
                    name = singleName.take(80),
                    subtitle = if (!subscriptionName.isNullOrBlank()) "订阅源 · $subscriptionName" else "用户导入直播源",
                    category = "自定义源",
                    region = "自定义",
                    language = "中文 / 自选",
                    resolution = "HLS",
                    streamUrl = validSource,
                    description = "来自远程订阅地址的单路 HLS 直播流。",
                    isCustom = true,
                    subscriptionId = subscriptionId,
                )
            )
        }

        val result = mutableListOf<TvChannel>()
        val seenUrls = mutableSetOf<String>()
        var pendingName = ""
        var pendingGroup = ""

        val groupRegex = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)

        normalizedText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val commaIdx = line.indexOf(',')
                pendingName = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""
                pendingGroup = groupRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                return@forEach
            }

            if (line.startsWith("#")) return@forEach

            val validUrl = normalizeHttpUrl(line)
            if (validUrl == null) {
                pendingName = ""
                pendingGroup = ""
                return@forEach
            }
            if (!seenUrls.add(validUrl)) {
                pendingName = ""
                pendingGroup = ""
                return@forEach
            }

            val fallbackName = runCatching {
                val uri = Uri.parse(validUrl)
                uri.lastPathSegment
                    ?.replace(Regex("""\.(m3u8|m3u|mp4|ts)$""", RegexOption.IGNORE_CASE), "")
                    ?.takeIf { it.isNotBlank() }
                    ?: uri.host
            }.getOrNull().orEmpty().ifBlank { "自定义频道" }

            val finalName = pendingName.ifBlank { fallbackName }.take(80)
            val subLabel = subscriptionName?.trim()?.takeIf { it.isNotBlank() }
            val subtitle = when {
                subLabel != null && pendingGroup.isNotBlank() -> "${subLabel.take(24)} · ${pendingGroup.take(30)}"
                subLabel != null -> "订阅源 · ${subLabel.take(32)}"
                pendingGroup.isNotBlank() -> "${pendingGroup.take(40)} · 用户自定义源"
                else -> "用户导入直播源（客户端直连）"
            }

            result.add(
                TvChannel(
                    id = stableId("${subscriptionId.orEmpty()}\n$finalName\n$validUrl"),
                    name = finalName,
                    subtitle = subtitle,
                    category = "自定义源",
                    region = if (pendingGroup.isNotBlank()) pendingGroup.take(24) else "自定义",
                    language = "中文 / 自选",
                    resolution = if (validUrl.contains(".m3u8", ignoreCase = true)) "HLS" else "LIVE",
                    streamUrl = validUrl,
                    description = if (subLabel != null) {
                        "来自远程订阅「$subLabel」的直播频道，支持定时刷新。"
                    } else {
                        "由用户手动导入的自定义直播流地址，仅保存在本地设备。"
                    },
                    isCustom = true,
                    subscriptionId = subscriptionId,
                )
            )

            pendingName = ""
            pendingGroup = ""
        }

        return result
    }

    fun radioSubscriptionIdForUrl(rawUrl: String): String {
        val normalized = normalizeHttpUrl(rawUrl) ?: rawUrl.trim()
        return stableId(normalized, prefix = "radio-sub")
    }

    fun defaultRadioSubscriptionName(rawUrl: String): String {
        return runCatching {
            val uri = Uri.parse(rawUrl.trim())
            val lastSeg = uri.lastPathSegment
                ?.replace(Regex("""\.(m3u8|m3u|txt|pls)$""", RegexOption.IGNORE_CASE), "")
                ?.takeIf { it.isNotBlank() }
            lastSeg ?: uri.host
        }.getOrNull().orEmpty().ifBlank { "电台 M3U 订阅" }.take(40)
    }

    private fun inferGenreFromHint(hint: String, fallback: GenreCategory): GenreCategory {
        val text = hint.lowercase(Locale.ROOT)
        return when {
            text.contains("新闻") || text.contains("资讯") || text.contains("财经") || text.contains("news") || text.contains("talk") -> GenreCategory.NEWS
            text.contains("粤") || text.contains("香港") || text.contains("澳门") || text.contains("canto") -> GenreCategory.CANTOPOP
            text.contains("爵士") || text.contains("jazz") -> GenreCategory.JAZZ
            text.contains("国风") || text.contains("戏曲") || text.contains("古典") || text.contains("classical") -> GenreCategory.GUOFENG
            text.contains("民谣") || text.contains("独立") || text.contains("indie") || text.contains("folk") -> GenreCategory.INDIE
            text.contains("怀旧") || text.contains("经典") || text.contains("老歌") || text.contains("classic") -> GenreCategory.CLASSIC
            text.contains("流行") || text.contains("音乐") || text.contains("pop") || text.contains("hits") -> GenreCategory.POP
            else -> if (fallback == GenreCategory.ALL) GenreCategory.POP else fallback
        }
    }

    private fun extractFreqNumFromHint(hint: String, url: String): Float {
        val m = Regex("""(?:fm\s*)?(\d{2,3}\.\d)""", RegexOption.IGNORE_CASE).find(hint)
        val parsed = m?.groupValues?.getOrNull(1)?.toFloatOrNull()
        if (parsed != null && parsed in 87.5f..108.0f) return parsed
        val hash = url.fold(0) { acc, ch -> (acc * 31 + ch.code) and 0x7fffffff }
        return 88.0f + (hash % 190) / 10.0f
    }

    private fun buildParsedRadioStation(
        name: String,
        url: String,
        groupHint: String,
        subscriptionId: String?,
        subscriptionName: String?,
        defaultGenre: GenreCategory,
    ): RadioStation {
        val cleanName = name.trim().ifBlank { "自定义电台" }.take(40)
        val isHls = url.contains(".m3u8", ignoreCase = true)
        val lower = url.lowercase(Locale.ROOT)
        val codec = when {
            isHls -> "HLS"
            ".aac" in lower || "aac" in lower -> "AAC"
            ".ogg" in lower -> "OGG"
            ".flac" in lower -> "FLAC"
            else -> "MP3"
        }
        val freqNum = extractFreqNumFromHint("$cleanName $groupHint", url)
        val hasExplicitFm = Regex("""fm\s*\d{2,3}\.\d""", RegexOption.IGNORE_CASE).containsMatchIn(cleanName)
        val frequencyLabel = if (hasExplicitFm) {
            "FM ${"%.1f".format(Locale.US, freqNum)}"
        } else {
            "WEB"
        }
        val subLabel = subscriptionName?.trim()?.takeIf { it.isNotBlank() }
        val city = when {
            groupHint.isNotBlank() -> groupHint.take(20)
            subLabel != null -> subLabel.take(20)
            else -> "自定义"
        }
        val subtitle = when {
            subLabel != null && groupHint.isNotBlank() -> "${subLabel.take(20)} · ${groupHint.take(20)}"
            subLabel != null -> "订阅源 · ${subLabel.take(24)}"
            groupHint.isNotBlank() -> "${groupHint.take(24)} · 自定义导入"
            else -> "用户批量导入直播源"
        }
        val description = if (subLabel != null) {
            "来自远程电台订阅「$subLabel」的音频流，支持定时同步更新。"
        } else {
            "由用户手动导入的广播直播流地址，支持随时收听与删除。"
        }
        val genre = inferGenreFromHint("$cleanName $groupHint", defaultGenre)
        return RadioStation(
            id = stableId("${subscriptionId.orEmpty()}\n$cleanName\n$url", prefix = "radio_custom"),
            name = cleanName,
            subtitle = subtitle,
            frequency = frequencyLabel,
            frequencyNum = freqNum,
            region = RegionCode.CUSTOM,
            city = city,
            genre = genre,
            language = "自选",
            streamUrl = url,
            isHls = isHls,
            codec = codec,
            bitrate = 128,
            description = description,
            currentProgram = if (subLabel != null) "$subLabel · 直播流" else "自定义直播流",
            artworkKey = "studio",
            featured = false,
            schedule = emptyList(),
            isCustom = true,
            subscriptionId = subscriptionId,
        )
    }

    fun parseRadioM3uText(
        rawText: String,
        subscriptionId: String? = null,
        subscriptionName: String? = null,
        sourceUrl: String? = null,
        defaultGenre: GenreCategory = GenreCategory.POP,
    ): List<RadioStation> {
        val normalizedText = rawText.trimStart('\uFEFF')
        val isMediaSegmentPlaylist =
            normalizedText.contains("#EXT-X-TARGETDURATION", ignoreCase = true) &&
                !normalizedText.contains("#EXT-X-STREAM-INF", ignoreCase = true)
        if (isMediaSegmentPlaylist) {
            val validSource = sourceUrl?.let { normalizeHttpUrl(it) } ?: return emptyList()
            val singleName = subscriptionName?.takeIf { it.isNotBlank() } ?: defaultRadioSubscriptionName(validSource)
            return listOf(
                buildParsedRadioStation(
                    name = singleName,
                    url = validSource,
                    groupHint = "",
                    subscriptionId = subscriptionId,
                    subscriptionName = subscriptionName,
                    defaultGenre = defaultGenre,
                )
            )
        }

        val result = mutableListOf<RadioStation>()
        val seenUrls = mutableSetOf<String>()
        var pendingName = ""
        var pendingGroup = ""

        val groupRegex = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)
        val tvgNameRegex = Regex("""tvg-name="([^"]*)"""", RegexOption.IGNORE_CASE)
        val nameUrlLineRegex = Regex("""^([^,\t]+)[,\t]\s*(https?://\S+)$""", RegexOption.IGNORE_CASE)

        normalizedText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val commaIdx = line.indexOf(',')
                val commaName = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""
                val tvgName = tvgNameRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                pendingName = commaName.ifBlank { tvgName }
                pendingGroup = groupRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                return@forEach
            }

            if (line.startsWith("#")) return@forEach

            val nameUrlMatch = nameUrlLineRegex.matchEntire(line)
            val candidateUrl: String
            val lineName: String
            if (nameUrlMatch != null) {
                lineName = nameUrlMatch.groupValues[1].trim()
                candidateUrl = nameUrlMatch.groupValues[2].trim()
            } else {
                lineName = ""
                candidateUrl = line
            }

            val validUrl = normalizeHttpUrl(candidateUrl)
            if (validUrl == null) {
                pendingName = ""
                pendingGroup = ""
                return@forEach
            }
            if (!seenUrls.add(validUrl.lowercase(Locale.ROOT))) {
                pendingName = ""
                pendingGroup = ""
                return@forEach
            }

            val fallbackName = runCatching {
                val uri = Uri.parse(validUrl)
                uri.lastPathSegment
                    ?.replace(Regex("""\.(m3u8|m3u|mp3|aac|ogg|flac|pls)$""", RegexOption.IGNORE_CASE), "")
                    ?.takeIf { it.isNotBlank() }
                    ?: uri.host?.removePrefix("www.")
            }.getOrNull().orEmpty().ifBlank { "自定义电台" }

            val finalName = pendingName.ifBlank { lineName }.ifBlank { fallbackName }.take(40)
            result.add(
                buildParsedRadioStation(
                    name = finalName,
                    url = validUrl,
                    groupHint = pendingGroup,
                    subscriptionId = subscriptionId,
                    subscriptionName = subscriptionName,
                    defaultGenre = defaultGenre,
                )
            )

            pendingName = ""
            pendingGroup = ""
        }

        return result
    }
}
