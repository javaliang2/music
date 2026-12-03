package com.xinghaifm.radio.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.xinghaifm.radio.data.CoverCacheManager
import com.xinghaifm.radio.data.PreferencesStore
import com.xinghaifm.radio.data.StationCatalog
import com.xinghaifm.radio.data.WebDavAuthHolder
import com.xinghaifm.radio.data.WebDavClient
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.model.WebDavConnection
import com.xinghaifm.radio.model.WebDavEntry
import com.xinghaifm.radio.player.PlaybackBridge
import com.xinghaifm.radio.player.RadioPlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    DISCOVER("电台"),
    EXPLORE("频道"),
    FAVORITES("收藏"),
    LIBRARY("曲库"),
}

data class RadioUiState(
    val stations: List<RadioStation> = StationCatalog.curatedStations,
    val activeTab: AppTab = AppTab.DISCOVER,
    val regionFilter: RegionCode = RegionCode.ALL,
    val genreFilter: GenreCategory = GenreCategory.ALL,
    val searchQuery: String = "",
    val sourceMode: SourceMode = SourceMode.RADIO,
    val currentStation: RadioStation? = StationCatalog.curatedStations.firstOrNull(),
    val currentTrack: WebDavEntry? = null,
    val webdavQueue: List<WebDavEntry> = emptyList(),
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val errorMessage: String? = null,
    val isReconnecting: Boolean = false,
    val reconnectSecondsLeft: Int = 0,
    val elapsedSeconds: Int = 0,
    val trackPositionMs: Long = 0L,
    val trackDurationMs: Long = 0L,
    val sleepSecondsLeft: Int? = null,
    val activeSleepMinutes: Int? = null,
    val volume: Float = 0.9f,
    val isMuted: Boolean = false,
    val favorites: List<String> = emptyList(),
    val recentIds: List<String> = emptyList(),
    val eqPreset: EqPreset = EqPreset.BALANCED,
    val boostDb: Int = 0,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val glassOpacity: Float = 0.72f,
    // WebDAV browser state
    val webdavConnection: WebDavConnection? = null,
    val webdavSavedUrl: String = "",
    val webdavSavedPath: String = "/",
    val webdavSavedUser: String = "",
    val webdavCurrentPath: String = "/",
    val webdavEntries: List<WebDavEntry> = emptyList(),
    val webdavLoading: Boolean = false,
    val webdavError: String? = null,
    // Active modal sheets
    val nowPlayingOpen: Boolean = false,
    val settingsOpen: Boolean = false,
    val detailStation: RadioStation? = null,
    // Network city & station cover cache state
    val cachedCovers: Map<String, ImageBitmap> = emptyMap(),
    val coverCacheCount: Int = 0,
    val coverCacheTotal: Int = StationCatalog.curatedStations.size,
    val coverCacheBytes: Long = 0L,
    val coverCacheDownloading: Boolean = false,
) {
    val filteredStations: List<RadioStation>
        get() {
            val q = searchQuery.trim().lowercase()
            return stations.filter { station ->
                if (activeTab == AppTab.FAVORITES && station.id !in favorites) return@filter false
                if (regionFilter != RegionCode.ALL && station.region != regionFilter) return@filter false
                if (genreFilter != GenreCategory.ALL && station.genre != genreFilter) return@filter false
                if (q.isNotEmpty()) {
                    val haystack =
                        "${station.name} ${station.city} ${station.region.label} ${station.genre.label} ${station.frequency} ${station.currentProgram}".lowercase()
                    if (!haystack.contains(q)) return@filter false
                }
                true
            }
        }

    val featuredStations: List<RadioStation>
        get() = stations.filter { it.featured }.take(6)

    val recentStations: List<RadioStation>
        get() = recentIds.mapNotNull { id -> stations.find { it.id == id } }.take(6)

    val regionCounts: Map<RegionCode, Int>
        get() {
            val map = mutableMapOf<RegionCode, Int>()
            map[RegionCode.ALL] = stations.size
            for (s in stations) {
                map[s.region] = (map[s.region] ?: 0) + 1
            }
            return map
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesStore(application)
    private val webDavClient = WebDavClient()
    private val coverCacheManager = CoverCacheManager(application)

    private val _uiState = MutableStateFlow(
        RadioUiState(
            currentStation = prefs.loadLastStationId()
                ?.let { id -> StationCatalog.curatedStations.find { it.id == id } }
                ?: StationCatalog.curatedStations.firstOrNull(),
            favorites = prefs.loadFavorites(),
            recentIds = prefs.loadRecentIds(),
            eqPreset = prefs.loadEqPreset(),
            boostDb = prefs.loadBoostDb(),
            themePreference = prefs.loadThemePreference(),
            glassOpacity = prefs.loadGlassOpacity(),
            webdavSavedUrl = prefs.loadLastWebDavUrl(),
            webdavSavedPath = prefs.loadLastWebDavPath(),
            webdavSavedUser = prefs.loadLastWebDavUsername(),
        )
    )
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var wantsPlayback = false
    private var activeAttemptIndex = 0
    private var reconnectCount = 0
    private var reconnectJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var coverSyncJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            syncPlaybackState()
            if (playbackState == Player.STATE_ENDED &&
                _uiState.value.sourceMode == SourceMode.WEBDAV &&
                wantsPlayback
            ) {
                playNextTrackInQueue()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncPlaybackState()
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlaybackError(error)
        }
    }

    init {
        PlaybackBridge.currentEqPreset = _uiState.value.eqPreset
        PlaybackBridge.currentBoostDb = _uiState.value.boostDb
        PlaybackBridge.onNextRequested = { playNext() }
        PlaybackBridge.onPreviousRequested = { playPrev() }

        connectMediaController()
        startTickerLoop()
        initCoverCache()
    }

    private fun initCoverCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val stations = _uiState.value.stations
            val (diskMap, summary) = coverCacheManager.loadDiskCache(stations)
            _uiState.update {
                it.copy(
                    cachedCovers = diskMap,
                    coverCacheCount = summary.cachedCount,
                    coverCacheTotal = summary.totalCount,
                    coverCacheBytes = summary.totalBytes,
                )
            }
            refreshCoverCache(force = false)
        }
    }

    fun refreshCoverCache(force: Boolean = true) {
        coverSyncJob?.cancel()
        coverSyncJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(coverCacheDownloading = true) }
            try {
                coverCacheManager.syncMissingCovers(
                    stations = _uiState.value.stations,
                    forceRefresh = force,
                ) { map, summary ->
                    _uiState.update {
                        it.copy(
                            cachedCovers = map,
                            coverCacheCount = summary.cachedCount,
                            coverCacheTotal = summary.totalCount,
                            coverCacheBytes = summary.totalBytes,
                        )
                    }
                }
            } finally {
                _uiState.update { it.copy(coverCacheDownloading = false) }
            }
        }
    }

    fun clearCoverCache() {
        coverSyncJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            val (emptyMap, summary) = coverCacheManager.clearCache(_uiState.value.stations.size)
            _uiState.update {
                it.copy(
                    cachedCovers = emptyMap,
                    coverCacheCount = summary.cachedCount,
                    coverCacheTotal = summary.totalCount,
                    coverCacheBytes = summary.totalBytes,
                    coverCacheDownloading = false,
                )
            }
        }
    }

    private fun connectMediaController() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, RadioPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    applyVolumeToController()
                    syncDspToService()
                    syncPlaybackState()
                } catch (_: Exception) {
                    // Service connection can retry on next user play action
                }
            },
            ContextCompat.getMainExecutor(app)
        )
    }

    private fun startTickerLoop() {
        viewModelScope.launch {
            while (true) {
                delay(1000)
                val state = _uiState.value
                val ctrl = mediaController
                if (state.status == PlaybackStatus.PLAYING) {
                    if (state.sourceMode == SourceMode.RADIO) {
                        _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
                    } else if (ctrl != null) {
                        val pos = ctrl.currentPosition.coerceAtLeast(0L)
                        val dur = ctrl.duration.takeIf { it > 0 } ?: 0L
                        _uiState.update { it.copy(trackPositionMs = pos, trackDurationMs = dur) }
                    }
                }
            }
        }
    }

    private fun syncPlaybackState() {
        val ctrl = mediaController ?: return
        val newStatus = when {
            ctrl.playerError != null -> PlaybackStatus.ERROR
            ctrl.playbackState == Player.STATE_BUFFERING -> PlaybackStatus.CONNECTING
            ctrl.isPlaying -> PlaybackStatus.PLAYING
            ctrl.playbackState == Player.STATE_READY && !ctrl.playWhenReady -> PlaybackStatus.PAUSED
            ctrl.playbackState == Player.STATE_IDLE && wantsPlayback -> PlaybackStatus.CONNECTING
            ctrl.playbackState == Player.STATE_IDLE -> PlaybackStatus.IDLE
            else -> if (ctrl.playWhenReady) PlaybackStatus.CONNECTING else PlaybackStatus.PAUSED
        }
        if (newStatus == PlaybackStatus.PLAYING) {
            reconnectCount = 0
            reconnectJob?.cancel()
            _uiState.update {
                it.copy(
                    status = newStatus,
                    errorMessage = null,
                    isReconnecting = false,
                    reconnectSecondsLeft = 0,
                )
            }
        } else {
            _uiState.update { it.copy(status = newStatus) }
        }
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val state = _uiState.value
        if (state.sourceMode == SourceMode.RADIO) {
            val station = state.currentStation ?: return
            if (activeAttemptIndex == 0 && !station.fallbackUrl.isNullOrBlank()) {
                activeAttemptIndex = 1
                startStationPlayback(station, attempt = 1)
                return
            }
            if (wantsPlayback && reconnectCount < 3) {
                reconnectCount += 1
                scheduleAutoReconnect(station)
                return
            }
        }
        wantsPlayback = false
        _uiState.update {
            it.copy(
                status = PlaybackStatus.ERROR,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
                errorMessage = "流媒体连接中断 (${error.errorCodeName})，请重试或换台",
            )
        }
    }

    private fun scheduleAutoReconnect(station: RadioStation) {
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            for (sec in 3 downTo 1) {
                _uiState.update {
                    it.copy(
                        isReconnecting = true,
                        reconnectSecondsLeft = sec,
                        errorMessage = "信号波动，正在重连 (${reconnectCount}/3)",
                    )
                }
                delay(1000)
            }
            if (wantsPlayback && _uiState.value.currentStation?.id == station.id) {
                activeAttemptIndex = 0
                startStationPlayback(station, attempt = 0)
            }
        }
    }

    fun playStation(station: RadioStation) {
        val state = _uiState.value
        if (state.sourceMode == SourceMode.RADIO && state.currentStation?.id == station.id) {
            if (state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.CONNECTING) {
                pausePlayback()
                return
            }
        }
        reconnectJob?.cancel()
        reconnectCount = 0
        activeAttemptIndex = 0
        wantsPlayback = true

        val updatedRecents = (listOf(station.id) + state.recentIds.filter { it != station.id }).take(12)
        prefs.saveRecentIds(updatedRecents)
        prefs.saveLastStationId(station.id)

        _uiState.update {
            it.copy(
                sourceMode = SourceMode.RADIO,
                currentStation = station,
                elapsedSeconds = 0,
                status = PlaybackStatus.CONNECTING,
                errorMessage = null,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
                recentIds = updatedRecents,
            )
        }
        startStationPlayback(station, attempt = 0)
    }

    private fun startStationPlayback(station: RadioStation, attempt: Int) {
        val ctrl = mediaController
        if (ctrl == null) {
            connectMediaController()
            _uiState.update { it.copy(errorMessage = "播放器正在初始化，请稍候再试") }
            return
        }
        val useFallback = attempt == 1 && !station.fallbackUrl.isNullOrBlank()
        val url = if (useFallback) station.fallbackUrl!! else station.streamUrl
        val isHls = if (useFallback) (station.fallbackIsHls ?: url.contains(".m3u8", ignoreCase = true)) else (station.isHls || url.contains(".m3u8", ignoreCase = true))

        val metadata = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist("${station.frequency} · ${station.city}")
            .setAlbumTitle(station.currentProgram)
            .setDisplayTitle(station.name)
            .setSubtitle("${station.frequency} · ${station.city}")
            .build()

        val itemBuilder = MediaItem.Builder()
            .setMediaId(station.id)
            .setUri(Uri.parse(url))
            .setMediaMetadata(metadata)

        if (isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        ctrl.setMediaItem(itemBuilder.build())
        ctrl.prepare()
        ctrl.play()
    }

    fun playWebDavTrack(track: WebDavEntry, queue: List<WebDavEntry>) {
        val ctrl = mediaController ?: run {
            connectMediaController()
            return
        }
        reconnectJob?.cancel()
        wantsPlayback = true

        _uiState.update {
            it.copy(
                sourceMode = SourceMode.WEBDAV,
                currentTrack = track,
                webdavQueue = queue,
                trackPositionMs = 0L,
                trackDurationMs = 0L,
                status = PlaybackStatus.CONNECTING,
                errorMessage = null,
                isReconnecting = false,
            )
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { "个人 WebDAV 曲库" })
            .setAlbumTitle("星海FM · ${track.extension}")
            .setDisplayTitle(track.title)
            .setSubtitle(track.artist.ifBlank { "个人 WebDAV 曲库" })
            .build()

        val item = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.streamUrl))
            .setMediaMetadata(metadata)
            .build()

        ctrl.setMediaItem(item)
        ctrl.prepare()
        ctrl.play()
    }

    private fun playNextTrackInQueue() {
        val state = _uiState.value
        val queue = state.webdavQueue
        if (queue.isEmpty()) return
        val idx = state.currentTrack?.let { cur -> queue.indexOfFirst { it.id == cur.id } } ?: -1
        val next = queue[(idx + 1) % queue.size]
        playWebDavTrack(next, queue)
    }

    fun togglePlayPause() {
        val state = _uiState.value
        val ctrl = mediaController
        if (ctrl == null) {
            state.currentStation?.let { playStation(it) }
            return
        }
        if (state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.CONNECTING) {
            pausePlayback()
        } else if (state.sourceMode == SourceMode.WEBDAV && state.currentTrack != null) {
            wantsPlayback = true
            if (ctrl.mediaItemCount == 0) {
                playWebDavTrack(state.currentTrack, state.webdavQueue)
            } else {
                ctrl.play()
            }
        } else {
            val target = state.currentStation ?: state.stations.firstOrNull() ?: return
            if (ctrl.mediaItemCount == 0 || state.status == PlaybackStatus.ERROR) {
                playStation(target)
            } else {
                wantsPlayback = true
                ctrl.play()
            }
        }
    }

    private fun pausePlayback() {
        wantsPlayback = false
        reconnectJob?.cancel()
        mediaController?.pause()
        _uiState.update {
            it.copy(
                status = PlaybackStatus.PAUSED,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
            )
        }
    }

    fun playNext() {
        val state = _uiState.value
        if (state.sourceMode == SourceMode.WEBDAV && state.webdavQueue.isNotEmpty()) {
            playNextTrackInQueue()
            return
        }
        val list = state.stations
        if (list.isEmpty()) return
        val idx = state.currentStation?.let { cur -> list.indexOfFirst { it.id == cur.id } } ?: -1
        playStation(list[(idx + 1) % list.size])
    }

    fun playPrev() {
        val state = _uiState.value
        if (state.sourceMode == SourceMode.WEBDAV && state.webdavQueue.isNotEmpty()) {
            val queue = state.webdavQueue
            val idx = state.currentTrack?.let { cur -> queue.indexOfFirst { it.id == cur.id } } ?: 0
            playWebDavTrack(queue[(idx - 1 + queue.size) % queue.size], queue)
            return
        }
        val list = state.stations
        if (list.isEmpty()) return
        val idx = state.currentStation?.let { cur -> list.indexOfFirst { it.id == cur.id } } ?: 0
        playStation(list[(idx - 1 + list.size) % list.size])
    }

    fun playRandom() {
        val state = _uiState.value
        val list = state.stations
        if (list.isEmpty()) return
        val pool = list.filter { it.id != state.currentStation?.id }.ifEmpty { list }
        playStation(pool.random())
    }

    fun seekWebDavTrack(positionMs: Long) {
        if (_uiState.value.sourceMode != SourceMode.WEBDAV) return
        val ctrl = mediaController ?: return
        val clamped = positionMs.coerceIn(0L, _uiState.value.trackDurationMs.coerceAtLeast(positionMs))
        ctrl.seekTo(clamped)
        _uiState.update { it.copy(trackPositionMs = clamped) }
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _uiState.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
        applyVolumeToController()
    }

    fun toggleMute() {
        _uiState.update { it.copy(isMuted = !it.isMuted) }
        applyVolumeToController()
    }

    private fun applyVolumeToController() {
        val s = _uiState.value
        mediaController?.volume = if (s.isMuted) 0f else s.volume
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepSecondsLeft = null, activeSleepMinutes = null) }
            return
        }
        val total = minutes * 60
        _uiState.update { it.copy(sleepSecondsLeft = total, activeSleepMinutes = minutes) }
        sleepTimerJob = viewModelScope.launch {
            var remaining = total
            while (remaining > 0) {
                delay(1000)
                remaining -= 1
                _uiState.update { it.copy(sleepSecondsLeft = remaining) }
            }
            pausePlayback()
            _uiState.update { it.copy(sleepSecondsLeft = null, activeSleepMinutes = null) }
        }
    }

    fun toggleFavorite(stationId: String) {
        val current = _uiState.value.favorites
        val next = if (stationId in current) {
            current.filterNot { it == stationId }
        } else {
            listOf(stationId) + current
        }
        prefs.saveFavorites(next)
        _uiState.update { it.copy(favorites = next) }
    }

    fun setEqPreset(preset: EqPreset) {
        prefs.saveEqPreset(preset)
        PlaybackBridge.currentEqPreset = preset
        _uiState.update { it.copy(eqPreset = preset) }
        syncDspToService()
    }

    fun setBoostDb(db: Int) {
        val clamped = db.coerceIn(0, 6)
        prefs.saveBoostDb(clamped)
        PlaybackBridge.currentBoostDb = clamped
        _uiState.update { it.copy(boostDb = clamped) }
        syncDspToService()
    }

    private fun syncDspToService() {
        mediaController?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_UPDATE_DSP, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }

    fun setThemePreference(pref: ThemePreference) {
        prefs.saveThemePreference(pref)
        _uiState.update { it.copy(themePreference = pref) }
    }

    fun setGlassOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.35f, 0.95f)
        prefs.saveGlassOpacity(clamped)
        _uiState.update { it.copy(glassOpacity = clamped) }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setRegionFilter(region: RegionCode) {
        _uiState.update { state ->
            val nextGenre = when {
                region == RegionCode.NEWS && state.genreFilter != GenreCategory.ALL && state.genreFilter != GenreCategory.NEWS -> GenreCategory.ALL
                region != RegionCode.ALL && region != RegionCode.NEWS && state.genreFilter == GenreCategory.NEWS -> GenreCategory.ALL
                else -> state.genreFilter
            }
            state.copy(regionFilter = region, genreFilter = nextGenre)
        }
    }

    fun setGenreFilter(genre: GenreCategory) {
        _uiState.update { state ->
            val nextRegion = when {
                genre == GenreCategory.NEWS && state.regionFilter != RegionCode.ALL && state.regionFilter != RegionCode.NEWS -> RegionCode.ALL
                genre != GenreCategory.ALL && genre != GenreCategory.NEWS && state.regionFilter == RegionCode.NEWS -> RegionCode.ALL
                else -> state.regionFilter
            }
            state.copy(genreFilter = genre, regionFilter = nextRegion)
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun resetFilters() {
        _uiState.update {
            it.copy(
                regionFilter = RegionCode.ALL,
                genreFilter = GenreCategory.ALL,
                searchQuery = "",
            )
        }
    }

    fun setNowPlayingOpen(open: Boolean) {
        _uiState.update { it.copy(nowPlayingOpen = open) }
    }

    fun setSettingsOpen(open: Boolean) {
        _uiState.update { it.copy(settingsOpen = open) }
    }

    fun setDetailStation(station: RadioStation?) {
        _uiState.update { it.copy(detailStation = station) }
    }

    // WebDAV Operations
    fun connectWebDav(serverUrl: String, basePath: String, username: String, password: String) {
        val trimmedUrl = serverUrl.trim()
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            _uiState.update { it.copy(webdavError = "请输入以 http:// 或 https:// 开头的 WebDAV 地址") }
            return
        }
        val cleanBase = basePath.trim().ifBlank { "/" }
        val conn = WebDavConnection(trimmedUrl, cleanBase, username.trim(), password)
        prefs.saveWebDavProfile(trimmedUrl, cleanBase, username.trim())
        WebDavAuthHolder.setCredentials(trimmedUrl, username.trim(), password)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    webdavLoading = true,
                    webdavError = null,
                    webdavSavedUrl = trimmedUrl,
                    webdavSavedPath = cleanBase,
                    webdavSavedUser = username.trim(),
                )
            }
            val result = webDavClient.listDirectory(conn, "/")
            result.onSuccess { (path, entries) ->
                _uiState.update {
                    it.copy(
                        webdavConnection = conn,
                        webdavCurrentPath = path,
                        webdavEntries = entries,
                        webdavLoading = false,
                        webdavError = null,
                    )
                }
            }.onFailure { err ->
                WebDavAuthHolder.clear()
                _uiState.update {
                    it.copy(
                        webdavLoading = false,
                        webdavError = err.message ?: "无法连接到 WebDAV 服务器",
                    )
                }
            }
        }
    }

    fun navigateWebDav(relativePath: String) {
        val conn = _uiState.value.webdavConnection ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(webdavLoading = true, webdavError = null) }
            webDavClient.listDirectory(conn, relativePath)
                .onSuccess { (path, entries) ->
                    _uiState.update {
                        it.copy(
                            webdavCurrentPath = path,
                            webdavEntries = entries,
                            webdavLoading = false,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            webdavLoading = false,
                            webdavError = err.message ?: "目录加载失败",
                        )
                    }
                }
        }
    }

    fun disconnectWebDav() {
        WebDavAuthHolder.clear()
        if (_uiState.value.sourceMode == SourceMode.WEBDAV) {
            pausePlayback()
        }
        _uiState.update { state ->
            state.copy(
                webdavConnection = null,
                webdavCurrentPath = "/",
                webdavEntries = emptyList(),
                webdavError = null,
                sourceMode = if (state.sourceMode == SourceMode.WEBDAV) SourceMode.RADIO else state.sourceMode,
                currentTrack = null,
                webdavQueue = emptyList(),
            )
        }
    }

    override fun onCleared() {
        PlaybackBridge.onNextRequested = null
        PlaybackBridge.onPreviousRequested = null
        reconnectJob?.cancel()
        sleepTimerJob?.cancel()
        coverSyncJob?.cancel()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
