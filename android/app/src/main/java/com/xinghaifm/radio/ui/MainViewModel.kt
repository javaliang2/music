@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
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
import com.xinghaifm.radio.data.AudioTagAndLyricsHelper
import com.xinghaifm.radio.data.CoverCacheManager
import com.xinghaifm.radio.data.LocalMusicScanner
import com.xinghaifm.radio.data.M3uParser
import com.xinghaifm.radio.data.PlaybackResumeSnapshot
import com.xinghaifm.radio.data.PreferencesStore
import com.xinghaifm.radio.data.SecureCredentialStore
import com.xinghaifm.radio.data.StationCatalog
import com.xinghaifm.radio.data.TrackCoverManager
import com.xinghaifm.radio.data.TvChannelCatalog
import com.xinghaifm.radio.data.WebDavAuthHolder
import com.xinghaifm.radio.data.WebDavClient
import com.xinghaifm.radio.data.trackCoverCacheKey
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.GenreCategory
import com.xinghaifm.radio.model.LibrarySubTab
import com.xinghaifm.radio.model.LocalFolderEntry
import com.xinghaifm.radio.model.LocalGroupBy
import com.xinghaifm.radio.model.LyricLine
import com.xinghaifm.radio.model.PinnedWebDavFolder
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioM3uSubscription
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.model.SavedWebDavProfile
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.model.TrackPlayMode
import com.xinghaifm.radio.model.TrackSortOrder
import com.xinghaifm.radio.model.TrackSource
import com.xinghaifm.radio.model.TvChannel
import com.xinghaifm.radio.model.TvM3uSubscription
import com.xinghaifm.radio.model.WebDavConnection
import com.xinghaifm.radio.model.WebDavEntry
import com.xinghaifm.radio.model.isTrackMode
import com.xinghaifm.radio.player.PlaybackBridge
import com.xinghaifm.radio.player.PlaybackCacheManager
import com.xinghaifm.radio.player.RadioPlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class AppTab(val label: String) {
    DISCOVER("电台"),
    EXPLORE("频道"),
    TV("电视"),
    FAVORITES("收藏"),
    LIBRARY("曲库"),
}

