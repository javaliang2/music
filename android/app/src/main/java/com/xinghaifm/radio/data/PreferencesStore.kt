package com.xinghaifm.radio.data

import android.content.Context
import android.content.SharedPreferences
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.LibrarySubTab
import com.xinghaifm.radio.model.LocalGroupBy
import com.xinghaifm.radio.model.RadioM3uSubscription
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.model.TrackPlayMode
import com.xinghaifm.radio.model.TrackSortOrder
import com.xinghaifm.radio.model.TrackSource
import com.xinghaifm.radio.model.TvChannel
import com.xinghaifm.radio.model.TvM3uSubscription
import com.xinghaifm.radio.player.PlaybackCacheManager
import org.json.JSONArray
import org.json.JSONObject

data class PlaybackResumeSnapshot(
    val sourceMode: SourceMode,
    val stationId: String? = null,
    val track: AudioTrack? = null,
    val positionMs: Long = 0L,
)

data class CachedTrackMeta(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xinghaifm_prefs", Context.MODE_PRIVATE)

    fun loadFavorites(): List<String> {
        val raw = prefs.getString(KEY_FAVORITES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveFavorites(ids: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, ids.joinToString(",")).apply()
    }

    fun loadRecentIds(): List<String> {
        val raw = prefs.getString(KEY_RECENT, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveRecentIds(ids: List<String>) {
        prefs.edit().putString(KEY_RECENT, ids.take(12).joinToString(",")).apply()
    }

    fun loadLastStationId(): String? = prefs.getString(KEY_LAST_STATION, null)

    fun saveLastStationId(id: String) {
        prefs.edit().putString(KEY_LAST_STATION, id).apply()
    }

    fun loadVolume(): Float = prefs.getFloat(KEY_VOLUME, 0.9f).coerceIn(0f, 1f)

    fun saveVolume(volume: Float) {
        prefs.edit().putFloat(KEY_VOLUME, volume.coerceIn(0f, 1f)).apply()
    }

    fun loadIsMuted(): Boolean = prefs.getBoolean(KEY_IS_MUTED, false)

    fun saveIsMuted(muted: Boolean) {
        prefs.edit().putBoolean(KEY_IS_MUTED, muted).apply()
    }

    fun loadEqPreset(): EqPreset {
        val id = prefs.getString(KEY_EQ_PRESET, EqPreset.BALANCED.id)
        return EqPreset.entries.firstOrNull { it.id == id } ?: EqPreset.BALANCED
    }

    fun saveEqPreset(preset: EqPreset) {
        prefs.edit().putString(KEY_EQ_PRESET, preset.id).apply()
    }

    fun loadBoostDb(): Int = prefs.getInt(KEY_BOOST_DB, 0).coerceIn(0, 6)

    fun saveBoostDb(db: Int) {
        prefs.edit().putInt(KEY_BOOST_DB, db.coerceIn(0, 6)).apply()
    }

    fun loadReplayGainEnabled(): Boolean = prefs.getBoolean(KEY_REPLAY_GAIN, true)

    fun saveReplayGainEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REPLAY_GAIN, enabled).apply()
    }

    fun loadTrackPlayMode(): TrackPlayMode {
        val id = prefs.getString(KEY_TRACK_PLAY_MODE, TrackPlayMode.LOOP_ALL.id)
        return TrackPlayMode.entries.firstOrNull { it.id == id } ?: TrackPlayMode.LOOP_ALL
    }

    fun saveTrackPlayMode(mode: TrackPlayMode) {
        prefs.edit().putString(KEY_TRACK_PLAY_MODE, mode.id).apply()
    }

    fun loadLocalGroupBy(): LocalGroupBy {
        val id = prefs.getString(KEY_LOCAL_GROUP_BY, LocalGroupBy.ALL.id)
        return LocalGroupBy.entries.firstOrNull { it.id == id } ?: LocalGroupBy.ALL
    }

    fun saveLocalGroupBy(groupBy: LocalGroupBy) {
        prefs.edit().putString(KEY_LOCAL_GROUP_BY, groupBy.id).apply()
    }

    fun loadLocalSortOrder(): TrackSortOrder {
        val id = prefs.getString(KEY_LOCAL_SORT_ORDER, TrackSortOrder.TITLE.id)
        return TrackSortOrder.entries.firstOrNull { it.id == id } ?: TrackSortOrder.TITLE
    }

    fun saveLocalSortOrder(order: TrackSortOrder) {
        prefs.edit().putString(KEY_LOCAL_SORT_ORDER, order.id).apply()
    }

    fun loadFilterShortLocalAudio(): Boolean = prefs.getBoolean(KEY_FILTER_SHORT_LOCAL, true)

    fun saveFilterShortLocalAudio(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FILTER_SHORT_LOCAL, enabled).apply()
    }

    fun loadThemePreference(): ThemePreference {
        val id = prefs.getString(KEY_THEME, ThemePreference.SYSTEM.id)
        return ThemePreference.entries.firstOrNull { it.id == id } ?: ThemePreference.SYSTEM
    }

    fun saveThemePreference(theme: ThemePreference) {
        prefs.edit().putString(KEY_THEME, theme.id).apply()
    }

    fun loadGlassOpacity(): Float = prefs.getFloat(KEY_GLASS_OPACITY, 0.72f).coerceIn(0.35f, 0.95f)

    fun saveGlassOpacity(opacity: Float) {
        prefs.edit().putFloat(KEY_GLASS_OPACITY, opacity.coerceIn(0.35f, 0.95f)).apply()
    }

    fun loadEcoGlassEnabled(): Boolean = prefs.getBoolean(KEY_ECO_GLASS, false)

    fun saveEcoGlassEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ECO_GLASS, enabled).apply()
    }

    fun loadLibrarySubTab(): LibrarySubTab {
        val id = prefs.getString(KEY_LIBRARY_SUB_TAB, LibrarySubTab.LOCAL.id)
        return LibrarySubTab.entries.firstOrNull { it.id == id } ?: LibrarySubTab.LOCAL
    }

    fun saveLibrarySubTab(subTab: LibrarySubTab) {
        prefs.edit().putString(KEY_LIBRARY_SUB_TAB, subTab.id).apply()
    }

    fun loadLocalFolderUris(): List<String> = loadStringList(KEY_LOCAL_FOLDERS)

    fun saveLocalFolderUris(uris: List<String>) {
        saveStringList(KEY_LOCAL_FOLDERS, uris)
    }

    fun loadLocalFileUris(): List<String> = loadStringList(KEY_LOCAL_FILES)

    fun saveLocalFileUris(uris: List<String>) {
        saveStringList(KEY_LOCAL_FILES, uris)
    }

    fun loadAutoTrackCovers(): Boolean = prefs.getBoolean(KEY_AUTO_TRACK_COVERS, true)

    fun saveAutoTrackCovers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_TRACK_COVERS, enabled).apply()
    }

    fun loadAutoFetchLyrics(): Boolean = prefs.getBoolean(KEY_AUTO_FETCH_LYRICS, true)

    fun saveAutoFetchLyrics(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_FETCH_LYRICS, enabled).apply()
    }

    fun loadMediaCacheMaxBytes(): Long {
        val raw = prefs.getLong(KEY_MEDIA_CACHE_MAX_BYTES, PlaybackCacheManager.DEFAULT_MAX_CACHE_BYTES)
        return PlaybackCacheManager.normalizeMaxBytes(raw)
    }

    fun saveMediaCacheMaxBytes(maxBytes: Long) {
        prefs.edit().putLong(KEY_MEDIA_CACHE_MAX_BYTES, PlaybackCacheManager.normalizeMaxBytes(maxBytes)).apply()
    }

    fun loadPauseAutoExitMinutes(): Int =
        prefs.getInt(KEY_PAUSE_AUTO_EXIT_MINUTES, DEFAULT_PAUSE_AUTO_EXIT_MINUTES).coerceIn(0, 240)

    fun savePauseAutoExitMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_PAUSE_AUTO_EXIT_MINUTES, minutes.coerceIn(0, 240)).apply()
    }

    fun saveResumeSnapshot(snapshot: PlaybackResumeSnapshot) {
        val obj = JSONObject().apply {
            put("sourceMode", snapshot.sourceMode.name)
            put("stationId", snapshot.stationId ?: "")
            put("positionMs", snapshot.positionMs.coerceAtLeast(0L))
            snapshot.track?.let { t ->
                put("trackId", t.id)
                put("trackTitle", t.title)
                put("trackArtist", t.artist)
                put("trackAlbum", t.album)
                put("trackExt", t.extension)
                put("trackSize", t.sizeBytes)
                put("trackDur", t.durationMs)
                put("trackUri", t.uri)
                put("trackFolder", t.folderLabel)
                put("trackSource", t.source.name)
                put("trackLrcUri", t.lrcUri ?: "")
            }
        }
        prefs.edit().putString(KEY_RESUME_SNAPSHOT, obj.toString()).apply()
    }

    fun loadResumeSnapshot(): PlaybackResumeSnapshot? {
        val raw = prefs.getString(KEY_RESUME_SNAPSHOT, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val modeName = obj.optString("sourceMode", SourceMode.RADIO.name)
            val mode = SourceMode.entries.firstOrNull { it.name == modeName } ?: SourceMode.RADIO
            val stationId = obj.optString("stationId").takeIf { it.isNotBlank() }
            val positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L)
            val trackUri = obj.optString("trackUri")
            val track = if (trackUri.isNotBlank()) {
                val srcName = obj.optString("trackSource", TrackSource.LOCAL.name)
                val src = TrackSource.entries.firstOrNull { it.name == srcName } ?: TrackSource.LOCAL
                AudioTrack(
                    id = obj.optString("trackId", trackUri),
                    title = obj.optString("trackTitle", "未知曲目"),
                    artist = obj.optString("trackArtist", ""),
                    album = obj.optString("trackAlbum", ""),
                    extension = obj.optString("trackExt", "AUDIO"),
                    sizeBytes = obj.optLong("trackSize", 0L),
                    durationMs = obj.optLong("trackDur", 0L),
                    uri = trackUri,
                    folderLabel = obj.optString("trackFolder", ""),
                    source = src,
                    lrcUri = obj.optString("trackLrcUri").takeIf { it.isNotBlank() },
                )
            } else {
                null
            }
            PlaybackResumeSnapshot(
                sourceMode = mode,
                stationId = stationId,
                track = track,
                positionMs = positionMs,
            )
        }.getOrNull()
    }

    fun loadTrackMetaCache(): Map<String, CachedTrackMeta> {
        val raw = prefs.getString(KEY_TRACK_META_CACHE, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, CachedTrackMeta>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val uri = keys.next()
                val item = root.optJSONObject(uri) ?: continue
                result[uri] = CachedTrackMeta(
                    title = item.optString("t"),
                    artist = item.optString("a"),
                    album = item.optString("al"),
                    durationMs = item.optLong("d", 0L),
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun saveTrackMetaCache(cache: Map<String, CachedTrackMeta>) {
        val root = JSONObject()
        cache.entries.take(3000).forEach { (uri, meta) ->
            root.put(
                uri,
                JSONObject().apply {
                    put("t", meta.title)
                    put("a", meta.artist)
                    put("al", meta.album)
                    put("d", meta.durationMs)
                }
            )
        }
        prefs.edit().putString(KEY_TRACK_META_CACHE, root.toString()).apply()
    }

    private fun loadStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveStringList(key: String, values: List<String>) {
        val arr = JSONArray()
        values.distinct().forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    fun loadLastWebDavUrl(): String = prefs.getString(KEY_WEBDAV_URL, "") ?: ""
    fun loadLastWebDavPath(): String = prefs.getString(KEY_WEBDAV_BASE_PATH, "/") ?: "/"
    fun loadLastWebDavUsername(): String = prefs.getString(KEY_WEBDAV_USER, "") ?: ""

    fun saveWebDavProfile(serverUrl: String, basePath: String, username: String) {
        prefs.edit()
            .putString(KEY_WEBDAV_URL, serverUrl)
            .putString(KEY_WEBDAV_BASE_PATH, basePath)
            .putString(KEY_WEBDAV_USER, username)
            .apply()
    }

    fun loadLastTvChannelId(): String? = prefs.getString(KEY_LAST_TV_CHANNEL, null)

    fun saveLastTvChannelId(id: String) {
        prefs.edit().putString(KEY_LAST_TV_CHANNEL, id).apply()
    }

    fun loadCustomTvChannels(): List<TvChannel> {
        val raw = prefs.getString(KEY_CUSTOM_TV_CHANNELS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val url = M3uParser.normalizeHttpUrl(obj.optString("streamUrl")) ?: continue
                    if (id.isEmpty() || name.isEmpty()) continue
                    add(
                        TvChannel(
                            id = id,
                            name = name,
                            subtitle = obj.optString("subtitle", "用户自定义源"),
                            category = "自定义源",
                            region = obj.optString("region", "自定义"),
                            language = obj.optString("language", "中文 / 自选"),
                            resolution = obj.optString("resolution", "HLS"),
                            streamUrl = url,
                            description = obj.optString("description", ""),
                            isCustom = true,
                            subscriptionId = obj.optString("subscriptionId").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomTvChannels(channels: List<TvChannel>) {
        val arr = JSONArray()
        channels.forEach { ch ->
            arr.put(
                JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("subtitle", ch.subtitle)
                    put("region", ch.region)
                    put("language", ch.language)
                    put("resolution", ch.resolution)
                    put("streamUrl", ch.streamUrl)
                    put("description", ch.description)
                    ch.subscriptionId?.let { put("subscriptionId", it) }
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_TV_CHANNELS, arr.toString()).apply()
    }

    fun loadTvSubscriptions(): List<TvM3uSubscription> {
        val raw = prefs.getString(KEY_TV_SUBSCRIPTIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val url = M3uParser.normalizeHttpUrl(obj.optString("url")) ?: continue
                    if (id.isEmpty() || name.isEmpty()) continue
                    add(
                        TvM3uSubscription(
                            id = id,
                            name = name,
                            url = url,
                            refreshIntervalHours = obj.optInt("refreshIntervalHours", 2).coerceIn(0, 168),
                            lastUpdatedAt = obj.optLong("lastUpdatedAt", 0L).coerceAtLeast(0L),
                            channelCount = obj.optInt("channelCount", 0).coerceAtLeast(0),
                            lastError = obj.optString("lastError").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTvSubscriptions(subscriptions: List<TvM3uSubscription>) {
        val arr = JSONArray()
        subscriptions.forEach { sub ->
            arr.put(
                JSONObject().apply {
                    put("id", sub.id)
                    put("name", sub.name)
                    put("url", sub.url)
                    put("refreshIntervalHours", sub.refreshIntervalHours)
                    put("lastUpdatedAt", sub.lastUpdatedAt)
                    put("channelCount", sub.channelCount)
                    sub.lastError?.let { put("lastError", it) }
                }
            )
        }
        prefs.edit().putString(KEY_TV_SUBSCRIPTIONS, arr.toString()).apply()
    }

    fun loadCustomRadioStations(): List<RadioStation> {
        val raw = prefs.getString(KEY_CUSTOM_RADIO_STATIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val url = M3uParser.normalizeHttpUrl(obj.optString("streamUrl")) ?: continue
                    if (id.isEmpty() || name.isEmpty()) continue
                    val genreId = obj.optString("genre", GenreCategory.POP.id)
                    val genre = GenreCategory.entries
                        .firstOrNull { it != GenreCategory.ALL && it.id == genreId }
                        ?: GenreCategory.POP
                    val isHls = obj.optBoolean("isHls", url.contains(".m3u8", ignoreCase = true))
                    val freqNum = obj.optDouble("frequencyNum", 98.8).toFloat().coerceIn(87.5f, 108.0f)
                    add(
                        RadioStation(
                            id = id,
                            name = name,
                            subtitle = obj.optString("subtitle", "用户自定义直播源"),
                            frequency = obj.optString("frequency", "WEB"),
                            frequencyNum = freqNum,
                            region = RegionCode.CUSTOM,
                            city = obj.optString("city", "自定义").ifBlank { "自定义" },
                            genre = genre,
                            language = obj.optString("language", "自选"),
                            streamUrl = url,
                            isHls = isHls,
                            codec = obj.optString("codec", if (isHls) "HLS" else "AUDIO").ifBlank { "AUDIO" },
                            bitrate = obj.optInt("bitrate", 128).coerceAtLeast(32),
                            description = obj.optString("description", "由用户手动添加的广播流地址，支持随时删改。"),
                            currentProgram = obj.optString("currentProgram", "自定义直播流"),
                            artworkKey = "studio",
                            featured = false,
                            schedule = emptyList(),
                            isCustom = true,
                            subscriptionId = obj.optString("subscriptionId").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomRadioStations(stations: List<RadioStation>) {
        val arr = JSONArray()
        stations.forEach { st ->
            arr.put(
                JSONObject().apply {
                    put("id", st.id)
                    put("name", st.name)
                    put("subtitle", st.subtitle)
                    put("frequency", st.frequency)
                    put("frequencyNum", st.frequencyNum.toDouble())
                    put("city", st.city)
                    put("genre", st.genre.id)
                    put("language", st.language)
                    put("streamUrl", st.streamUrl)
                    put("isHls", st.isHls)
                    put("codec", st.codec)
                    put("bitrate", st.bitrate)
                    put("description", st.description)
                    put("currentProgram", st.currentProgram)
                    st.subscriptionId?.let { put("subscriptionId", it) }
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_RADIO_STATIONS, arr.toString()).apply()
    }

    fun loadRadioSubscriptions(): List<RadioM3uSubscription> {
        val raw = prefs.getString(KEY_RADIO_SUBSCRIPTIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val url = M3uParser.normalizeHttpUrl(obj.optString("url")) ?: continue
                    if (id.isEmpty() || name.isEmpty()) continue
                    add(
                        RadioM3uSubscription(
                            id = id,
                            name = name,
                            url = url,
                            refreshIntervalHours = obj.optInt("refreshIntervalHours", 2).coerceIn(0, 168),
                            lastUpdatedAt = obj.optLong("lastUpdatedAt", 0L).coerceAtLeast(0L),
                            channelCount = obj.optInt("channelCount", 0).coerceAtLeast(0),
                            lastError = obj.optString("lastError").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveRadioSubscriptions(subscriptions: List<RadioM3uSubscription>) {
        val arr = JSONArray()
        subscriptions.forEach { sub ->
            arr.put(
                JSONObject().apply {
                    put("id", sub.id)
                    put("name", sub.name)
                    put("url", sub.url)
                    put("refreshIntervalHours", sub.refreshIntervalHours)
                    put("lastUpdatedAt", sub.lastUpdatedAt)
                    put("channelCount", sub.channelCount)
                    sub.lastError?.let { put("lastError", it) }
                }
            )
        }
        prefs.edit().putString(KEY_RADIO_SUBSCRIPTIONS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_RECENT = "recent_ids"
        private const val KEY_LAST_STATION = "last_station_id"
        private const val KEY_VOLUME = "playback_volume"
        private const val KEY_IS_MUTED = "playback_is_muted"
        private const val KEY_EQ_PRESET = "eq_preset"
        private const val KEY_BOOST_DB = "boost_db"
        private const val KEY_REPLAY_GAIN = "replay_gain_enabled"
        private const val KEY_TRACK_PLAY_MODE = "track_play_mode"
        private const val KEY_LOCAL_GROUP_BY = "local_group_by"
        private const val KEY_LOCAL_SORT_ORDER = "local_sort_order"
        private const val KEY_FILTER_SHORT_LOCAL = "filter_short_local_audio"
        private const val KEY_THEME = "theme_pref"
        private const val KEY_GLASS_OPACITY = "glass_opacity"
        private const val KEY_ECO_GLASS = "eco_glass_enabled"
        private const val KEY_LIBRARY_SUB_TAB = "library_sub_tab"
        private const val KEY_LOCAL_FOLDERS = "local_folder_uris"
        private const val KEY_LOCAL_FILES = "local_file_uris"
        private const val KEY_AUTO_TRACK_COVERS = "auto_track_covers"
        private const val KEY_AUTO_FETCH_LYRICS = "auto_fetch_lyrics"
        private const val KEY_MEDIA_CACHE_MAX_BYTES = "media_cache_max_bytes"
        private const val KEY_RESUME_SNAPSHOT = "playback_resume_snapshot"
        private const val KEY_TRACK_META_CACHE = "local_track_meta_cache"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_BASE_PATH = "webdav_base_path"
        private const val KEY_WEBDAV_USER = "webdav_user"
        private const val KEY_LAST_TV_CHANNEL = "last_tv_channel_id"
        private const val KEY_CUSTOM_TV_CHANNELS = "custom_tv_channels"
        private const val KEY_TV_SUBSCRIPTIONS = "tv_m3u_subscriptions"
        private const val KEY_CUSTOM_RADIO_STATIONS = "custom_radio_stations"
        private const val KEY_RADIO_SUBSCRIPTIONS = "radio_m3u_subscriptions"
        private const val KEY_PAUSE_AUTO_EXIT_MINUTES = "pause_auto_exit_minutes"
        const val DEFAULT_PAUSE_AUTO_EXIT_MINUTES = 10
    }
}