data class RadioUiState(
    val stations: List<RadioStation> = StationCatalog.curatedStations,
    val customStations: List<RadioStation> = emptyList(),
    val radioSubscriptions: List<RadioM3uSubscription> = emptyList(),
    val radioRefreshingSubIds: Set<String> = emptySet(),
    val activeTab: AppTab = AppTab.DISCOVER,
    val regionFilter: RegionCode = RegionCode.ALL,
    val genreFilter: GenreCategory = GenreCategory.ALL,
    val searchQuery: String = "",
    val sourceMode: SourceMode = SourceMode.RADIO,
    val currentStation: RadioStation? = StationCatalog.curatedStations.firstOrNull(),
    val currentTrack: AudioTrack? = null,
    val currentTrackArt: ImageBitmap? = null,
    val trackQueue: List<AudioTrack> = emptyList(),
    val trackPlayMode: TrackPlayMode = TrackPlayMode.LOOP_ALL,
    val replayGainEnabled: Boolean = true,
    val activeReplayGainDb: Float = 0f,
    val currentTrackLyrics: List<LyricLine> = emptyList(),
    val lyricsSourceLabel: String? = null,
    val lyricsLoading: Boolean = false,
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val errorMessage: String? = null,
    val isReconnecting: Boolean = false,
    val reconnectSecondsLeft: Int = 0,
    val elapsedSeconds: Int = 0,
    val trackPositionMs: Long = 0L,
    val trackDurationMs: Long = 0L,
    val sleepSecondsLeft: Int? = null,
    val activeSleepMinutes: Int? = null,
    val pauseAutoExitMinutes: Int = PreferencesStore.DEFAULT_PAUSE_AUTO_EXIT_MINUTES,
    val pauseExitSecondsLeft: Int? = null,
    val volume: Float = 0.9f,
    val isMuted: Boolean = false,
    val favorites: List<String> = emptyList(),
    val recentIds: List<String> = emptyList(),
    val eqPreset: EqPreset = EqPreset.BALANCED,
    val boostDb: Int = 0,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val glassOpacity: Float = 0.72f,
    val ecoGlassEnabled: Boolean = false,
    // Music library sub-tab & local library state
    val librarySubTab: LibrarySubTab = LibrarySubTab.LOCAL,
    val localTracks: List<AudioTrack> = emptyList(),
    val localSearchQuery: String = "",
    val localGroupBy: LocalGroupBy = LocalGroupBy.ALL,
    val localSortOrder: TrackSortOrder = TrackSortOrder.TITLE,
    val selectedLocalGroupKey: String? = null,
    val filterShortLocalAudio: Boolean = true,
    val localScanning: Boolean = false,
    val localPermissionGranted: Boolean = false,
    val localFolders: List<LocalFolderEntry> = emptyList(),
    val localManualFileCount: Int = 0,
    val localStatusMessage: String? = null,
    // WebDAV remote browser state
    val webdavConnection: WebDavConnection? = null,
    val webdavProfiles: List<SavedWebDavProfile> = emptyList(),
    val activeWebDavProfileId: String? = null,
    val webdavPinnedFolders: List<PinnedWebDavFolder> = emptyList(),
    val webdavSavedUrl: String = "",
    val webdavSavedPath: String = "/",
    val webdavSavedUser: String = "",
    val webdavCurrentPath: String = "/",
    val webdavEntries: List<WebDavEntry> = emptyList(),
    val webdavSearchQuery: String = "",
    val webdavLoading: Boolean = false,
    val webdavQueueBuilding: Boolean = false,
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
    // Track album cover & lyrics cache state
    val trackCovers: Map<String, ImageBitmap> = emptyMap(),
    val autoFetchTrackCovers: Boolean = true,
    val trackCoverCacheCount: Int = 0,
    val trackCoverCacheBytes: Long = 0L,
    val autoFetchLyrics: Boolean = true,
    val lyricsCacheCount: Int = 0,
    val lyricsCacheBytes: Long = 0L,
    // Media3 SimpleCache configurable stats
    val mediaCacheUsedBytes: Long = 0L,
    val mediaCacheMaxBytes: Long = PlaybackCacheManager.DEFAULT_MAX_CACHE_BYTES,
    val mediaCacheActiveMaxBytes: Long = PlaybackCacheManager.DEFAULT_MAX_CACHE_BYTES,
    val mediaCacheEntryCount: Int = 0,
    // Live TV state
    val customTvChannels: List<TvChannel> = emptyList(),
    val tvSubscriptions: List<TvM3uSubscription> = emptyList(),
    val tvRefreshingSubIds: Set<String> = emptySet(),
    val currentTvChannel: TvChannel? = TvChannelCatalog.curatedChannels.firstOrNull(),
    val tvPauseSignal: Long = 0L,
) {
    val allTvChannels: List<TvChannel>
        get() = customTvChannels + TvChannelCatalog.curatedChannels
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

    val filteredLocalTracks: List<AudioTrack>
        get() {
            val q = localSearchQuery.trim().lowercase()
            val searched = if (q.isEmpty()) {
                localTracks
            } else {
                localTracks.filter { track ->
                    val haystack =
                        "${track.title} ${track.artist} ${track.album} ${track.extension} ${track.folderLabel}".lowercase()
                    haystack.contains(q)
                }
            }
            val grouped = if (localGroupBy != LocalGroupBy.ALL && selectedLocalGroupKey != null) {
                searched.filter { groupKeyForTrack(it, localGroupBy) == selectedLocalGroupKey }
            } else {
                searched
            }
            return when (localSortOrder) {
                TrackSortOrder.TITLE -> grouped.sortedWith(
                    compareBy<AudioTrack> { it.title.lowercase() }.thenBy { it.artist.lowercase() }
                )
                TrackSortOrder.ARTIST -> grouped.sortedWith(
                    compareBy<AudioTrack> { it.artist.ifBlank { "\uFFFF" }.lowercase() }.thenBy { it.title.lowercase() }
                )
                TrackSortOrder.QUALITY_SIZE -> grouped.sortedWith(
                    compareByDescending<AudioTrack> { it.sizeBytes }.thenBy { it.title.lowercase() }
                )
                TrackSortOrder.DURATION -> grouped.sortedWith(
                    compareByDescending<AudioTrack> { it.durationMs }.thenBy { it.title.lowercase() }
                )
            }
        }

    val localGroupBuckets: List<Pair<String, Int>>
        get() {
            if (localGroupBy == LocalGroupBy.ALL) return emptyList()
            val q = localSearchQuery.trim().lowercase()
            val pool = if (q.isEmpty()) {
                localTracks
            } else {
                localTracks.filter { track ->
                    "${track.title} ${track.artist} ${track.album} ${track.extension} ${track.folderLabel}"
                        .lowercase()
                        .contains(q)
                }
            }
            return pool.groupingBy { groupKeyForTrack(it, localGroupBy) }
                .eachCount()
                .entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { it.key to it.value }
        }

    val filteredWebDavEntries: List<WebDavEntry>
        get() {
            val q = webdavSearchQuery.trim().lowercase()
            if (q.isEmpty()) return webdavEntries
            return webdavEntries.filter { entry ->
                val haystack = "${entry.name} ${entry.title} ${entry.artist} ${entry.extension}".lowercase()
                haystack.contains(q)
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

    companion object {
        fun groupKeyForTrack(track: AudioTrack, groupBy: LocalGroupBy): String = when (groupBy) {
            LocalGroupBy.ALL -> "全部"
            LocalGroupBy.FOLDER -> track.folderLabel.ifBlank { "未知目录" }
            LocalGroupBy.ARTIST -> track.artist.ifBlank { "未知歌手" }
            LocalGroupBy.ALBUM -> track.album.ifBlank { "未知专辑" }
            LocalGroupBy.FORMAT -> track.extension.ifBlank { "AUDIO" }
        }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesStore(application)
    private val secureCreds = SecureCredentialStore(application)
    private val webDavClient = WebDavClient()
    private val coverCacheManager = CoverCacheManager(application)
    private val localScanner = LocalMusicScanner(application)
    private val trackCoverManager = TrackCoverManager(application)
    private val tagHelper = AudioTagAndLyricsHelper(application)
    private val trackCoverSemaphore = Semaphore(3)
    private val inFlightTrackCoverKeys = ConcurrentHashMap.newKeySet<String>()
    private val tvHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var controllerConnecting = false
    private var pendingPlaybackAction: (() -> Unit)? = null
    private var pausedAtMs: Long = 0L

    private var wantsPlayback = false
    private var pendingSleepMinutes: Int? = null
    private var pausedRadioCleanupJob: Job? = null
    private var coverSyncJob: Job? = null
    private var localScanJob: Job? = null
    private var trackArtJob: Job? = null
    private var trackEnhanceJob: Job? = null

    private fun buildInitialState(): RadioUiState {
        val customRadio = prefs.loadCustomRadioStations()
        PlaybackBridge.customStations = customRadio
        val combinedStations = StationCatalog.curatedStations + customRadio

        val lastStation = prefs.loadLastStationId()
            ?.let { id -> combinedStations.find { it.id == id } }
            ?: combinedStations.firstOrNull()
        val snapshot = prefs.loadResumeSnapshot()
        val profiles = secureCreds.loadProfiles()
        val activeProfileId = secureCreds.getActiveProfileId()
        val pinned = secureCreds.loadPinnedFolders()

        val initialMode = snapshot?.sourceMode ?: SourceMode.RADIO
        val restoredTrack = if (initialMode.isTrackMode) snapshot?.track else null
        val restoredPos = if (initialMode.isTrackMode && restoredTrack != null) snapshot?.positionMs ?: 0L else 0L

        val customTv = prefs.loadCustomTvChannels()
        val combinedTv = customTv + TvChannelCatalog.curatedChannels
        val lastTv = prefs.loadLastTvChannelId()
            ?.let { id -> combinedTv.find { it.id == id } }
            ?: combinedTv.firstOrNull()

        return RadioUiState(
            stations = combinedStations,
            customStations = customRadio,
            radioSubscriptions = prefs.loadRadioSubscriptions(),
            coverCacheTotal = combinedStations.size,
            currentStation = snapshot?.stationId
                ?.let { id -> combinedStations.find { it.id == id } }
                ?: lastStation,
            sourceMode = if (restoredTrack != null) initialMode else SourceMode.RADIO,
            currentTrack = restoredTrack,
            trackQueue = if (restoredTrack != null) listOf(restoredTrack) else emptyList(),
            trackPositionMs = restoredPos,
            trackDurationMs = restoredTrack?.durationMs ?: 0L,
            trackPlayMode = prefs.loadTrackPlayMode(),
            replayGainEnabled = prefs.loadReplayGainEnabled(),
            volume = prefs.loadVolume(),
            isMuted = prefs.loadIsMuted(),
            favorites = prefs.loadFavorites(),
            recentIds = prefs.loadRecentIds(),
            eqPreset = prefs.loadEqPreset(),
            boostDb = prefs.loadBoostDb(),
            themePreference = prefs.loadThemePreference(),
            glassOpacity = prefs.loadGlassOpacity(),
            ecoGlassEnabled = prefs.loadEcoGlassEnabled(),
            pauseAutoExitMinutes = prefs.loadPauseAutoExitMinutes(),
            librarySubTab = prefs.loadLibrarySubTab(),
            localGroupBy = prefs.loadLocalGroupBy(),
            localSortOrder = prefs.loadLocalSortOrder(),
            filterShortLocalAudio = prefs.loadFilterShortLocalAudio(),
            localPermissionGranted = localScanner.hasAudioPermission(),
            localFolders = localScanner.toFolderEntries(prefs.loadLocalFolderUris()),
            localManualFileCount = prefs.loadLocalFileUris().size,
            autoFetchTrackCovers = prefs.loadAutoTrackCovers(),
            autoFetchLyrics = prefs.loadAutoFetchLyrics(),
            mediaCacheMaxBytes = prefs.loadMediaCacheMaxBytes(),
            mediaCacheActiveMaxBytes = prefs.loadMediaCacheMaxBytes(),
            webdavProfiles = profiles,
            activeWebDavProfileId = activeProfileId,
            webdavPinnedFolders = pinned,
            webdavSavedUrl = prefs.loadLastWebDavUrl(),
            webdavSavedPath = prefs.loadLastWebDavPath(),
            webdavSavedUser = prefs.loadLastWebDavUsername(),
            customTvChannels = customTv,
            tvSubscriptions = prefs.loadTvSubscriptions(),
            currentTvChannel = lastTv,
        )
    }

    private fun activeController(): MediaController? = mediaController?.takeIf { it.isConnected }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (mediaController === controller) {
                runCatching { controller.removeListener(playerListener) }
                mediaController = null
                controllerConnecting = false
                wantsPlayback = false
                pausedRadioCleanupJob?.cancel()
                _uiState.update {
                    it.copy(
                        status = if (it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.CONNECTING) {
                            PlaybackStatus.IDLE
                        } else {
                            it.status
                        },
                        isReconnecting = false,
                        reconnectSecondsLeft = 0,
                    )
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val state = _uiState.value
            if (playbackState == Player.STATE_ENDED && wantsPlayback && state.sourceMode.isTrackMode) {
                val ctrl = activeController()
                if (ctrl == null || ctrl.mediaItemCount <= 1) {
                    playNextTrackInQueue()
                    return
                }
            }
            syncPlaybackState()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val state = _uiState.value
            val radioRecovery = PlaybackBridge.radioRecoveryState.value
            val trackRecovery = PlaybackBridge.trackRecoveryState.value
            val serviceRecoveringRadio = !state.sourceMode.isTrackMode &&
                (radioRecovery.isReconnecting || radioRecovery.waitingForNetwork || PlaybackBridge.serviceWantsRadioPlayback)
            val serviceRecoveringTrack = state.sourceMode == SourceMode.WEBDAV &&
                (trackRecovery.isReconnecting || trackRecovery.waitingForNetwork || PlaybackBridge.serviceWantsTrackRecovery)
            val serviceRecovering = serviceRecoveringRadio || serviceRecoveringTrack
            if (playWhenReady) {
                wantsPlayback = true
                pausedAtMs = 0L
                pausedRadioCleanupJob?.cancel()
                _uiState.update { it.copy(tvPauseSignal = it.tvPauseSignal + 1L) }
            } else if (!serviceRecovering) {
                wantsPlayback = false
                if (pausedAtMs == 0L) {
                    pausedAtMs = System.currentTimeMillis()
                }
                if (!state.sourceMode.isTrackMode) {
                    schedulePausedRadioCleanup()
                }
            }
            syncPlaybackState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncPlaybackState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val state = _uiState.value
            if (!state.sourceMode.isTrackMode) {
                if (mediaItem != null) {
                    val matchedStation = state.stations.find { it.id == mediaItem.mediaId }
                    if (matchedStation != null && matchedStation.id != state.currentStation?.id) {
                        _uiState.update {
                            it.copy(
                                currentStation = matchedStation,
                                recentIds = prefs.loadRecentIds(),
                            )
                        }
                    }
                }
                return
            }
            if (mediaItem == null) return
            val matched = state.trackQueue.firstOrNull { it.id == mediaItem.mediaId } ?: return
            if (matched.id != state.currentTrack?.id) {
                onActiveTrackChangedInService(matched)
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val state = _uiState.value
            val track = state.currentTrack ?: return
            if (!state.sourceMode.isTrackMode) return

            val liveTitle = mediaMetadata.title?.toString()?.trim().orEmpty()
            val liveArtist = mediaMetadata.artist?.toString()?.trim().orEmpty()
            val liveAlbum = mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
            if (liveTitle.isNotBlank() || liveArtist.isNotBlank() || liveAlbum.isNotBlank()) {
                val updated = track.copy(
                    title = if (liveTitle.isNotBlank() && track.artist.isBlank() && liveArtist.isNotBlank()) liveTitle else track.title,
                    artist = track.artist.ifBlank { liveArtist },
                    album = track.album.ifBlank { liveAlbum },
                )
                if (updated != track) {
                    _uiState.update { s ->
                        s.copy(
                            currentTrack = if (s.currentTrack?.id == track.id) updated else s.currentTrack,
                            trackQueue = s.trackQueue.map { if (it.id == updated.id) updated else it },
                        )
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlaybackError(error)
        }
    }

    init {
        PlaybackBridge.currentEqPreset = _uiState.value.eqPreset
        PlaybackBridge.currentBoostDb = _uiState.value.boostDb
        PlaybackBridge.baseVolume = _uiState.value.volume
        PlaybackBridge.isMuted = _uiState.value.isMuted
        PlaybackBridge.replayGainEnabled = _uiState.value.replayGainEnabled
        PlaybackBridge.isTrackQueueActive = _uiState.value.sourceMode.isTrackMode
        PlaybackBridge.pauseAutoExitMinutes = _uiState.value.pauseAutoExitMinutes
        PlaybackBridge.onNextRequested = { playNext() }
        PlaybackBridge.onPreviousRequested = { playPrev() }

        viewModelScope.launch {
            PlaybackBridge.radioRecoveryState.collect { recovery ->
                val state = _uiState.value
                if (state.sourceMode.isTrackMode) return@collect
                when {
                    recovery.isReconnecting || recovery.waitingForNetwork -> {
                        wantsPlayback = true
                        _uiState.update {
                            it.copy(
                                status = PlaybackStatus.CONNECTING,
                                isReconnecting = true,
                                reconnectSecondsLeft = recovery.reconnectSecondsLeft,
                                errorMessage = recovery.errorMessage,
                            )
                        }
                    }
                    recovery.terminalFailed -> {
                        wantsPlayback = false
                        _uiState.update {
                            it.copy(
                                status = PlaybackStatus.ERROR,
                                isReconnecting = false,
                                reconnectSecondsLeft = 0,
                                errorMessage = recovery.errorMessage,
                            )
                        }
                    }
                    state.isReconnecting -> {
                        _uiState.update {
                            it.copy(
                                isReconnecting = false,
                                reconnectSecondsLeft = 0,
                                errorMessage = null,
                            )
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            PlaybackBridge.trackRecoveryState.collect { recovery ->
                val state = _uiState.value
                if (!state.sourceMode.isTrackMode) return@collect
                when {
                    recovery.isReconnecting || recovery.waitingForNetwork -> {
                        wantsPlayback = true
                        _uiState.update {
                            it.copy(
                                status = PlaybackStatus.CONNECTING,
                                isReconnecting = true,
                                reconnectSecondsLeft = recovery.reconnectSecondsLeft,
                                errorMessage = recovery.errorMessage,
                            )
                        }
                    }
                    recovery.terminalFailed -> {
                        wantsPlayback = false
                        _uiState.update {
                            it.copy(
                                status = PlaybackStatus.ERROR,
                                isReconnecting = false,
                                reconnectSecondsLeft = 0,
                                errorMessage = recovery.errorMessage,
                            )
                        }
                    }
                    state.isReconnecting -> {
                        _uiState.update {
                            it.copy(
                                isReconnecting = false,
                                reconnectSecondsLeft = 0,
                                errorMessage = null,
                            )
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            PlaybackBridge.sleepTimerState.collect { sleep ->
                _uiState.update {
                    it.copy(
                        sleepSecondsLeft = sleep.sleepSecondsLeft,
                        activeSleepMinutes = sleep.activeSleepMinutes,
                    )
                }
            }
        }

        viewModelScope.launch {
            PlaybackBridge.pauseExitSecondsLeft.collect { secondsLeft ->
                _uiState.update { it.copy(pauseExitSecondsLeft = secondsLeft) }
            }
        }

        connectMediaController()
        startTickerLoop()
        initCoverCache()
        initLocalLibrary()
        refreshMediaCacheStats()
        autoReconnectWebDavIfConfigured()
        refreshDueRadioSubscriptions()

        _uiState.value.currentTrack?.let { restored ->
            if (_uiState.value.sourceMode.isTrackMode) {
                ensureWebDavAuthForTrack(restored)
                loadTrackCoverAndEnhancements(restored)
            }
        }
    }

    private fun initCoverCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val stations = _uiState.value.stations
            val (diskMap, summary) = coverCacheManager.loadDiskCache(stations)
            val (tcCount, tcBytes) = trackCoverManager.cacheStats()
            val (lrcCount, lrcBytes) = tagHelper.cacheStats()
            _uiState.update {
                it.copy(
                    cachedCovers = diskMap,
                    coverCacheCount = summary.cachedCount,
                    coverCacheTotal = summary.totalCount,
                    coverCacheBytes = summary.totalBytes,
                    trackCoverCacheCount = tcCount,
                    trackCoverCacheBytes = tcBytes,
                    lyricsCacheCount = lrcCount,
                    lyricsCacheBytes = lrcBytes,
                )
            }
            refreshCoverCache(force = false)
        }
    }

    fun refreshMediaCacheStats() {
        viewModelScope.launch(Dispatchers.IO) {
            val stats = PlaybackCacheManager.getStats(getApplication())
            _uiState.update {
                it.copy(
                    mediaCacheUsedBytes = stats.usedBytes,
                    mediaCacheMaxBytes = stats.maxBytes,
                    mediaCacheActiveMaxBytes = stats.activeMaxBytes,
                    mediaCacheEntryCount = stats.cachedEntryCount,
                )
            }
        }
    }

    fun setMediaCacheMaxBytes(maxBytes: Long) {
        val normalized = PlaybackCacheManager.setConfiguredMaxBytes(getApplication(), maxBytes)
        prefs.saveMediaCacheMaxBytes(normalized)
        _uiState.update { it.copy(mediaCacheMaxBytes = normalized) }
        refreshMediaCacheStats()
    }

    fun clearMediaAudioCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val stats = PlaybackCacheManager.clearCache(getApplication())
            _uiState.update {
                it.copy(
                    mediaCacheUsedBytes = stats.usedBytes,
                    mediaCacheMaxBytes = stats.maxBytes,
                    mediaCacheActiveMaxBytes = stats.activeMaxBytes,
                    mediaCacheEntryCount = stats.cachedEntryCount,
                )
            }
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

    fun onAppForegrounded() {
        val ctrl = activeController()
        if (ctrl == null) {
            connectMediaController(force = true)
        } else {
            syncOnControllerAttached(ctrl)
        }
        refreshMediaCacheStats()
        if (_uiState.value.activeTab == AppTab.TV) {
            refreshDueTvSubscriptions()
        }
    }

    private fun connectMediaController(force: Boolean = false) {
        if (activeController() != null && !force) return
        if (controllerConnecting && !force) return

        mediaController?.let { stale ->
            if (!stale.isConnected || force) {
                runCatching { stale.removeListener(playerListener) }
                mediaController = null
            } else {
                return
            }
        }
        controllerFuture?.let { prevFuture ->
            if (!prevFuture.isDone) {
                prevFuture.cancel(false)
            }
            runCatching { MediaController.releaseFuture(prevFuture) }
            controllerFuture = null
        }

        controllerConnecting = true
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, RadioPlaybackService::class.java))
        val future = MediaController.Builder(app, token)
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (controllerFuture !== future) return@addListener
                controllerConnecting = false
                try {
                    val controller = future.get()
                    if (!controller.isConnected) {
                        mediaController = null
                        return@addListener
                    }
                    mediaController = controller
                    controller.addListener(playerListener)
                    applyVolumeToController()
                    syncDspToService()
                    syncPauseAutoExitToService()
                    pendingSleepMinutes?.let { mins ->
                        pendingSleepMinutes = null
                        sendSleepTimerCommand(mins)
                    }

                    val pending = pendingPlaybackAction
                    pendingPlaybackAction = null
                    if (pending != null) {
                        pending.invoke()
                    } else {
                        syncOnControllerAttached(controller)
                    }
                } catch (_: Exception) {
                    mediaController = null
                    val hadPending = pendingPlaybackAction != null
                    pendingPlaybackAction = null
                    if (hadPending) {
                        wantsPlayback = false
                        _uiState.update {
                            it.copy(
                                status = PlaybackStatus.ERROR,
                                isReconnecting = false,
                                reconnectSecondsLeft = 0,
                                errorMessage = "播放服务连接失败，请点击重试",
                            )
                        }
                    }
                }
            },
            ContextCompat.getMainExecutor(app)
        )
    }

    private fun syncOnControllerAttached(ctrl: MediaController) {
        val sleep = PlaybackBridge.sleepTimerState.value
        val recovery = PlaybackBridge.radioRecoveryState.value
        val trackRecovery = PlaybackBridge.trackRecoveryState.value
        val activelyPlayingOrConnecting = ctrl.isPlaying ||
            (ctrl.playbackState == Player.STATE_BUFFERING && ctrl.playWhenReady)
        val serviceRecoveringRadio = !PlaybackBridge.isTrackQueueActive &&
            (recovery.isReconnecting || recovery.waitingForNetwork || PlaybackBridge.serviceWantsRadioPlayback)
        val serviceRecoveringTrack = PlaybackBridge.isTrackQueueActive &&
            (trackRecovery.isReconnecting || trackRecovery.waitingForNetwork || PlaybackBridge.serviceWantsTrackRecovery)

        if (activelyPlayingOrConnecting) {
            pausedAtMs = 0L
            pausedRadioCleanupJob?.cancel()
            val activeMediaId = ctrl.currentMediaItem?.mediaId
            val matchedStation = activeMediaId?.let { id ->
                _uiState.value.stations.find { it.id == id }
            }
            if (matchedStation != null) {
                wantsPlayback = true
                PlaybackBridge.isTrackQueueActive = false
                PlaybackBridge.activeReplayGainTrackId = null
                PlaybackBridge.activeReplayGainDb = 0f
                _uiState.update {
                    it.copy(
                        sourceMode = SourceMode.RADIO,
                        currentStation = matchedStation,
                        recentIds = prefs.loadRecentIds(),
                        activeReplayGainDb = 0f,
                        sleepSecondsLeft = sleep.sleepSecondsLeft,
                        activeSleepMinutes = sleep.activeSleepMinutes,
                    )
                }
            } else if (activeMediaId != null) {
                val matchedTrack = _uiState.value.trackQueue.find { it.id == activeMediaId }
                    ?: _uiState.value.localTracks.find { it.id == activeMediaId }
                if (matchedTrack != null) {
                    val cachedRg = PlaybackBridge.trackReplayGainCache[matchedTrack.id] ?: 0f
                    wantsPlayback = true
                    PlaybackBridge.isTrackQueueActive = true
                    PlaybackBridge.activeReplayGainTrackId = matchedTrack.id
                    PlaybackBridge.activeReplayGainDb = cachedRg
                    _uiState.update {
                        it.copy(
                            sourceMode = if (matchedTrack.source == TrackSource.LOCAL) SourceMode.LOCAL else SourceMode.WEBDAV,
                            currentTrack = matchedTrack,
                            activeReplayGainDb = cachedRg,
                            sleepSecondsLeft = sleep.sleepSecondsLeft,
                            activeSleepMinutes = sleep.activeSleepMinutes,
                        )
                    }
                }
            }
        } else if (serviceRecoveringRadio) {
            wantsPlayback = true
            pausedAtMs = 0L
            pausedRadioCleanupJob?.cancel()
            val matchedStation = (ctrl.currentMediaItem?.mediaId ?: recovery.stationId)?.let { id ->
                _uiState.value.stations.find { it.id == id }
            }
            _uiState.update {
                it.copy(
                    sourceMode = SourceMode.RADIO,
                    currentStation = matchedStation ?: it.currentStation,
                    status = PlaybackStatus.CONNECTING,
                    isReconnecting = recovery.isReconnecting || recovery.waitingForNetwork,
                    reconnectSecondsLeft = recovery.reconnectSecondsLeft,
                    errorMessage = recovery.errorMessage,
                    sleepSecondsLeft = sleep.sleepSecondsLeft,
                    activeSleepMinutes = sleep.activeSleepMinutes,
                )
            }
            return
        } else if (serviceRecoveringTrack) {
            wantsPlayback = true
            pausedAtMs = 0L
            val activeTrackId = ctrl.currentMediaItem?.mediaId ?: trackRecovery.trackId
            val matchedTrack = activeTrackId?.let { id ->
                _uiState.value.trackQueue.find { it.id == id }
                    ?: _uiState.value.localTracks.find { it.id == id }
            }
            _uiState.update {
                it.copy(
                    sourceMode = SourceMode.WEBDAV,
                    currentTrack = matchedTrack ?: it.currentTrack,
                    status = PlaybackStatus.CONNECTING,
                    isReconnecting = trackRecovery.isReconnecting || trackRecovery.waitingForNetwork,
                    reconnectSecondsLeft = trackRecovery.reconnectSecondsLeft,
                    errorMessage = trackRecovery.errorMessage,
                    sleepSecondsLeft = sleep.sleepSecondsLeft,
                    activeSleepMinutes = sleep.activeSleepMinutes,
                )
            }
            return
        } else {
            wantsPlayback = false

            val isStalePausedRadio = !_uiState.value.sourceMode.isTrackMode &&
                ctrl.mediaItemCount > 0 &&
                (ctrl.playbackState == Player.STATE_BUFFERING ||
                    ctrl.playerError != null ||
                    (pausedAtMs > 0L && (System.currentTimeMillis() - pausedAtMs) > RADIO_PAUSE_STALE_MS))
            if (isStalePausedRadio) {
                runCatching {
                    ctrl.stop()
                    ctrl.clearMediaItems()
                }
                _uiState.update {
                    it.copy(
                        status = PlaybackStatus.PAUSED,
                        errorMessage = null,
                        isReconnecting = false,
                        reconnectSecondsLeft = 0,
                        sleepSecondsLeft = sleep.sleepSecondsLeft,
                        activeSleepMinutes = sleep.activeSleepMinutes,
                    )
                }
                return
            } else if (ctrl.playbackState == Player.STATE_IDLE || ctrl.playbackState == Player.STATE_ENDED) {
                _uiState.update {
                    it.copy(
                        status = if (recovery.terminalFailed) {
                            PlaybackStatus.ERROR
                        } else if (it.status == PlaybackStatus.PAUSED) {
                            PlaybackStatus.PAUSED
                        } else {
                            PlaybackStatus.IDLE
                        },
                        isReconnecting = false,
                        reconnectSecondsLeft = 0,
                        errorMessage = if (recovery.terminalFailed) recovery.errorMessage else it.errorMessage,
                        sleepSecondsLeft = sleep.sleepSecondsLeft,
                        activeSleepMinutes = sleep.activeSleepMinutes,
                    )
                }
            }
        }
        syncPlaybackState()
    }

    private fun startTickerLoop() {
        viewModelScope.launch {
            var radioMsAccumulator = 0L
            var saveSnapshotAccumulator = 0L
            while (true) {
                val tickMs = if (_uiState.value.sourceMode.isTrackMode) 250L else 1000L
                delay(tickMs)
                val state = _uiState.value
                val ctrl = activeController()
                if (state.status == PlaybackStatus.PLAYING) {
                    if (!state.sourceMode.isTrackMode) {
                        radioMsAccumulator += tickMs
                        if (radioMsAccumulator >= 1000L) {
                            val secDelta = (radioMsAccumulator / 1000L).toInt()
                            radioMsAccumulator %= 1000L
                            _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + secDelta) }
                        }
                    } else if (ctrl != null) {
                        radioMsAccumulator = 0L
                        val pos = ctrl.currentPosition.coerceAtLeast(0L)
                        val dur = ctrl.duration.takeIf { it > 0 } ?: state.trackDurationMs
                        _uiState.update { it.copy(trackPositionMs = pos, trackDurationMs = dur) }
                        saveSnapshotAccumulator += tickMs
                        if (saveSnapshotAccumulator >= 4000L) {
                            saveSnapshotAccumulator = 0L
                            saveCurrentResumeSnapshot(pos)
                            refreshMediaCacheStats()
                        }
                    }
                } else {
                    radioMsAccumulator = 0L
                }
            }
        }
    }

    private fun saveCurrentResumeSnapshot(positionMs: Long = _uiState.value.trackPositionMs) {
        val state = _uiState.value
        prefs.saveResumeSnapshot(
            PlaybackResumeSnapshot(
                sourceMode = state.sourceMode,
                stationId = state.currentStation?.id,
                track = if (state.sourceMode.isTrackMode) state.currentTrack else null,
                positionMs = if (state.sourceMode.isTrackMode) positionMs else 0L,
            )
        )
    }

    private fun syncPlaybackState() {
        val ctrl = activeController()
        if (ctrl == null) {
            _uiState.update {
                it.copy(
                    status = if (pendingPlaybackAction != null) PlaybackStatus.CONNECTING else PlaybackStatus.IDLE,
                )
            }
            return
        }

        val currentStatus = _uiState.value.status
        val isRadioMode = !_uiState.value.sourceMode.isTrackMode
        val isWebDavMode = _uiState.value.sourceMode == SourceMode.WEBDAV
        val recovery = PlaybackBridge.radioRecoveryState.value
        val trackRecovery = PlaybackBridge.trackRecoveryState.value
        val serviceRecovering = if (isRadioMode) {
            recovery.isReconnecting || recovery.waitingForNetwork
        } else {
            isWebDavMode && (trackRecovery.isReconnecting || trackRecovery.waitingForNetwork)
        }
        val activeIntent = wantsPlayback || ctrl.playWhenReady || pendingPlaybackAction != null || serviceRecovering
        val newStatus = when {
            serviceRecovering -> PlaybackStatus.CONNECTING
            isRadioMode && recovery.terminalFailed && !ctrl.isPlaying -> PlaybackStatus.ERROR
            isWebDavMode && trackRecovery.terminalFailed && !ctrl.isPlaying -> PlaybackStatus.ERROR
            ctrl.playerError != null -> {
                if (!activeIntent) {
                    if (currentStatus == PlaybackStatus.PAUSED) PlaybackStatus.PAUSED else PlaybackStatus.IDLE
                } else if ((isRadioMode && PlaybackBridge.serviceWantsRadioPlayback) ||
                    (isWebDavMode && PlaybackBridge.serviceWantsTrackRecovery)
                ) {
                    PlaybackStatus.CONNECTING
                } else {
                    PlaybackStatus.ERROR
                }
            }
            ctrl.isPlaying -> PlaybackStatus.PLAYING
            ctrl.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE -> PlaybackStatus.PAUSED
            ctrl.playbackState == Player.STATE_BUFFERING -> {
                when {
                    activeIntent -> PlaybackStatus.CONNECTING
                    currentStatus == PlaybackStatus.PAUSED || ctrl.mediaItemCount > 0 -> PlaybackStatus.PAUSED
                    else -> PlaybackStatus.IDLE
                }
            }
            ctrl.playbackState == Player.STATE_READY && !ctrl.playWhenReady -> PlaybackStatus.PAUSED
            ctrl.playbackState == Player.STATE_ENDED -> {
                if (isRadioMode && PlaybackBridge.serviceWantsRadioPlayback) {
                    PlaybackStatus.CONNECTING
                } else {
                    wantsPlayback = false
                    PlaybackStatus.IDLE
                }
            }
            ctrl.playbackState == Player.STATE_IDLE && activeIntent -> PlaybackStatus.CONNECTING
            ctrl.playbackState == Player.STATE_IDLE -> when (currentStatus) {
                PlaybackStatus.PAUSED -> PlaybackStatus.PAUSED
                PlaybackStatus.ERROR -> PlaybackStatus.ERROR
                else -> PlaybackStatus.IDLE
            }
            else -> if (ctrl.playWhenReady) PlaybackStatus.CONNECTING else PlaybackStatus.PAUSED
        }

        val trackDur = if (_uiState.value.sourceMode.isTrackMode) {
            ctrl.duration.takeIf { it > 0 } ?: _uiState.value.trackDurationMs
        } else {
            _uiState.value.trackDurationMs
        }
        val trackPos = if (_uiState.value.sourceMode.isTrackMode && ctrl.mediaItemCount > 0) {
            ctrl.currentPosition.coerceAtLeast(0L)
        } else {
            _uiState.value.trackPositionMs
        }

        if (newStatus == PlaybackStatus.PLAYING) {
            pausedAtMs = 0L
            pausedRadioCleanupJob?.cancel()
            _uiState.update {
                it.copy(
                    status = newStatus,
                    trackPositionMs = trackPos,
                    trackDurationMs = trackDur,
                    errorMessage = null,
                    isReconnecting = false,
                    reconnectSecondsLeft = 0,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    status = newStatus,
                    trackPositionMs = trackPos,
                    trackDurationMs = trackDur,
                )
            }
        }
    }

    private fun isTransientNetworkPlaybackError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val state = _uiState.value
        val ctrl = activeController()
        // Ignore stale errors from a stream that was already paused or stopped
        if (!wantsPlayback &&
            ctrl?.playWhenReady != true &&
            !PlaybackBridge.serviceWantsRadioPlayback &&
            !PlaybackBridge.serviceWantsTrackRecovery
        ) {
            if (state.sourceMode == SourceMode.RADIO && ctrl != null && ctrl.mediaItemCount > 0) {
                runCatching {
                    ctrl.stop()
                    ctrl.clearMediaItems()
                }
            }
            _uiState.update {
                it.copy(
                    status = if (it.status == PlaybackStatus.PAUSED) PlaybackStatus.PAUSED else PlaybackStatus.IDLE,
                    isReconnecting = false,
                    reconnectSecondsLeft = 0,
                    errorMessage = null,
                )
            }
            return
        }

        if (state.sourceMode == SourceMode.RADIO) {
            // Live radio failover, live-window seek recovery, and auto-reconnect are owned by RadioPlaybackService.
            syncPlaybackState()
            return
        }

        if (state.sourceMode == SourceMode.WEBDAV &&
            (PlaybackBridge.serviceWantsTrackRecovery || isTransientNetworkPlaybackError(error))
        ) {
            // Remote WebDAV transient network-switch / IO recovery is owned by RadioPlaybackService.
            syncPlaybackState()
            return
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

    private fun schedulePausedRadioCleanup() {
        pausedRadioCleanupJob?.cancel()
        pausedRadioCleanupJob = viewModelScope.launch {
            delay(RADIO_PAUSE_STALE_MS)
            val state = _uiState.value
            val ctrl = activeController() ?: return@launch
            val recovery = PlaybackBridge.radioRecoveryState.value
            if (PlaybackBridge.serviceWantsRadioPlayback || recovery.isReconnecting || recovery.waitingForNetwork) {
                return@launch
            }
            if (!wantsPlayback &&
                !state.sourceMode.isTrackMode &&
                !ctrl.isPlaying &&
                !ctrl.playWhenReady &&
                ctrl.mediaItemCount > 0
            ) {
                runCatching {
                    ctrl.stop()
                    ctrl.clearMediaItems()
                }
                _uiState.update {
                    it.copy(
                        status = if (it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.CONNECTING) {
                            PlaybackStatus.PAUSED
                        } else {
                            it.status
                        },
                        isReconnecting = false,
                        reconnectSecondsLeft = 0,
                    )
                }
            }
        }
    }

    fun playStation(station: RadioStation) {
        val state = _uiState.value
        val ctrl = activeController()
        if (state.sourceMode == SourceMode.RADIO && state.currentStation?.id == station.id) {
            val isActuallyActive = state.status == PlaybackStatus.PLAYING ||
                state.isReconnecting ||
                (state.status == PlaybackStatus.CONNECTING && ctrl != null && wantsPlayback)
            if (isActuallyActive) {
                pausePlayback()
                return
            }
        }
        pausedRadioCleanupJob?.cancel()
        pausedAtMs = 0L
        wantsPlayback = true
        PlaybackBridge.isTrackQueueActive = false
        PlaybackBridge.serviceWantsRadioPlayback = true
        PlaybackBridge.serviceWantsTrackRecovery = false
        PlaybackBridge.clearRadioRecoveryState()
        PlaybackBridge.clearTrackRecoveryState()
        PlaybackBridge.activeReplayGainTrackId = null
        PlaybackBridge.activeReplayGainDb = 0f

        val updatedRecents = (listOf(station.id) + state.recentIds.filter { it != station.id }).take(12)
        prefs.saveRecentIds(updatedRecents)
        prefs.saveLastStationId(station.id)

        _uiState.update {
            it.copy(
                sourceMode = SourceMode.RADIO,
                currentStation = station,
                currentTrackArt = null,
                currentTrackLyrics = emptyList(),
                lyricsSourceLabel = null,
                activeReplayGainDb = 0f,
                elapsedSeconds = 0,
                status = PlaybackStatus.CONNECTING,
                errorMessage = null,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
                recentIds = updatedRecents,
                tvPauseSignal = it.tvPauseSignal + 1L,
            )
        }
        saveCurrentResumeSnapshot(0L)
        startStationPlayback(station)
    }

    private fun startStationPlayback(station: RadioStation) {
        val ctrl = activeController()
        if (ctrl == null) {
            pendingPlaybackAction = { startStationPlayback(station) }
            _uiState.update {
                it.copy(
                    status = PlaybackStatus.CONNECTING,
                    errorMessage = null,
                    isReconnecting = false,
                    reconnectSecondsLeft = 0,
                )
            }
            connectMediaController(force = true)
            return
        }
        pendingPlaybackAction = null
        _uiState.update {
            it.copy(
                status = PlaybackStatus.CONNECTING,
                errorMessage = null,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
            )
        }
        val url = station.streamUrl
        val isHls = station.isHls || url.contains(".m3u8", ignoreCase = true)

        val artBytes = coverCacheManager.getCachedCoverBytes(station)
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist("${station.frequency} · ${station.city}")
            .setAlbumTitle(station.currentProgram)
            .setDisplayTitle(station.name)
            .setSubtitle("${station.frequency} · ${station.city}")
        if (artBytes != null) {
            metaBuilder.setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        val itemBuilder = MediaItem.Builder()
            .setMediaId(station.id)
            .setUri(Uri.parse(url))
            .setMediaMetadata(metaBuilder.build())

        if (isHls) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        ctrl.repeatMode = Player.REPEAT_MODE_OFF
        ctrl.shuffleModeEnabled = false
        ctrl.setMediaItem(itemBuilder.build())
        ctrl.prepare()
        ctrl.play()
        applyVolumeToController()
    }

    fun playTrack(
        track: AudioTrack,
        queue: List<AudioTrack>,
        forceRestart: Boolean = false,
        startPositionMs: Long = 0L,
    ) {
        val state = _uiState.value
        val existingCtrl = activeController()
        if (!forceRestart && state.sourceMode.isTrackMode && state.currentTrack?.id == track.id) {
            val isActuallyActive = state.status == PlaybackStatus.PLAYING ||
                (state.status == PlaybackStatus.CONNECTING && existingCtrl != null && wantsPlayback)
            if (isActuallyActive) {
                pausePlayback()
                return
            }
        }
        pausedRadioCleanupJob?.cancel()
        pausedAtMs = 0L
        wantsPlayback = true
        PlaybackBridge.isTrackQueueActive = true
        PlaybackBridge.serviceWantsRadioPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        PlaybackBridge.clearRadioRecoveryState()
        PlaybackBridge.clearTrackRecoveryState()
        cancelRadioRecoveryInService()
        ensureWebDavAuthForTrack(track)

        val nextSourceMode = if (track.source == TrackSource.LOCAL) SourceMode.LOCAL else SourceMode.WEBDAV
        val normalizedQueue = queue.ifEmpty { listOf(track) }.let { q ->
            if (q.any { it.id == track.id }) q else listOf(track) + q
        }
        val coverKey = trackCoverCacheKey(track)
        val preloadedArt = _uiState.value.trackCovers[coverKey]

        _uiState.update {
            it.copy(
                sourceMode = nextSourceMode,
                currentTrack = track,
                currentTrackArt = preloadedArt,
                trackQueue = normalizedQueue,
                trackPositionMs = startPositionMs,
                trackDurationMs = track.durationMs,
                currentTrackLyrics = emptyList(),
                lyricsSourceLabel = null,
                status = PlaybackStatus.CONNECTING,
                errorMessage = null,
                isReconnecting = false,
                tvPauseSignal = it.tvPauseSignal + 1L,
            )
        }
        saveCurrentResumeSnapshot(startPositionMs)
        loadTrackCoverAndEnhancements(track)
        startTrackQueuePlayback(track, normalizedQueue, startPositionMs)
    }

    private fun onActiveTrackChangedInService(track: AudioTrack) {
        ensureWebDavAuthForTrack(track)
        val nextSourceMode = if (track.source == TrackSource.LOCAL) SourceMode.LOCAL else SourceMode.WEBDAV
        val coverKey = trackCoverCacheKey(track)
        val preloadedArt = _uiState.value.trackCovers[coverKey]
        _uiState.update {
            it.copy(
                sourceMode = nextSourceMode,
                currentTrack = track,
                currentTrackArt = preloadedArt,
                trackPositionMs = 0L,
                trackDurationMs = track.durationMs,
                currentTrackLyrics = emptyList(),
                lyricsSourceLabel = null,
            )
        }
        saveCurrentResumeSnapshot(0L)
        loadTrackCoverAndEnhancements(track)
        refreshMediaCacheStats()
    }

    private fun ensureWebDavAuthForTrack(track: AudioTrack) {
        if (track.source != TrackSource.WEBDAV) return
        if (WebDavAuthHolder.authHeaderForUrl(track.uri) != null) return
        val profiles = _uiState.value.webdavProfiles
        val activeId = _uiState.value.activeWebDavProfileId
        val matched = profiles.firstOrNull { sameHttpOrigin(it.serverUrl, track.uri) }
            ?: activeId?.let { id -> profiles.firstOrNull { it.id == id } }
            ?: return
        if (!matched.hasSavedPassword && matched.username.isBlank()) return
        if (matched.serverUrl.trim().startsWith("http://", ignoreCase = true) && !matched.allowCleartextHttp) {
            return
        }
        val password = secureCreds.getDecryptedPasswordOrNull(matched.id)
        if (password == null) {
            _uiState.update {
                it.copy(webdavError = "已保存的 WebDAV 密码无法解密，请重新输入密码并保存")
            }
            return
        }
        if (password.isNotEmpty() || !matched.hasSavedPassword) {
            WebDavAuthHolder.setCredentials(
                matched.serverUrl,
                matched.username,
                password,
                matched.allowCleartextHttp,
            )
        }
    }

    private fun sameHttpOrigin(urlA: String, urlB: String): Boolean {
        val a = runCatching { Uri.parse(urlA.trim()) }.getOrNull() ?: return false
        val b = runCatching { Uri.parse(urlB.trim()) }.getOrNull() ?: return false
        return a.scheme.equals(b.scheme, ignoreCase = true) &&
            a.host.equals(b.host, ignoreCase = true) &&
            a.port == b.port
    }

    private fun loadTrackCoverAndEnhancements(track: AudioTrack) {
        ensureWebDavAuthForTrack(track)
        val coverKey = trackCoverCacheKey(track)
        val preloadedArt = _uiState.value.trackCovers[coverKey]
        trackArtJob?.cancel()
        if (preloadedArt != null) {
            syncCurrentTrackMetadataToController(track)
        } else {
            trackArtJob = viewModelScope.launch {
                val bmp = trackCoverManager.resolveCover(
                    track = track,
                    allowNetwork = _uiState.value.autoFetchTrackCovers,
                )
                if (bmp != null) {
                    val (tcCount, tcBytes) = trackCoverManager.cacheStats()
                    _uiState.update { s ->
                        s.copy(
                            trackCovers = s.trackCovers + (coverKey to bmp),
                            currentTrackArt = if (s.currentTrack?.let(::trackCoverCacheKey) == coverKey) bmp else s.currentTrackArt,
                            trackCoverCacheCount = tcCount,
                            trackCoverCacheBytes = tcBytes,
                        )
                    }
                    val latestTrack = _uiState.value.currentTrack?.takeIf { it.id == track.id } ?: track
                    syncCurrentTrackMetadataToController(latestTrack)
                }
            }
        }

        trackEnhanceJob?.cancel()
        trackEnhanceJob = viewModelScope.launch {
            val cachedRg = PlaybackBridge.trackReplayGainCache[track.id] ?: 0f
            val rgChangedImmediately = PlaybackBridge.activeReplayGainTrackId != track.id ||
                PlaybackBridge.activeReplayGainDb != cachedRg
            PlaybackBridge.activeReplayGainTrackId = track.id
            PlaybackBridge.activeReplayGainDb = cachedRg
            _uiState.update { it.copy(lyricsLoading = true, lyricsSourceLabel = null, activeReplayGainDb = cachedRg) }
            if (rgChangedImmediately) {
                applyVolumeToController()
            }

            var resolvedTrack = track
            val tags = tagHelper.readHeaderTags(track)
            if (tags != null) {
                val rgDb = tags.replayGainTrackDb ?: 0f
                PlaybackBridge.cacheTrackReplayGain(track.id, rgDb)
                if (_uiState.value.currentTrack?.id == track.id) {
                    if (PlaybackBridge.activeReplayGainTrackId != track.id ||
                        PlaybackBridge.activeReplayGainDb != rgDb
                    ) {
                        PlaybackBridge.activeReplayGainTrackId = track.id
                        PlaybackBridge.activeReplayGainDb = rgDb
                        _uiState.update { it.copy(activeReplayGainDb = rgDb) }
                        applyVolumeToController()
                    }

                    val enrichedTitle = if (!tags.title.isNullOrBlank() && track.artist.isBlank() && !tags.artist.isNullOrBlank()) {
                        tags.title
                    } else {
                        track.title
                    }
                    val updatedTrack = track.copy(
                        title = enrichedTitle,
                        artist = track.artist.ifBlank { tags.artist.orEmpty() },
                        album = track.album.ifBlank { tags.album.orEmpty() },
                    )
                    resolvedTrack = updatedTrack
                    if (updatedTrack != track) {
                        _uiState.update { s ->
                            s.copy(
                                currentTrack = if (s.currentTrack?.id == track.id) updatedTrack else s.currentTrack,
                                trackQueue = s.trackQueue.map { if (it.id == updatedTrack.id) updatedTrack else it },
                            )
                        }
                        syncCurrentTrackMetadataToController(updatedTrack)
                    }
                }
            }

            val lrcResult = tagHelper.loadLyricsForTrack(
                track = resolvedTrack,
                inlineLyrics = tags?.embeddedLyrics,
                allowNetwork = _uiState.value.autoFetchLyrics,
            )
            val (lrcCount, lrcBytes) = tagHelper.cacheStats()
            if (_uiState.value.currentTrack?.id == track.id) {
                _uiState.update {
                    it.copy(
                        currentTrackLyrics = lrcResult.lines,
                        lyricsSourceLabel = lrcResult.sourceLabel,
                        lyricsLoading = false,
                        lyricsCacheCount = lrcCount,
                        lyricsCacheBytes = lrcBytes,
                    )
                }
            }
        }
    }

    private fun syncCurrentTrackMetadataToController(
        track: AudioTrack,
        artBytes: ByteArray? = null,
    ) {
        val ctrl = activeController() ?: return
        if (!_uiState.value.sourceMode.isTrackMode) return
        if (_uiState.value.currentTrack?.id != track.id) return
        val idx = ctrl.currentMediaItemIndex
        if (idx < 0 || idx >= ctrl.mediaItemCount) return
        val existing = ctrl.getMediaItemAt(idx)
        if (existing.mediaId != track.id) return
        val resolvedArt = artBytes ?: trackCoverManager.getCachedCoverBytes(track)
        val updated = buildMediaItemForTrack(
            track = track,
            includeArtworkBytes = true,
            overrideArtworkBytes = resolvedArt,
        )
        if (existing.mediaMetadata != updated.mediaMetadata) {
            ctrl.replaceMediaItem(idx, updated)
        }
    }

    private fun buildMediaItemForTrack(
        track: AudioTrack,
        includeArtworkBytes: Boolean,
        overrideArtworkBytes: ByteArray? = null,
    ): MediaItem {
        val fallbackLabel = if (track.source == TrackSource.LOCAL) "本地音乐" else "远程 WebDAV 曲库"
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { fallbackLabel })
            .setAlbumTitle(track.album.ifBlank { "星海FM · ${track.extension}" })
            .setDisplayTitle(track.title)
            .setSubtitle(track.artist.ifBlank { fallbackLabel })

        if (includeArtworkBytes) {
            (overrideArtworkBytes ?: trackCoverManager.getCachedCoverBytes(track))?.let { bytes ->
                if (bytes.size <= 200_000) {
                    metaBuilder.setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
        }

        val builder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(metaBuilder.build())

        if (track.source == TrackSource.WEBDAV) {
            builder.setCustomCacheKey("${PlaybackCacheManager.TRACK_CACHE_KEY_PREFIX}${track.id.hashCode()}_${track.sizeBytes}")
        }
        return builder.build()
    }

    private fun startTrackQueuePlayback(
        track: AudioTrack,
        queue: List<AudioTrack>,
        startPositionMs: Long,
    ) {
        val ctrl = activeController()
        if (ctrl == null) {
            pendingPlaybackAction = { startTrackQueuePlayback(track, queue, startPositionMs) }
            _uiState.update { it.copy(status = PlaybackStatus.CONNECTING, errorMessage = null) }
            connectMediaController(force = true)
            return
        }
        pendingPlaybackAction = null

        val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val mediaItems = queue.mapIndexed { idx, item ->
            buildMediaItemForTrack(item, includeArtworkBytes = (idx == startIndex))
        }

        applyTrackPlayModeToController(ctrl, _uiState.value.trackPlayMode)
        ctrl.setMediaItems(mediaItems, startIndex, startPositionMs.coerceAtLeast(0L))
        ctrl.prepare()
        ctrl.play()
        applyVolumeToController()
    }

    private fun applyTrackPlayModeToController(ctrl: MediaController, mode: TrackPlayMode) {
        when (mode) {
            TrackPlayMode.LOOP_ALL -> {
                ctrl.repeatMode = Player.REPEAT_MODE_ALL
                ctrl.shuffleModeEnabled = false
            }
            TrackPlayMode.SINGLE_LOOP -> {
                ctrl.repeatMode = Player.REPEAT_MODE_ONE
                ctrl.shuffleModeEnabled = false
            }
            TrackPlayMode.SHUFFLE -> {
                ctrl.repeatMode = Player.REPEAT_MODE_ALL
                ctrl.shuffleModeEnabled = true
            }
        }
    }

    fun cycleTrackPlayMode() {
        val next = when (_uiState.value.trackPlayMode) {
            TrackPlayMode.LOOP_ALL -> TrackPlayMode.SINGLE_LOOP
            TrackPlayMode.SINGLE_LOOP -> TrackPlayMode.SHUFFLE
            TrackPlayMode.SHUFFLE -> TrackPlayMode.LOOP_ALL
        }
        prefs.saveTrackPlayMode(next)
        _uiState.update { it.copy(trackPlayMode = next) }
        activeController()?.let { ctrl ->
            if (_uiState.value.sourceMode.isTrackMode) {
                applyTrackPlayModeToController(ctrl, next)
            }
        }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        prefs.saveReplayGainEnabled(enabled)
        PlaybackBridge.replayGainEnabled = enabled
        _uiState.update { it.copy(replayGainEnabled = enabled) }
        applyVolumeToController()
    }

    fun playWebDavTrack(entry: WebDavEntry, queue: List<WebDavEntry>) {
        playTrack(entry.toAudioTrack(), queue.map { it.toAudioTrack() })
    }

    fun playWebDavFolderRecursive() {
        val conn = _uiState.value.webdavConnection ?: return
        val path = _uiState.value.webdavCurrentPath
        viewModelScope.launch {
            _uiState.update { it.copy(webdavQueueBuilding = true, webdavError = null) }
            webDavClient.listDirectoryRecursive(conn, path)
                .onSuccess { tracks ->
                    _uiState.update { it.copy(webdavQueueBuilding = false) }
                    if (tracks.isEmpty()) {
                        _uiState.update { it.copy(webdavError = "当前目录及子目录下未发现受支持的音频文件") }
                    } else {
                        playTrack(tracks.first(), tracks, forceRestart = true)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            webdavQueueBuilding = false,
                            webdavError = err.message ?: "递归读取子目录失败",
                        )
                    }
                }
        }
    }

    fun playRandomLocalTrack() {
        val pool = _uiState.value.filteredLocalTracks.ifEmpty { _uiState.value.localTracks }
        if (pool.isEmpty()) return
        val candidates = pool.filter { it.id != _uiState.value.currentTrack?.id }.ifEmpty { pool }
        playTrack(candidates.random(), pool)
    }

    private fun playNextTrackInQueue() {
        val state = _uiState.value
        val queue = state.trackQueue
        if (queue.isEmpty()) {
            wantsPlayback = false
            syncPlaybackState()
            return
        }
        val idx = state.currentTrack?.let { cur -> queue.indexOfFirst { it.id == cur.id } } ?: -1
        val next = when (state.trackPlayMode) {
            TrackPlayMode.SINGLE_LOOP -> queue[idx.coerceAtLeast(0)]
            TrackPlayMode.SHUFFLE -> queue.filter { it.id != state.currentTrack?.id }.ifEmpty { queue }.random()
            TrackPlayMode.LOOP_ALL -> queue[(idx + 1) % queue.size]
        }
        playTrack(next, queue, forceRestart = true)
    }

    fun togglePlayPause() {
        val state = _uiState.value
        val ctrl = activeController()
        if (ctrl == null) {
            if (state.sourceMode.isTrackMode && state.currentTrack != null) {
                playTrack(
                    track = state.currentTrack,
                    queue = state.trackQueue,
                    startPositionMs = state.trackPositionMs,
                )
            } else {
                val target = state.currentStation ?: state.stations.firstOrNull() ?: return
                playStation(target)
            }
            return
        }
        if (state.status == PlaybackStatus.PLAYING || state.isReconnecting || (state.status == PlaybackStatus.CONNECTING && wantsPlayback)) {
            pausePlayback()
        } else if (state.sourceMode.isTrackMode && state.currentTrack != null) {
            wantsPlayback = true
            if (ctrl.mediaItemCount == 0 ||
                ctrl.playbackState == Player.STATE_IDLE ||
                ctrl.playbackState == Player.STATE_ENDED ||
                state.status == PlaybackStatus.ERROR ||
                ctrl.currentMediaItem?.mediaId != state.currentTrack.id
            ) {
                playTrack(
                    track = state.currentTrack,
                    queue = state.trackQueue,
                    forceRestart = true,
                    startPositionMs = state.trackPositionMs,
                )
            } else {
                pausedAtMs = 0L
                _uiState.update { it.copy(tvPauseSignal = it.tvPauseSignal + 1L) }
                ctrl.play()
            }
        } else {
            val target = state.currentStation ?: state.stations.firstOrNull() ?: return
            val mediaMismatch = ctrl.currentMediaItem?.mediaId != target.id
            val staleOrUnprepared = ctrl.mediaItemCount == 0 ||
                ctrl.playbackState == Player.STATE_IDLE ||
                ctrl.playbackState == Player.STATE_ENDED ||
                state.status == PlaybackStatus.ERROR ||
                mediaMismatch
            val pausedLong = pausedAtMs > 0L && (System.currentTimeMillis() - pausedAtMs) > 12_000L
            if (staleOrUnprepared || pausedLong) {
                playStation(target)
            } else {
                wantsPlayback = true
                pausedAtMs = 0L
                _uiState.update { it.copy(tvPauseSignal = it.tvPauseSignal + 1L) }
                ctrl.play()
            }
        }
    }

    private fun pausePlayback() {
        wantsPlayback = false
        pendingPlaybackAction = null
        pausedAtMs = System.currentTimeMillis()
        PlaybackBridge.serviceWantsRadioPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        PlaybackBridge.clearRadioRecoveryState()
        PlaybackBridge.clearTrackRecoveryState()
        cancelRadioRecoveryInService()
        val pos = activeController()?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.trackPositionMs
        activeController()?.pause()
        _uiState.update {
            it.copy(
                status = PlaybackStatus.PAUSED,
                trackPositionMs = if (it.sourceMode.isTrackMode) pos else it.trackPositionMs,
                isReconnecting = false,
                reconnectSecondsLeft = 0,
                errorMessage = null,
            )
        }
        saveCurrentResumeSnapshot(pos)
        if (!_uiState.value.sourceMode.isTrackMode) {
            schedulePausedRadioCleanup()
        }
    }

    fun playNext() {
        val state = _uiState.value
        if (state.sourceMode.isTrackMode && state.trackQueue.isNotEmpty()) {
            val ctrl = activeController()
            if (ctrl != null && ctrl.mediaItemCount > 1) {
                if (ctrl.hasNextMediaItem()) {
                    ctrl.seekToNextMediaItem()
                } else {
                    ctrl.seekTo(0, 0L)
                }
                ctrl.play()
                return
            }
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
        if (state.sourceMode.isTrackMode && state.trackQueue.isNotEmpty()) {
            val ctrl = activeController()
            if (ctrl != null && ctrl.mediaItemCount > 1) {
                if (ctrl.currentPosition > 3_500L) {
                    ctrl.seekTo(0L)
                } else if (ctrl.hasPreviousMediaItem()) {
                    ctrl.seekToPreviousMediaItem()
                } else {
                    ctrl.seekTo(ctrl.mediaItemCount - 1, 0L)
                }
                ctrl.play()
                return
            }
            val queue = state.trackQueue
            val idx = state.currentTrack?.let { cur -> queue.indexOfFirst { it.id == cur.id } } ?: 0
            playTrack(queue[(idx - 1 + queue.size) % queue.size], queue, forceRestart = true)
            return
        }
        val list = state.stations
        if (list.isEmpty()) return
        val idx = state.currentStation?.let { cur -> list.indexOfFirst { it.id == cur.id } } ?: 0
        playStation(list[(idx - 1 + list.size) % list.size])
    }

    fun playRandom() {
        val state = _uiState.value
        if (state.sourceMode == SourceMode.LOCAL && state.localTracks.isNotEmpty()) {
            playRandomLocalTrack()
            return
        }
        val list = state.stations
        if (list.isEmpty()) return
        val pool = list.filter { it.id != state.currentStation?.id }.ifEmpty { list }
        playStation(pool.random())
    }

    fun seekTrack(positionMs: Long) {
        if (!_uiState.value.sourceMode.isTrackMode) return
        val ctrl = activeController() ?: return
        val clamped = positionMs.coerceIn(0L, _uiState.value.trackDurationMs.coerceAtLeast(positionMs))
        ctrl.seekTo(clamped)
        _uiState.update { it.copy(trackPositionMs = clamped) }
        saveCurrentResumeSnapshot(clamped)
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        val muted = clamped == 0f
        prefs.saveVolume(clamped)
        prefs.saveIsMuted(muted)
        PlaybackBridge.baseVolume = clamped
        PlaybackBridge.isMuted = muted
        _uiState.update { it.copy(volume = clamped, isMuted = muted) }
        applyVolumeToController()
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        prefs.saveIsMuted(nextMuted)
        PlaybackBridge.isMuted = nextMuted
        _uiState.update { it.copy(isMuted = nextMuted) }
        applyVolumeToController()
    }

    private fun applyVolumeToController() {
        val s = _uiState.value
        PlaybackBridge.baseVolume = s.volume
        PlaybackBridge.isMuted = s.isMuted
        PlaybackBridge.replayGainEnabled = s.replayGainEnabled
        PlaybackBridge.isTrackQueueActive = s.sourceMode.isTrackMode
        activeController()?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_UPDATE_VOLUME, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }

    private fun cancelRadioRecoveryInService() {
        activeController()?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_CANCEL_RADIO_RECOVERY, Bundle.EMPTY),
            Bundle.EMPTY
        )
    }

    private fun sendSleepTimerCommand(minutes: Int) {
        val args = Bundle().apply {
            putInt(RadioPlaybackService.EXTRA_SLEEP_MINUTES, minutes)
        }
        activeController()?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_SET_SLEEP_TIMER, Bundle.EMPTY),
            args
        )
    }

    fun setSleepTimer(minutes: Int?) {
        val normalized = minutes?.takeIf { it > 0 }?.coerceIn(1, 240)
        val ctrl = activeController()
        if (ctrl == null) {
            pendingSleepMinutes = normalized ?: 0
            connectMediaController(force = true)
            _uiState.update {
                it.copy(
                    sleepSecondsLeft = normalized?.let { m -> m * 60 },
                    activeSleepMinutes = normalized,
                )
            }
            return
        }
        pendingSleepMinutes = null
        sendSleepTimerCommand(normalized ?: 0)
    }

    fun setPauseAutoExitMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(0, 240)
        prefs.savePauseAutoExitMinutes(clamped)
        PlaybackBridge.pauseAutoExitMinutes = clamped
        _uiState.update {
            it.copy(
                pauseAutoExitMinutes = clamped,
                pauseExitSecondsLeft = if (clamped <= 0) null else it.pauseExitSecondsLeft,
            )
        }
        syncPauseAutoExitToService()
    }

    private fun syncPauseAutoExitToService() {
        val args = Bundle().apply {
            putInt(RadioPlaybackService.EXTRA_PAUSE_EXIT_MINUTES, _uiState.value.pauseAutoExitMinutes)
        }
        activeController()?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_UPDATE_PAUSE_EXIT, Bundle.EMPTY),
            args
        )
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
        activeController()?.sendCustomCommand(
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

    fun setEcoGlassEnabled(enabled: Boolean) {
        prefs.saveEcoGlassEnabled(enabled)
        _uiState.update { it.copy(ecoGlassEnabled = enabled) }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == AppTab.TV) {
            refreshDueTvSubscriptions()
        }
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
        if (open) refreshMediaCacheStats()
        _uiState.update { it.copy(settingsOpen = open) }
    }

    fun setDetailStation(station: RadioStation?) {
        _uiState.update { it.copy(detailStation = station) }
    }

    // Local Music Library Operations
    fun selectLibrarySubTab(subTab: LibrarySubTab) {
        prefs.saveLibrarySubTab(subTab)
        _uiState.update { it.copy(librarySubTab = subTab) }
    }

    fun setLocalSearchQuery(query: String) {
        _uiState.update { it.copy(localSearchQuery = query) }
    }

    fun setLocalGroupBy(groupBy: LocalGroupBy) {
        prefs.saveLocalGroupBy(groupBy)
        _uiState.update { it.copy(localGroupBy = groupBy, selectedLocalGroupKey = null) }
    }

    fun selectLocalGroupKey(key: String?) {
        _uiState.update { it.copy(selectedLocalGroupKey = key) }
    }

    fun setLocalSortOrder(order: TrackSortOrder) {
        prefs.saveLocalSortOrder(order)
        _uiState.update { it.copy(localSortOrder = order) }
    }

    fun setFilterShortLocalAudio(enabled: Boolean) {
        prefs.saveFilterShortLocalAudio(enabled)
        _uiState.update { it.copy(filterShortLocalAudio = enabled) }
        scanLocalMusic(silent = true)
    }

    fun requiredAudioPermission(): String = localScanner.requiredAudioPermission()

    fun hasAudioPermission(): Boolean = localScanner.hasAudioPermission()

    private fun initLocalLibrary() {
        val hasPerm = localScanner.hasAudioPermission()
        val hasFolders = prefs.loadLocalFolderUris().isNotEmpty()
        val hasFiles = prefs.loadLocalFileUris().isNotEmpty()
        if (hasPerm || hasFolders || hasFiles) {
            scanLocalMusic(silent = true)
        }
    }

    fun onAudioPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(localPermissionGranted = granted) }
        if (granted) {
            scanLocalMusic(silent = false)
        } else {
            _uiState.update {
                it.copy(localStatusMessage = "未授予音频读取权限，仍可使用「选目录」或「选文件」选取本地歌曲")
            }
        }
    }

    fun scanLocalMusic(silent: Boolean = false) {
        localScanJob?.cancel()
        localScanJob = viewModelScope.launch {
            val hasPerm = localScanner.hasAudioPermission()
            val folders = prefs.loadLocalFolderUris()
            val files = prefs.loadLocalFileUris()
            val metaCache = prefs.loadTrackMetaCache()
            val filterShort = _uiState.value.filterShortLocalAudio
            _uiState.update {
                it.copy(
                    localScanning = true,
                    localPermissionGranted = hasPerm,
                    localFolders = localScanner.toFolderEntries(folders),
                    localManualFileCount = files.size,
                    localStatusMessage = if (silent) it.localStatusMessage else null,
                )
            }
            val tracks = localScanner.scanLibrary(
                folderUris = folders,
                fileUris = files,
                includeMediaStore = hasPerm,
                cachedMeta = metaCache,
                filterShortAudio = filterShort,
            )
            val preloadedCovers = trackCoverManager.loadDiskCacheForTracks(tracks)
            val (tcCount, tcBytes) = trackCoverManager.cacheStats()
            _uiState.update {
                val shouldHydrateLocalQueue = it.sourceMode == SourceMode.LOCAL &&
                    it.trackQueue.size <= 1 &&
                    it.currentTrack != null &&
                    tracks.any { t -> t.id == it.currentTrack.id || t.uri == it.currentTrack.uri }
                val matchedCur = if (shouldHydrateLocalQueue) {
                    tracks.firstOrNull { t -> t.id == it.currentTrack?.id || t.uri == it.currentTrack?.uri }
                } else {
                    null
                }
                it.copy(
                    localTracks = tracks,
                    localScanning = false,
                    trackCovers = it.trackCovers + preloadedCovers,
                    trackCoverCacheCount = tcCount,
                    trackCoverCacheBytes = tcBytes,
                    currentTrack = matchedCur ?: it.currentTrack,
                    trackQueue = if (shouldHydrateLocalQueue) tracks else it.trackQueue,
                    trackDurationMs = matchedCur?.durationMs?.takeIf { d -> d > 0L } ?: it.trackDurationMs,
                    localStatusMessage = if (!silent && tracks.isEmpty()) {
                        "暂未发现可用音频，请确认设备中有 MP3/FLAC/M4A 等文件或尝试手动添加目录"
                    } else if (!silent) {
                        "扫描完成，已收录 ${tracks.size} 首本地音乐"
                    } else {
                        null
                    },
                )
            }

            // Enrich SAF / manual track durations & album tags in background
            val (enriched, updatedMetaCache) = localScanner.enrichMissingMetadata(tracks, metaCache, limit = 120)
            if (updatedMetaCache.size > metaCache.size) {
                prefs.saveTrackMetaCache(updatedMetaCache)
                val finalTracks = if (filterShort) {
                    enriched.filterNot { it.durationMs in 1L..29_999L }
                } else {
                    enriched
                }
                _uiState.update { s ->
                    val shouldRefreshQueue = s.sourceMode == SourceMode.LOCAL &&
                        s.currentTrack != null &&
                        s.trackQueue.size == tracks.size
                    s.copy(
                        localTracks = finalTracks,
                        trackQueue = if (shouldRefreshQueue) finalTracks else s.trackQueue,
                    )
                }
            }
        }
    }

    fun requestTrackCover(track: AudioTrack) {
        val key = trackCoverCacheKey(track)
        if (key in _uiState.value.trackCovers) return
        if (!inFlightTrackCoverKeys.add(key)) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bmp = trackCoverSemaphore.withPermit {
                    trackCoverManager.resolveCover(
                        track = track,
                        allowNetwork = _uiState.value.autoFetchTrackCovers,
                    )
                }
                if (bmp != null) {
                    val (tcCount, tcBytes) = trackCoverManager.cacheStats()
                    _uiState.update { state ->
                        state.copy(
                            trackCovers = state.trackCovers + (key to bmp),
                            currentTrackArt = if (state.currentTrack?.let(::trackCoverCacheKey) == key) bmp else state.currentTrackArt,
                            trackCoverCacheCount = tcCount,
                            trackCoverCacheBytes = tcBytes,
                        )
                    }
                    val activeTrack = _uiState.value.currentTrack
                    if (activeTrack != null && trackCoverCacheKey(activeTrack) == key) {
                        withContext(Dispatchers.Main) {
                            syncCurrentTrackMetadataToController(activeTrack)
                        }
                    }
                }
            } finally {
                inFlightTrackCoverKeys.remove(key)
            }
        }
    }

    fun setAutoFetchTrackCovers(enabled: Boolean) {
        prefs.saveAutoTrackCovers(enabled)
        if (enabled) {
            trackCoverManager.resetNegativeCache()
        }
        _uiState.update { it.copy(autoFetchTrackCovers = enabled) }
        if (enabled) {
            _uiState.value.currentTrack?.let { requestTrackCover(it) }
        }
    }

    fun clearTrackCoverCache() {
        viewModelScope.launch(Dispatchers.IO) {
            trackCoverManager.clearCache()
            _uiState.update {
                it.copy(
                    trackCovers = emptyMap(),
                    currentTrackArt = null,
                    trackCoverCacheCount = 0,
                    trackCoverCacheBytes = 0L,
                )
            }
        }
    }

    fun retryOnlineLyrics() {
        val track = _uiState.value.currentTrack ?: return
        if (!_uiState.value.sourceMode.isTrackMode) return
        trackEnhanceJob?.cancel()
        trackEnhanceJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsLoading = true) }
            val result = tagHelper.loadLyricsForTrack(
                track = track,
                allowNetwork = true,
                forceRefresh = true,
            )
            val (lrcCount, lrcBytes) = tagHelper.cacheStats()
            if (_uiState.value.currentTrack?.id == track.id) {
                _uiState.update {
                    it.copy(
                        currentTrackLyrics = result.lines,
                        lyricsSourceLabel = result.sourceLabel,
                        lyricsLoading = false,
                        lyricsCacheCount = lrcCount,
                        lyricsCacheBytes = lrcBytes,
                    )
                }
            }
        }
    }

    fun setAutoFetchLyrics(enabled: Boolean) {
        prefs.saveAutoFetchLyrics(enabled)
        if (enabled) {
            tagHelper.resetNegativeCache()
        }
        _uiState.update { it.copy(autoFetchLyrics = enabled) }
        if (enabled && _uiState.value.currentTrack != null && _uiState.value.currentTrackLyrics.isEmpty()) {
            retryOnlineLyrics()
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch(Dispatchers.IO) {
            tagHelper.clearCache()
            _uiState.update {
                it.copy(
                    lyricsCacheCount = 0,
                    lyricsCacheBytes = 0L,
                )
            }
        }
    }

    fun addLocalFolder(treeUri: Uri?) {
        if (treeUri == null) return
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val uriStr = treeUri.toString()
        val updated = (prefs.loadLocalFolderUris() + uriStr).distinct()
        prefs.saveLocalFolderUris(updated)
        scanLocalMusic(silent = false)
    }

    fun removeLocalFolder(uriString: String) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.releasePersistableUriPermission(
                Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val updated = prefs.loadLocalFolderUris().filterNot { it == uriString }
        prefs.saveLocalFolderUris(updated)
        scanLocalMusic(silent = false)
    }

    fun addLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        uris.forEach { uri ->
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val updated = (prefs.loadLocalFileUris() + uris.map { it.toString() }).distinct()
        prefs.saveLocalFileUris(updated)
        scanLocalMusic(silent = false)
    }

    fun clearManualLocalFiles() {
        val resolver = getApplication<Application>().contentResolver
        prefs.loadLocalFileUris().forEach { uriStr ->
            runCatching {
                resolver.releasePersistableUriPermission(
                    Uri.parse(uriStr),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        prefs.saveLocalFileUris(emptyList())
        scanLocalMusic(silent = false)
    }

    // WebDAV Remote Operations with Keystore-encrypted Profiles & Pinned Folders
    private fun autoReconnectWebDavIfConfigured() {
        val activeId = secureCreds.getActiveProfileId() ?: return
        val profile = _uiState.value.webdavProfiles.firstOrNull { it.id == activeId } ?: return
        if (!profile.autoConnect || !profile.hasSavedPassword) return
        if (profile.serverUrl.trim().startsWith("http://", ignoreCase = true) && !profile.allowCleartextHttp) {
            return
        }
        val decryptedPass = secureCreds.getDecryptedPasswordOrNull(profile.id)
        if (decryptedPass == null) {
            _uiState.update {
                it.copy(webdavError = "已保存的 WebDAV 密码无法解密，请重新输入密码连接")
            }
            return
        }
        if (decryptedPass.isBlank() && profile.username.isNotBlank()) return
        connectWebDav(
            serverUrl = profile.serverUrl,
            basePath = profile.basePath,
            username = profile.username,
            password = decryptedPass,
            profileName = profile.name,
            saveCredentials = true,
            autoConnect = profile.autoConnect,
            allowCleartextHttp = profile.allowCleartextHttp,
            initialPath = profile.lastPath,
            existingProfileId = profile.id,
        )
    }

    fun connectSavedWebDavProfile(profile: SavedWebDavProfile) {
        if (profile.serverUrl.trim().startsWith("http://", ignoreCase = true) && !profile.allowCleartextHttp) {
            _uiState.update {
                it.copy(
                    webdavSavedUrl = profile.serverUrl,
                    webdavSavedPath = profile.basePath,
                    webdavSavedUser = profile.username,
                    webdavError = "安全拦截：该配置使用 HTTP 明文协议，请在下方确认开启「允许 HTTP 明文发送凭据」后连接，或改用 https://",
                )
            }
            return
        }
        val decryptedPass = secureCreds.getDecryptedPasswordOrNull(profile.id)
        if (decryptedPass == null) {
            _uiState.update {
                it.copy(webdavError = "已保存的 WebDAV 密码无法通过系统密钥解密，请重新输入密码")
            }
            return
        }
        connectWebDav(
            serverUrl = profile.serverUrl,
            basePath = profile.basePath,
            username = profile.username,
            password = decryptedPass,
            profileName = profile.name,
            saveCredentials = profile.hasSavedPassword,
            autoConnect = profile.autoConnect,
            allowCleartextHttp = profile.allowCleartextHttp,
            initialPath = profile.lastPath,
            existingProfileId = profile.id,
        )
    }

    fun deleteSavedWebDavProfile(profileId: String) {
        val updated = secureCreds.deleteProfile(profileId)
        val remainingPins = secureCreds.loadPinnedFolders()
        if (_uiState.value.activeWebDavProfileId == profileId) {
            disconnectWebDav()
        }
        _uiState.update {
            it.copy(
                webdavProfiles = updated,
                webdavPinnedFolders = remainingPins,
                activeWebDavProfileId = if (it.activeWebDavProfileId == profileId) null else it.activeWebDavProfileId,
            )
        }
    }

    fun togglePinCurrentWebDavFolder() {
        val profileId = _uiState.value.activeWebDavProfileId ?: return
        val curPath = _uiState.value.webdavCurrentPath
        val label = curPath.trim('/').substringAfterLast('/').ifBlank { "根目录" }
        val updatedPins = secureCreds.togglePinnedFolder(profileId, curPath, label)
        _uiState.update { it.copy(webdavPinnedFolders = updatedPins) }
    }

    fun connectWebDav(
        serverUrl: String,
        basePath: String,
        username: String,
        password: String,
        profileName: String = "",
        saveCredentials: Boolean = true,
        autoConnect: Boolean = true,
        allowCleartextHttp: Boolean = false,
        initialPath: String = "/",
        existingProfileId: String? = null,
    ) {
        val trimmedUrl = serverUrl.trim()
        if (!trimmedUrl.startsWith("http://", ignoreCase = true) &&
            !trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            _uiState.update { it.copy(webdavError = "请输入以 http:// 或 https:// 开头的 WebDAV 地址") }
            return
        }
        val isCleartextHttp = trimmedUrl.startsWith("http://", ignoreCase = true)
        val cleanBase = basePath.trim().ifBlank { "/" }
        val cleanUser = username.trim()
        if (isCleartextHttp && !allowCleartextHttp) {
            _uiState.update {
                it.copy(
                    webdavError = "安全限制：http:// 会明文传输账号密码与音频，建议改用 https://；如确需在可信局域网连接，请开启「允许 HTTP 明文传输凭据」开关",
                )
            }
            return
        }

        val conn = WebDavConnection(trimmedUrl, cleanBase, cleanUser, password, allowCleartextHttp)
        prefs.saveWebDavProfile(trimmedUrl, cleanBase, cleanUser)
        WebDavAuthHolder.setCredentials(trimmedUrl, cleanUser, password, allowCleartextHttp)

        val profileId = existingProfileId ?: "${trimmedUrl.lowercase()}|$cleanBase|$cleanUser".hashCode().toString()
        val resolvedName = profileName.trim().ifBlank {
            runCatching { Uri.parse(trimmedUrl).host }.getOrNull().orEmpty().ifBlank { trimmedUrl }
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    webdavLoading = true,
                    webdavError = null,
                    webdavSavedUrl = trimmedUrl,
                    webdavSavedPath = cleanBase,
                    webdavSavedUser = cleanUser,
                )
            }
            val result = webDavClient.listDirectory(conn, initialPath)
            result.onSuccess { (path, entries) ->
                val audioTracks = entries.filter { !it.isDirectory }.map { it.toAudioTrack() }
                val preloaded = trackCoverManager.loadDiskCacheForTracks(audioTracks)
                val updatedProfiles = secureCreds.saveProfile(
                    id = profileId,
                    name = resolvedName,
                    serverUrl = trimmedUrl,
                    basePath = cleanBase,
                    username = cleanUser,
                    password = password,
                    savePassword = saveCredentials,
                    autoConnect = autoConnect,
                    lastPath = path,
                    allowCleartextHttp = allowCleartextHttp,
                )
                _uiState.update {
                    val dirTracks = entries.filter { e -> !e.isDirectory }.map { e -> e.toAudioTrack() }
                    val shouldHydrateWebDavQueue = it.sourceMode == SourceMode.WEBDAV &&
                        it.trackQueue.size <= 1 &&
                        it.currentTrack != null &&
                        dirTracks.any { t -> t.id == it.currentTrack.id || t.uri == it.currentTrack.uri }
                    it.copy(
                        webdavConnection = conn,
                        webdavProfiles = updatedProfiles,
                        activeWebDavProfileId = profileId,
                        webdavCurrentPath = path,
                        webdavEntries = entries,
                        webdavSearchQuery = "",
                        webdavLoading = false,
                        webdavError = null,
                        trackCovers = it.trackCovers + preloaded,
                        trackQueue = if (shouldHydrateWebDavQueue) dirTracks else it.trackQueue,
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

    fun setWebDavSearchQuery(query: String) {
        _uiState.update { it.copy(webdavSearchQuery = query) }
    }

    fun navigateWebDav(relativePath: String) {
        val conn = _uiState.value.webdavConnection ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(webdavLoading = true, webdavError = null, webdavSearchQuery = "") }
            webDavClient.listDirectory(conn, relativePath)
                .onSuccess { (path, entries) ->
                    val audioTracks = entries.filter { !it.isDirectory }.map { it.toAudioTrack() }
                    val preloaded = trackCoverManager.loadDiskCacheForTracks(audioTracks)
                    _uiState.value.activeWebDavProfileId?.let { pid ->
                        secureCreds.updateProfileLastPath(pid, path)
                    }
                    _uiState.update {
                        it.copy(
                            webdavCurrentPath = path,
                            webdavEntries = entries,
                            webdavLoading = false,
                            trackCovers = it.trackCovers + preloaded,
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
        val wasPlayingWebDav = _uiState.value.sourceMode == SourceMode.WEBDAV
        if (wasPlayingWebDav) {
            pausePlayback()
        }
        _uiState.update { state ->
            state.copy(
                webdavConnection = null,
                webdavCurrentPath = "/",
                webdavEntries = emptyList(),
                webdavSearchQuery = "",
                webdavError = null,
                sourceMode = if (wasPlayingWebDav) SourceMode.RADIO else state.sourceMode,
                currentTrack = if (wasPlayingWebDav) null else state.currentTrack,
                trackQueue = if (wasPlayingWebDav) emptyList() else state.trackQueue,
            )
        }
    }

    fun pauseForTvPlayback() {
        val state = _uiState.value
        if (state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.CONNECTING || state.isReconnecting) {
            pausePlayback()
        }
    }

    fun addCustomRadioStation(
        rawName: String,
        rawUrl: String,
        rawFrequency: String,
        rawCity: String,
        genre: GenreCategory,
        playAfterAdd: Boolean,
    ): Pair<Boolean, String> {
        val normalizedUrl = M3uParser.normalizeHttpUrl(rawUrl)
            ?: return false to "请输入有效的 http:// 或 https:// 电台直播流地址"
        val currentCustom = _uiState.value.customStations
        if (currentCustom.any { it.streamUrl.equals(normalizedUrl, ignoreCase = true) }) {
            return false to "该电台直播流地址已存在于自定义分类中"
        }

        val parsedHost = runCatching { Uri.parse(normalizedUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("")
        val cleanName = rawName.trim().ifBlank { parsedHost.ifBlank { "自定义电台" } }.take(40)
        val rawFreqClean = rawFrequency.trim().removePrefix("FM").removePrefix("fm").trim()
        val parsedFreq = rawFreqClean.toFloatOrNull()
        val freqNum = if (parsedFreq != null && parsedFreq.isFinite()) {
            parsedFreq.coerceIn(87.5f, 108.0f)
        } else {
            val hash = normalizedUrl.fold(0) { acc, ch -> (acc * 31 + ch.code) and 0x7fffffff }
            (88.0f + (hash % 190) / 10.0f)
        }
        val freqLabel = when {
            parsedFreq != null && parsedFreq.isFinite() -> "FM ${"%.1f".format(java.util.Locale.US, freqNum)}"
            rawFrequency.trim().isNotEmpty() -> rawFrequency.trim().take(12)
            else -> "WEB"
        }
        val city = rawCity.trim().ifBlank { "自定义" }.take(20)
        val isHls = normalizedUrl.contains(".m3u8", ignoreCase = true)
        val lower = normalizedUrl.lowercase()
        val codec = when {
            isHls -> "HLS"
            ".aac" in lower || "aac" in lower -> "AAC"
            ".ogg" in lower -> "OGG"
            ".flac" in lower -> "FLAC"
            else -> "MP3"
        }
        val effectiveGenre = if (genre == GenreCategory.ALL) GenreCategory.POP else genre
        val stationId = "custom_${System.currentTimeMillis().toString(36)}_${(normalizedUrl.hashCode() ushr 1).toString(36)}"

        val station = RadioStation(
            id = stationId,
            name = cleanName,
            subtitle = "用户自定义直播源",
            frequency = freqLabel,
            frequencyNum = freqNum,
            region = RegionCode.CUSTOM,
            city = city,
            genre = effectiveGenre,
            language = "自选",
            streamUrl = normalizedUrl,
            isHls = isHls,
            codec = codec,
            bitrate = 128,
            description = "由用户手动添加的广播流地址，支持随时收听与删除。",
            currentProgram = "自定义直播流",
            artworkKey = "studio",
            featured = false,
            schedule = emptyList(),
            isCustom = true,
        )

        val nextCustom = listOf(station) + currentCustom
        val combined = StationCatalog.curatedStations + nextCustom
        PlaybackBridge.customStations = nextCustom
        prefs.saveCustomRadioStations(nextCustom)
        _uiState.update {
            it.copy(
                customStations = nextCustom,
                stations = combined,
                regionFilter = RegionCode.CUSTOM,
                genreFilter = GenreCategory.ALL,
            )
        }
        if (playAfterAdd) {
            playStation(station)
        }
        return true to "已添加「$cleanName」到自定义电台"
    }

    fun deleteCustomRadioStation(stationId: String) {
        removeCustomRadioStationsByIds(setOf(stationId))
    }

    fun clearCustomRadioStations() {
        val ids = _uiState.value.customStations
            .filter { it.subscriptionId == null }
            .mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) return
        removeCustomRadioStationsByIds(ids)
    }

    fun importM3uRadioStations(
        rawText: String,
        defaultGenre: GenreCategory = GenreCategory.POP,
    ): Int {
        val parsed = M3uParser.parseRadioM3uText(
            rawText = rawText,
            defaultGenre = defaultGenre,
        )
        if (parsed.isEmpty()) return 0
        val currentCustom = _uiState.value.customStations
        val existingUrls = currentCustom.mapTo(mutableSetOf()) { it.streamUrl.lowercase() }
        val added = parsed.filter { it.streamUrl.lowercase() !in existingUrls }
        if (added.isEmpty()) return 0

        val nextCustom = added + currentCustom
        val combined = StationCatalog.curatedStations + nextCustom
        PlaybackBridge.customStations = nextCustom
        prefs.saveCustomRadioStations(nextCustom)
        _uiState.update {
            it.copy(
                customStations = nextCustom,
                stations = combined,
                regionFilter = RegionCode.CUSTOM,
                genreFilter = GenreCategory.ALL,
            )
        }
        return added.size
    }

    fun addRadioSubscription(
        name: String,
        rawUrl: String,
        refreshIntervalHours: Int = 2,
        onComplete: ((Boolean, String) -> Unit)? = null,
    ) {
        val normalizedUrl = M3uParser.normalizeHttpUrl(rawUrl)
        if (normalizedUrl == null) {
            onComplete?.invoke(false, "请输入有效的 http:// 或 https:// 电台 M3U 订阅地址")
            return
        }
        val subId = M3uParser.radioSubscriptionIdForUrl(normalizedUrl)
        val cleanName = name.trim().ifBlank { M3uParser.defaultRadioSubscriptionName(normalizedUrl) }.take(40)
        val clampedInterval = refreshIntervalHours.coerceIn(0, 168)
        val existing = _uiState.value.radioSubscriptions.firstOrNull { it.id == subId }
        val upserted = (existing ?: RadioM3uSubscription(
            id = subId,
            name = cleanName,
            url = normalizedUrl,
        )).copy(
            name = cleanName,
            url = normalizedUrl,
            refreshIntervalHours = clampedInterval,
            lastError = null,
        )
        val nextSubs = listOf(upserted) + _uiState.value.radioSubscriptions.filterNot { it.id == subId }
        prefs.saveRadioSubscriptions(nextSubs)
        _uiState.update { it.copy(radioSubscriptions = nextSubs) }
        refreshRadioSubscription(subId, onComplete)
    }

    fun updateRadioSubscriptionInterval(subId: String, refreshIntervalHours: Int) {
        val clamped = refreshIntervalHours.coerceIn(0, 168)
        val nextSubs = _uiState.value.radioSubscriptions.map { sub ->
            if (sub.id == subId) sub.copy(refreshIntervalHours = clamped) else sub
        }
        prefs.saveRadioSubscriptions(nextSubs)
        _uiState.update { it.copy(radioSubscriptions = nextSubs) }
    }

    fun deleteRadioSubscription(subId: String) {
        val nextSubs = _uiState.value.radioSubscriptions.filterNot { it.id == subId }
        prefs.saveRadioSubscriptions(nextSubs)
        val removedIds = _uiState.value.customStations
            .filter { it.subscriptionId == subId }
            .mapTo(mutableSetOf()) { it.id }
        _uiState.update { it.copy(radioSubscriptions = nextSubs) }
        if (removedIds.isNotEmpty()) {
            removeCustomRadioStationsByIds(removedIds)
        }
    }

    fun refreshDueRadioSubscriptions() {
        val now = System.currentTimeMillis()
        val state = _uiState.value
        state.radioSubscriptions.forEach { sub ->
            if (sub.refreshIntervalHours <= 0) return@forEach
            val intervalMs = sub.refreshIntervalHours * 3_600_000L
            val isDue = sub.lastUpdatedAt <= 0L || (now - sub.lastUpdatedAt) >= intervalMs
            if (isDue && sub.id !in state.radioRefreshingSubIds) {
                refreshRadioSubscription(sub.id)
            }
        }
    }

    fun refreshAllRadioSubscriptions(onComplete: ((Boolean, String) -> Unit)? = null) {
        val subs = _uiState.value.radioSubscriptions
        if (subs.isEmpty()) {
            onComplete?.invoke(false, "暂无已保存的电台 M3U 订阅")
            return
        }
        subs.forEach { sub ->
            refreshRadioSubscription(sub.id, if (subs.size == 1) onComplete else null)
        }
        if (subs.size > 1) {
            onComplete?.invoke(true, "正在同步 ${subs.size} 个电台 M3U 订阅源...")
        }
    }

    fun refreshRadioSubscription(
        subId: String,
        onComplete: ((Boolean, String) -> Unit)? = null,
    ) {
        val target = _uiState.value.radioSubscriptions.firstOrNull { it.id == subId } ?: return
        if (subId in _uiState.value.radioRefreshingSubIds) return

        _uiState.update { it.copy(radioRefreshingSubIds = it.radioRefreshingSubIds + subId) }

        viewModelScope.launch {
            val result = runCatching {
                val rawText = fetchRemoteM3uText(target.url)
                val parsed = M3uParser.parseRadioM3uText(
                    rawText = rawText,
                    subscriptionId = target.id,
                    subscriptionName = target.name,
                    sourceUrl = target.url,
                )
                if (parsed.isEmpty()) {
                    throw IllegalStateException("未在订阅地址中解析到有效 http(s) 电台流")
                }
                parsed
            }

            result.onSuccess { parsed ->
                val now = System.currentTimeMillis()
                val oldSubIds = _uiState.value.customStations
                    .filter { it.subscriptionId == subId }
                    .map { it.id }
                    .toSet()
                val manual = _uiState.value.customStations.filter { it.subscriptionId == null }
                val otherSubs = _uiState.value.customStations.filter {
                    it.subscriptionId != null && it.subscriptionId != subId
                }
                val nextCustom = manual + parsed + otherSubs
                val combined = StationCatalog.curatedStations + nextCustom
                val parsedIds = parsed.mapTo(mutableSetOf()) { it.id }
                val droppedIds = oldSubIds - parsedIds

                PlaybackBridge.customStations = nextCustom
                prefs.saveCustomRadioStations(nextCustom)

                val stateSnapshot = _uiState.value
                val nextFavorites = if (droppedIds.isNotEmpty()) {
                    stateSnapshot.favorites.filterNot { it in droppedIds }
                } else {
                    stateSnapshot.favorites
                }
                val nextRecents = if (droppedIds.isNotEmpty()) {
                    stateSnapshot.recentIds.filterNot { it in droppedIds }
                } else {
                    stateSnapshot.recentIds
                }
                if (nextFavorites.size != stateSnapshot.favorites.size) {
                    prefs.saveFavorites(nextFavorites)
                }
                if (nextRecents.size != stateSnapshot.recentIds.size) {
                    prefs.saveRecentIds(nextRecents)
                }

                _uiState.update { s ->
                    val nextSubs = s.radioSubscriptions.map { sub ->
                        if (sub.id == subId) {
                            sub.copy(
                                lastUpdatedAt = now,
                                channelCount = parsed.size,
                                lastError = null,
                            )
                        } else {
                            sub
                        }
                    }
                    prefs.saveRadioSubscriptions(nextSubs)
                    val active = s.currentStation
                    val nextCurrent = when {
                        active?.subscriptionId == subId -> {
                            parsed.firstOrNull { it.id == active.id }
                                ?: parsed.firstOrNull { it.name == active.name }
                                ?: parsed.firstOrNull()
                                ?: combined.firstOrNull()
                        }
                        else -> active ?: combined.firstOrNull()
                    }
                    if (nextCurrent != null && nextCurrent.id != active?.id) {
                        prefs.saveLastStationId(nextCurrent.id)
                    }
                    s.copy(
                        customStations = nextCustom,
                        stations = combined,
                        radioSubscriptions = nextSubs,
                        radioRefreshingSubIds = s.radioRefreshingSubIds - subId,
                        favorites = nextFavorites,
                        recentIds = nextRecents,
                        currentStation = nextCurrent,
                        detailStation = if (s.detailStation?.id in droppedIds) null else s.detailStation,
                    )
                }
                onComplete?.invoke(true, "已更新「${target.name}」，共 ${parsed.size} 套电台")
            }.onFailure { err ->
                val reason = err.message?.take(80).orEmpty().ifBlank { "网络或地址异常" }
                _uiState.update { s ->
                    val nextSubs = s.radioSubscriptions.map { sub ->
                        if (sub.id == subId) sub.copy(lastError = reason) else sub
                    }
                    prefs.saveRadioSubscriptions(nextSubs)
                    s.copy(
                        radioSubscriptions = nextSubs,
                        radioRefreshingSubIds = s.radioRefreshingSubIds - subId,
                    )
                }
                onComplete?.invoke(false, "更新「${target.name}」失败：$reason")
            }
        }
    }

    private fun removeCustomRadioStationsByIds(removedIds: Set<String>) {
        if (removedIds.isEmpty()) return
        val state = _uiState.value
        val nextCustom = state.customStations.filterNot { it.id in removedIds }
        val combined = StationCatalog.curatedStations + nextCustom
        val fallback = combined.firstOrNull()
        val nextFavorites = state.favorites.filterNot { it in removedIds }
        val nextRecents = state.recentIds.filterNot { it in removedIds }

        PlaybackBridge.customStations = nextCustom
        prefs.saveCustomRadioStations(nextCustom)
        if (nextFavorites.size != state.favorites.size) {
            prefs.saveFavorites(nextFavorites)
        }
        if (nextRecents.size != state.recentIds.size) {
            prefs.saveRecentIds(nextRecents)
        }

        val activeRemoved = state.currentStation?.id in removedIds
        if (activeRemoved && state.sourceMode == SourceMode.RADIO) {
            pausedRadioCleanupJob?.cancel()
            wantsPlayback = false
            PlaybackBridge.serviceWantsRadioPlayback = false
            PlaybackBridge.clearRadioRecoveryState()
            cancelRadioRecoveryInService()
            activeController()?.let { ctrl ->
                runCatching {
                    ctrl.pause()
                    ctrl.stop()
                }
            }
        }
        val nextCurrent = if (activeRemoved) fallback else state.currentStation
        if (activeRemoved && nextCurrent != null) {
            prefs.saveLastStationId(nextCurrent.id)
        }

        _uiState.update { s ->
            s.copy(
                customStations = nextCustom,
                stations = combined,
                favorites = nextFavorites,
                recentIds = nextRecents,
                currentStation = nextCurrent,
                detailStation = if (s.detailStation?.id in removedIds) null else s.detailStation,
                status = if (activeRemoved && s.sourceMode == SourceMode.RADIO) PlaybackStatus.IDLE else s.status,
                errorMessage = if (activeRemoved && s.sourceMode == SourceMode.RADIO) null else s.errorMessage,
                isReconnecting = if (activeRemoved && s.sourceMode == SourceMode.RADIO) false else s.isReconnecting,
                reconnectSecondsLeft = if (activeRemoved && s.sourceMode == SourceMode.RADIO) 0 else s.reconnectSecondsLeft,
            )
        }
        if (activeRemoved) {
            saveCurrentResumeSnapshot(0L)
        }
    }

    fun selectTvChannel(channel: TvChannel) {
        prefs.saveLastTvChannelId(channel.id)
        _uiState.update { it.copy(currentTvChannel = channel) }
    }

    fun addCustomTvChannel(name: String, rawUrl: String): TvChannel? {
        val channel = M3uParser.createCustomChannel(name, rawUrl) ?: return null
        val next = listOf(channel) + _uiState.value.customTvChannels.filter { it.streamUrl != channel.streamUrl }
        prefs.saveCustomTvChannels(next)
        prefs.saveLastTvChannelId(channel.id)
        _uiState.update {
            it.copy(
                customTvChannels = next,
                currentTvChannel = channel,
            )
        }
        return channel
    }

    fun importM3uTvChannels(rawText: String): Int {
        val parsed = M3uParser.parseM3uText(rawText)
        if (parsed.isEmpty()) return 0
        val existingUrls = _uiState.value.customTvChannels.mapTo(mutableSetOf()) { it.streamUrl }
        val added = parsed.filter { it.streamUrl !in existingUrls }
        if (added.isEmpty()) return 0
        val next = added + _uiState.value.customTvChannels
        prefs.saveCustomTvChannels(next)
        _uiState.update {
            it.copy(
                customTvChannels = next,
                currentTvChannel = it.currentTvChannel ?: added.firstOrNull(),
            )
        }
        return added.size
    }

    fun deleteCustomTvChannel(channelId: String) {
        val next = _uiState.value.customTvChannels.filterNot { it.id == channelId }
        prefs.saveCustomTvChannels(next)
        _uiState.update { state ->
            val fallback = (next + TvChannelCatalog.curatedChannels).firstOrNull()
            val nextCurrent = if (state.currentTvChannel?.id == channelId) fallback else state.currentTvChannel
            if (nextCurrent != null) prefs.saveLastTvChannelId(nextCurrent.id)
            state.copy(
                customTvChannels = next,
                currentTvChannel = nextCurrent,
            )
        }
    }

    fun clearCustomTvChannels() {
        val subChannels = _uiState.value.customTvChannels.filter { it.subscriptionId != null }
        prefs.saveCustomTvChannels(subChannels)
        _uiState.update { state ->
            val fallback = (subChannels + TvChannelCatalog.curatedChannels).firstOrNull()
            val nextCurrent = if (state.currentTvChannel?.isCustom == true && state.currentTvChannel.subscriptionId == null) {
                fallback
            } else {
                state.currentTvChannel
            }
            if (nextCurrent != null) prefs.saveLastTvChannelId(nextCurrent.id)
            state.copy(
                customTvChannels = subChannels,
                currentTvChannel = nextCurrent,
            )
        }
    }

    fun addTvSubscription(
        name: String,
        rawUrl: String,
        refreshIntervalHours: Int = 2,
        onComplete: ((Boolean, String) -> Unit)? = null,
    ) {
        val normalizedUrl = M3uParser.normalizeHttpUrl(rawUrl)
        if (normalizedUrl == null) {
            onComplete?.invoke(false, "请输入有效的 http:// 或 https:// 订阅地址")
            return
        }
        val subId = M3uParser.subscriptionIdForUrl(normalizedUrl)
        val cleanName = name.trim().ifBlank { M3uParser.defaultSubscriptionName(normalizedUrl) }.take(40)
        val clampedInterval = refreshIntervalHours.coerceIn(0, 168)
        val existing = _uiState.value.tvSubscriptions.firstOrNull { it.id == subId }
        val upserted = (existing ?: TvM3uSubscription(
            id = subId,
            name = cleanName,
            url = normalizedUrl,
        )).copy(
            name = cleanName,
            url = normalizedUrl,
            refreshIntervalHours = clampedInterval,
            lastError = null,
        )
        val nextSubs = listOf(upserted) + _uiState.value.tvSubscriptions.filterNot { it.id == subId }
        prefs.saveTvSubscriptions(nextSubs)
        _uiState.update { it.copy(tvSubscriptions = nextSubs) }
        refreshTvSubscription(subId, onComplete)
    }

    fun updateTvSubscriptionInterval(subId: String, refreshIntervalHours: Int) {
        val clamped = refreshIntervalHours.coerceIn(0, 168)
        val nextSubs = _uiState.value.tvSubscriptions.map { sub ->
            if (sub.id == subId) sub.copy(refreshIntervalHours = clamped) else sub
        }
        prefs.saveTvSubscriptions(nextSubs)
        _uiState.update { it.copy(tvSubscriptions = nextSubs) }
    }

    fun deleteTvSubscription(subId: String) {
        val nextSubs = _uiState.value.tvSubscriptions.filterNot { it.id == subId }
        val nextChannels = _uiState.value.customTvChannels.filterNot { it.subscriptionId == subId }
        prefs.saveTvSubscriptions(nextSubs)
        prefs.saveCustomTvChannels(nextChannels)
        _uiState.update { state ->
            val fallback = (nextChannels + TvChannelCatalog.curatedChannels).firstOrNull()
            val nextCurrent = if (state.currentTvChannel?.subscriptionId == subId) fallback else state.currentTvChannel
            if (nextCurrent != null) prefs.saveLastTvChannelId(nextCurrent.id)
            state.copy(
                tvSubscriptions = nextSubs,
                customTvChannels = nextChannels,
                currentTvChannel = nextCurrent,
            )
        }
    }

    fun refreshDueTvSubscriptions() {
        val now = System.currentTimeMillis()
        val state = _uiState.value
        state.tvSubscriptions.forEach { sub ->
            if (sub.refreshIntervalHours <= 0) return@forEach
            val intervalMs = sub.refreshIntervalHours * 3_600_000L
            val isDue = sub.lastUpdatedAt <= 0L || (now - sub.lastUpdatedAt) >= intervalMs
            if (isDue && sub.id !in state.tvRefreshingSubIds) {
                refreshTvSubscription(sub.id)
            }
        }
    }

    fun refreshAllTvSubscriptions(onComplete: ((Boolean, String) -> Unit)? = null) {
        val subs = _uiState.value.tvSubscriptions
        if (subs.isEmpty()) {
            onComplete?.invoke(false, "暂无已保存的 M3U 订阅")
            return
        }
        subs.forEach { sub ->
            refreshTvSubscription(sub.id, if (subs.size == 1) onComplete else null)
        }
        if (subs.size > 1) {
            onComplete?.invoke(true, "正在同步 ${subs.size} 个 M3U 订阅源...")
        }
    }

    fun refreshTvSubscription(
        subId: String,
        onComplete: ((Boolean, String) -> Unit)? = null,
    ) {
        val target = _uiState.value.tvSubscriptions.firstOrNull { it.id == subId } ?: return
        if (subId in _uiState.value.tvRefreshingSubIds) return

        _uiState.update { it.copy(tvRefreshingSubIds = it.tvRefreshingSubIds + subId) }

        viewModelScope.launch {
            val result = runCatching {
                val rawText = fetchRemoteM3uText(target.url)
                val parsed = M3uParser.parseM3uText(
                    rawText = rawText,
                    subscriptionId = target.id,
                    subscriptionName = target.name,
                    sourceUrl = target.url,
                )
                if (parsed.isEmpty()) {
                    throw IllegalStateException("未在订阅地址中解析到有效 http(s) 直播流")
                }
                parsed
            }

            result.onSuccess { parsed ->
                val now = System.currentTimeMillis()
                _uiState.update { state ->
                    val manual = state.customTvChannels.filter { it.subscriptionId == null }
                    val otherSubs = state.customTvChannels.filter {
                        it.subscriptionId != null && it.subscriptionId != subId
                    }
                    val nextChannels = manual + parsed + otherSubs
                    val nextSubs = state.tvSubscriptions.map { s ->
                        if (s.id == subId) {
                            s.copy(
                                lastUpdatedAt = now,
                                channelCount = parsed.size,
                                lastError = null,
                            )
                        } else {
                            s
                        }
                    }
                    val current = state.currentTvChannel
                    val nextCurrent = if (current?.subscriptionId == subId) {
                        parsed.firstOrNull { it.id == current.id }
                            ?: parsed.firstOrNull { it.name == current.name }
                            ?: parsed.firstOrNull()
                            ?: (nextChannels + TvChannelCatalog.curatedChannels).firstOrNull()
                    } else {
                        current ?: parsed.firstOrNull()
                    }
                    prefs.saveCustomTvChannels(nextChannels)
                    prefs.saveTvSubscriptions(nextSubs)
                    if (nextCurrent != null) prefs.saveLastTvChannelId(nextCurrent.id)
                    state.copy(
                        customTvChannels = nextChannels,
                        tvSubscriptions = nextSubs,
                        tvRefreshingSubIds = state.tvRefreshingSubIds - subId,
                        currentTvChannel = nextCurrent,
                    )
                }
                onComplete?.invoke(true, "已更新「${target.name}」，共 ${parsed.size} 个频道")
            }.onFailure { err ->
                val reason = err.message?.take(80).orEmpty().ifBlank { "网络或地址异常" }
                _uiState.update { state ->
                    val nextSubs = state.tvSubscriptions.map { s ->
                        if (s.id == subId) s.copy(lastError = reason) else s
                    }
                    prefs.saveTvSubscriptions(nextSubs)
                    state.copy(
                        tvSubscriptions = nextSubs,
                        tvRefreshingSubIds = state.tvRefreshingSubIds - subId,
                    )
                }
                onComplete?.invoke(false, "更新「${target.name}」失败：$reason")
            }
        }
    }

    private suspend fun fetchRemoteM3uText(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "XinghaiFM-Android/1.0")
            .header("Accept", "*/*")
            .build()
        tvHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("服务器返回 HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("订阅返回内容为空")
            val contentLength = body.contentLength()
            if (contentLength > MAX_M3U_DOWNLOAD_BYTES) {
                throw IllegalStateException("订阅文件超过 5 MB 限制")
            }
            val buffer = ByteArray(8192)
            val output = ByteArrayOutputStream()
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_M3U_DOWNLOAD_BYTES) {
                        throw IllegalStateException("订阅文件超过 5 MB 限制")
                    }
                    output.write(buffer, 0, read)
                }
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    override fun onCleared() {
        PlaybackBridge.onNextRequested = null
        PlaybackBridge.onPreviousRequested = null
        pendingPlaybackAction = null
        pendingSleepMinutes = null
        pausedRadioCleanupJob?.cancel()
        coverSyncJob?.cancel()
        localScanJob?.cancel()
        trackArtJob?.cancel()
        trackEnhanceJob?.cancel()
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onCleared()
    }

    private companion object {
        const val RADIO_PAUSE_STALE_MS = 12_000L
        const val MAX_M3U_DOWNLOAD_BYTES = 5L * 1024L * 1024L
    }
}
