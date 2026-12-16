@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.MainActivity
import com.xinghaifm.radio.R
import com.xinghaifm.radio.data.CoverCacheManager
import com.xinghaifm.radio.data.PlaybackResumeSnapshot
import com.xinghaifm.radio.data.PreferencesStore
import com.xinghaifm.radio.data.StationCatalog
import com.xinghaifm.radio.data.WebDavAuthHolder
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.model.isTrackMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.pow

data class ServiceRadioRecoveryState(
    val stationId: String? = null,
    val isReconnecting: Boolean = false,
    val reconnectSecondsLeft: Int = 0,
    val waitingForNetwork: Boolean = false,
    val errorMessage: String? = null,
    val terminalFailed: Boolean = false,
)

data class ServiceTrackRecoveryState(
    val trackId: String? = null,
    val isReconnecting: Boolean = false,
    val reconnectSecondsLeft: Int = 0,
    val waitingForNetwork: Boolean = false,
    val errorMessage: String? = null,
    val terminalFailed: Boolean = false,
)

data class ServiceSleepTimerState(
    val sleepSecondsLeft: Int? = null,
    val activeSleepMinutes: Int? = null,
)

object PlaybackBridge {
    @Volatile
    var onNextRequested: (() -> Unit)? = null

    @Volatile
    var onPreviousRequested: (() -> Unit)? = null

    @Volatile
    var isTrackQueueActive: Boolean = false

    @Volatile
    var serviceWantsRadioPlayback: Boolean = false

    @Volatile
    var serviceWantsTrackRecovery: Boolean = false

    @Volatile
    var currentEqPreset: EqPreset = EqPreset.BALANCED

    @Volatile
    var currentBoostDb: Int = 0

    @Volatile
    var baseVolume: Float = 0.9f

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var replayGainEnabled: Boolean = true

    @Volatile
    var activeReplayGainDb: Float = 0f

    @Volatile
    var activeReplayGainTrackId: String? = null

    @Volatile
    var pauseAutoExitMinutes: Int = PreferencesStore.DEFAULT_PAUSE_AUTO_EXIT_MINUTES

    @Volatile
    var customStations: List<RadioStation>? = null

    val trackReplayGainCache: ConcurrentHashMap<String, Float> = ConcurrentHashMap()

    val radioRecoveryState = MutableStateFlow(ServiceRadioRecoveryState())
    val trackRecoveryState = MutableStateFlow(ServiceTrackRecoveryState())
    val sleepTimerState = MutableStateFlow(ServiceSleepTimerState())
    val pauseExitSecondsLeft = MutableStateFlow<Int?>(null)

    fun cacheTrackReplayGain(trackId: String, db: Float) {
        if (trackReplayGainCache.size >= 1024 && !trackReplayGainCache.containsKey(trackId)) {
            trackReplayGainCache.clear()
        }
        trackReplayGainCache[trackId] = db
    }

    fun clearRadioRecoveryState() {
        radioRecoveryState.value = ServiceRadioRecoveryState()
    }

    fun clearTrackRecoveryState() {
        trackRecoveryState.value = ServiceTrackRecoveryState()
    }
}

/**
 * Routes remote track streams (marked with customCacheKey "track:...") through the 1 GB SimpleCache,
 * while letting live radio streams and local content:// URIs bypass disk caching.
 */
private class SmartCacheRoutingDataSourceFactory(
    private val directFactory: DataSource.Factory,
    private val cacheFactory: DataSource.Factory,
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        return SmartCacheRoutingDataSource(
            directFactory = directFactory,
            cacheFactory = cacheFactory,
        )
    }
}

private class SmartCacheRoutingDataSource(
    private val directFactory: DataSource.Factory,
    private val cacheFactory: DataSource.Factory,
) : DataSource {
    private var directSource: DataSource? = null
    private var cachedSource: DataSource? = null
    private var activeSource: DataSource? = null
    private val transferListeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        directSource?.addTransferListener(transferListener)
        cachedSource?.addTransferListener(transferListener)
    }

    private fun getOrCreateDirect(): DataSource {
        return directSource ?: directFactory.createDataSource().also { ds ->
            transferListeners.forEach { ds.addTransferListener(it) }
            directSource = ds
        }
    }

    private fun getOrCreateCached(): DataSource {
        return cachedSource ?: cacheFactory.createDataSource().also { ds ->
            transferListeners.forEach { ds.addTransferListener(it) }
            cachedSource = ds
        }
    }

    override fun open(dataSpec: DataSpec): Long {
        val useCache = dataSpec.key?.startsWith(PlaybackCacheManager.TRACK_CACHE_KEY_PREFIX) == true &&
            (dataSpec.uri.scheme.equals("http", ignoreCase = true) ||
                dataSpec.uri.scheme.equals("https", ignoreCase = true))
        val target = if (useCache) getOrCreateCached() else getOrCreateDirect()
        activeSource = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = activeSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeSource?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            activeSource?.close()
        } finally {
            activeSource = null
        }
    }
}

class RadioPlaybackService : MediaSessionService() {

    private var exoPlayer: ExoPlayer? = null
    private var okHttpClient: OkHttpClient? = null
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val prefsStore by lazy { PreferencesStore(applicationContext) }
    private val coverCacheManager by lazy { CoverCacheManager(applicationContext) }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Main.immediate)

    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeDefaultNetworkHandle: Long? = null

    private var serviceWantsPlayback = false
    private var internalPlayerTransition = false
    private var activeAttemptIndex = 0
    private var reconnectCount = 0
    private var behindLiveWindowRetries = 0
    private var radioAttemptToken = 0L
    private var networkLostDuringPlayback = false
    private var waitingForNetworkRestore = false

    private var trackReconnectCount = 0
    private var waitingForTrackNetworkRestore = false
    private var savedTrackResumeIndex = 0
    private var savedTrackResumePositionMs = 0L
    private var savedTrackMediaId: String? = null

    private var radioConnectTimeoutJob: Job? = null
    private var radioReconnectJob: Job? = null
    private var trackReconnectJob: Job? = null
    private var networkProbeJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var sleepTargetElapsedMs: Long = 0L
    private var pauseExitJob: Job? = null
    private var pauseExitTargetElapsedMs: Long = 0L
    private var hasEverStartedPlayback = false

    override fun onCreate() {
        super.onCreate()
        PlaybackBridge.pauseAutoExitMinutes = prefsStore.loadPauseAutoExitMinutes()
        PlaybackBridge.pauseExitSecondsLeft.value = null

        initPowerAndWifiLocks()
        registerConnectivityWatcher()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_radio_note)
            }
        )

        ensurePlayerAndSessionInitialized()
    }

    private fun ensurePlayerAndSessionInitialized(): MediaSession {
        mediaSession?.takeIf { exoPlayer != null }?.let { return it }

        mediaSession?.let { oldSession ->
            runCatching { oldSession.release() }
            mediaSession = null
        }
        exoPlayer?.let { oldPlayer ->
            runCatching { oldPlayer.release() }
            exoPlayer = null
        }
        releaseAudioEffects()

        hasEverStartedPlayback = false
        serviceWantsPlayback = false
        internalPlayerTransition = false
        activeAttemptIndex = 0
        reconnectCount = 0
        trackReconnectCount = 0
        behindLiveWindowRetries = 0
        waitingForNetworkRestore = false
        waitingForTrackNetworkRestore = false
        networkLostDuringPlayback = false
        PlaybackBridge.serviceWantsRadioPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        PlaybackBridge.clearRadioRecoveryState()
        PlaybackBridge.clearTrackRecoveryState()

        val userAgent = "XinghaiFM/${BuildConfig.VERSION_NAME} (Android; Media3 ExoPlayer)"

        val radioHttpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
        val directDataSourceFactory = DefaultDataSource.Factory(this, radioHttpDataSourceFactory)

        val client = OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val authHeader = WebDavAuthHolder.authHeaderForUrl(original.url.toString())
                val req = if (authHeader != null) {
                    original.newBuilder()
                        .header("Authorization", authHeader)
                        .build()
                } else {
                    original
                }
                chain.proceed(req)
            }
            .build()
        okHttpClient = client

        val webDavHttpDataSourceFactory = OkHttpDataSource.Factory(client)
            .setUserAgent(userAgent)
        val simpleCache = PlaybackCacheManager.getCache(this)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(webDavHttpDataSourceFactory)
            .setCacheReadDataSourceFactory(directDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val routingDataSourceFactory = SmartCacheRoutingDataSourceFactory(
            directFactory = directDataSourceFactory,
            cacheFactory = cacheDataSourceFactory,
        )

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(routingDataSourceFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 25_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 4_500,
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (PlaybackBridge.isTrackQueueActive && mediaItem != null) {
                    val trackId = mediaItem.mediaId
                    if (trackId != PlaybackBridge.activeReplayGainTrackId) {
                        PlaybackBridge.activeReplayGainTrackId = trackId
                        PlaybackBridge.activeReplayGainDb = PlaybackBridge.trackReplayGainCache[trackId] ?: 0f
                    }
                    if (!internalPlayerTransition) {
                        PlaybackBridge.serviceWantsRadioPlayback = false
                        cancelRadioRecovery(clearState = true)
                        cancelTrackRecovery(clearState = true)
                    }
                } else {
                    PlaybackBridge.activeReplayGainTrackId = null
                    PlaybackBridge.activeReplayGainDb = 0f
                    cancelTrackRecovery(clearState = true)
                    if (!internalPlayerTransition && mediaItem != null) {
                        cancelRadioRecovery(clearState = true)
                        reconnectCount = 0
                        behindLiveWindowRetries = 0
                        activeAttemptIndex = resolveAttemptIndex(mediaItem)
                        if (player.playWhenReady) {
                            hasEverStartedPlayback = true
                            serviceWantsPlayback = true
                            PlaybackBridge.serviceWantsRadioPlayback = true
                            scheduleServiceRadioTimeout(player, mediaItem.mediaId, activeAttemptIndex)
                        }
                    }
                }
                applyEffectiveVolume(player)
                syncLocksForPlayer(player)
                syncPauseAutoExitTimer(player)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (internalPlayerTransition) return
                if (playWhenReady) {
                    hasEverStartedPlayback = true
                    serviceWantsPlayback = true
                    PlaybackBridge.serviceWantsRadioPlayback = !PlaybackBridge.isTrackQueueActive
                    cancelPauseAutoExitTimer()
                    if (!PlaybackBridge.isTrackQueueActive) {
                        if (PlaybackBridge.radioRecoveryState.value.terminalFailed) {
                            reconnectCount = 0
                            behindLiveWindowRetries = 0
                            PlaybackBridge.clearRadioRecoveryState()
                        }
                        val stationId = player.currentMediaItem?.mediaId
                        if (stationId != null &&
                            !player.isPlaying &&
                            radioReconnectJob?.isActive != true &&
                            !waitingForNetworkRestore
                        ) {
                            activeAttemptIndex = resolveAttemptIndex(player.currentMediaItem)
                            if (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE) {
                                scheduleServiceRadioTimeout(player, stationId, activeAttemptIndex)
                            }
                        }
                    } else if (PlaybackBridge.trackRecoveryState.value.terminalFailed) {
                        trackReconnectCount = 0
                        PlaybackBridge.clearTrackRecoveryState()
                    }
                } else {
                    serviceWantsPlayback = false
                    PlaybackBridge.serviceWantsRadioPlayback = false
                    PlaybackBridge.serviceWantsTrackRecovery = false
                    cancelRadioRecovery(clearState = true)
                    cancelTrackRecovery(clearState = true)
                    saveTrackPositionSnapshotIfNeeded(player)
                }
                syncLocksForPlayer(player)
                syncPauseAutoExitTimer(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    hasEverStartedPlayback = true
                    reconnectCount = 0
                    behindLiveWindowRetries = 0
                    trackReconnectCount = 0
                    waitingForNetworkRestore = false
                    waitingForTrackNetworkRestore = false
                    networkLostDuringPlayback = false
                    radioAttemptToken++
                    radioConnectTimeoutJob?.cancel()
                    radioReconnectJob?.cancel()
                    trackReconnectJob?.cancel()
                    trackReconnectJob = null
                    networkProbeJob?.cancel()
                    networkProbeJob = null
                    PlaybackBridge.serviceWantsTrackRecovery = false
                    cancelPauseAutoExitTimer()
                    if (!PlaybackBridge.isTrackQueueActive) {
                        PlaybackBridge.clearRadioRecoveryState()
                    } else {
                        PlaybackBridge.clearTrackRecoveryState()
                    }
                }
                syncLocksForPlayer(player)
                syncPauseAutoExitTimer(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (internalPlayerTransition) return
                when (playbackState) {
                    Player.STATE_READY -> {
                        if (player.playWhenReady) {
                            radioConnectTimeoutJob?.cancel()
                        }
                    }
                    Player.STATE_BUFFERING -> {
                        if (!PlaybackBridge.isTrackQueueActive &&
                            serviceWantsPlayback &&
                            player.playWhenReady &&
                            radioConnectTimeoutJob?.isActive != true &&
                            radioReconnectJob?.isActive != true &&
                            !waitingForNetworkRestore
                        ) {
                            player.currentMediaItem?.mediaId?.let { stationId ->
                                scheduleServiceRadioTimeout(player, stationId, activeAttemptIndex)
                            }
                        }
                    }
                    Player.STATE_ENDED -> {
                        if (!PlaybackBridge.isTrackQueueActive &&
                            serviceWantsPlayback &&
                            radioReconnectJob?.isActive != true &&
                            !waitingForNetworkRestore
                        ) {
                            val stationId = player.currentMediaItem?.mediaId
                            if (stationId != null) {
                                radioAttemptToken++
                                radioConnectTimeoutJob?.cancel()
                                handleServiceRadioFailure(
                                    player = player,
                                    stationId = stationId,
                                    failureLabel = "广播信号意外断开",
                                )
                            }
                        }
                    }
                    else -> Unit
                }
                syncLocksForPlayer(player)
                syncPauseAutoExitTimer(player)
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                    !PlaybackBridge.isTrackQueueActive &&
                    serviceWantsPlayback &&
                    !player.isPlaying &&
                    radioReconnectJob?.isActive != true &&
                    !waitingForNetworkRestore
                ) {
                    val needsRestart = player.playbackState == Player.STATE_IDLE ||
                        player.playbackState == Player.STATE_ENDED ||
                        player.playerError != null
                    if (needsRestart) {
                        retryCurrentStationFromService(resetAttempts = false)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (internalPlayerTransition) return
                if (!serviceWantsPlayback && !player.playWhenReady) {
                    updatePlaybackLocks(keepCpu = false, keepWifi = false)
                    syncPauseAutoExitTimer(player)
                    return
                }
                if (PlaybackBridge.isTrackQueueActive) {
                    val isRemoteTrack = isRemoteMediaItem(player.currentMediaItem)
                    if (isRemoteTrack && isTransientNetworkError(error)) {
                        if (trackReconnectJob?.isActive == true || waitingForTrackNetworkRestore) {
                            return
                        }
                        evictStaleSockets()
                        handleServiceTrackFailure(
                            player = player,
                            failureLabel = "曲库连接中断 (${error.errorCodeName})",
                        )
                        return
                    }
                    serviceWantsPlayback = false
                    PlaybackBridge.serviceWantsRadioPlayback = false
                    PlaybackBridge.serviceWantsTrackRecovery = false
                    cancelTrackRecovery(clearState = false)
                    updatePlaybackLocks(keepCpu = false, keepWifi = false)
                    syncPauseAutoExitTimer(player)
                    return
                }
                val stationId = player.currentMediaItem?.mediaId ?: return
                if (radioReconnectJob?.isActive == true || waitingForNetworkRestore) {
                    return
                }
                radioAttemptToken++
                radioConnectTimeoutJob?.cancel()

                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
                    behindLiveWindowRetries < MAX_BEHIND_LIVE_WINDOW_RETRIES
                ) {
                    behindLiveWindowRetries += 1
                    internalPlayerTransition = true
                    try {
                        player.seekToDefaultPosition()
                        player.prepare()
                        player.play()
                    } finally {
                        internalPlayerTransition = false
                    }
                    scheduleServiceRadioTimeout(player, stationId, activeAttemptIndex)
                    syncLocksForPlayer(player)
                    return
                }

                handleServiceRadioFailure(
                    player = player,
                    stationId = stationId,
                    failureLabel = "流媒体连接中断 (${error.errorCodeName})",
                )
            }
        })

        // Expose Next / Previous cleanly for both live radio stations and native service-managed track queues
        val forwardingPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands()
                    .buildUpon()
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun seekToNext() {
                if (PlaybackBridge.isTrackQueueActive) {
                    if (player.mediaItemCount > 1) {
                        if (player.hasNextMediaItem()) {
                            super.seekToNextMediaItem()
                        } else {
                            super.seekTo(0, 0L)
                        }
                    } else {
                        PlaybackBridge.onNextRequested?.invoke() ?: run {
                            super.seekTo(0L)
                            super.play()
                        }
                    }
                } else {
                    PlaybackBridge.onNextRequested?.invoke() ?: skipRadioStationInService(player, delta = 1)
                }
            }

            override fun seekToPrevious() {
                if (PlaybackBridge.isTrackQueueActive) {
                    if (player.mediaItemCount > 1) {
                        if (player.currentPosition > 3_500L) {
                            super.seekTo(0L)
                        } else if (player.hasPreviousMediaItem()) {
                            super.seekToPreviousMediaItem()
                        } else {
                            super.seekTo(player.mediaItemCount - 1, 0L)
                        }
                    } else {
                        PlaybackBridge.onPreviousRequested?.invoke() ?: run {
                            super.seekTo(0L)
                            super.play()
                        }
                    }
                } else {
                    PlaybackBridge.onPreviousRequested?.invoke() ?: skipRadioStationInService(player, delta = -1)
                }
            }

            override fun seekToNextMediaItem() {
                seekToNext()
            }

            override fun seekToPreviousMediaItem() {
                seekToPrevious()
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val isSelf = controller.packageName == packageName
                if (!isSelf && !isTrustedSystemMediaController(controller)) {
                    return MediaSession.ConnectionResult.reject()
                }
                val sessionCommands = if (isSelf) {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(CMD_UPDATE_DSP, Bundle.EMPTY))
                        .add(SessionCommand(CMD_UPDATE_VOLUME, Bundle.EMPTY))
                        .add(SessionCommand(CMD_CANCEL_RADIO_RECOVERY, Bundle.EMPTY))
                        .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                        .add(SessionCommand(CMD_UPDATE_PAUSE_EXIT, Bundle.EMPTY))
                        .build()
                } else {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (controller.packageName != packageName) {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                }
                when (customCommand.customAction) {
                    CMD_UPDATE_DSP -> {
                        applyDspSettings()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CMD_UPDATE_VOLUME -> {
                        exoPlayer?.let { applyEffectiveVolume(it) }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CMD_CANCEL_RADIO_RECOVERY -> {
                        serviceWantsPlayback = false
                        PlaybackBridge.serviceWantsRadioPlayback = false
                        PlaybackBridge.serviceWantsTrackRecovery = false
                        cancelRadioRecovery(clearState = true)
                        cancelTrackRecovery(clearState = true)
                        updatePlaybackLocks(keepCpu = false, keepWifi = false)
                        exoPlayer?.let { syncPauseAutoExitTimer(it) }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CMD_SET_SLEEP_TIMER -> {
                        val minutes = args.getInt(EXTRA_SLEEP_MINUTES, 0)
                        setSleepTimerInService(if (minutes > 0) minutes else null)
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CMD_UPDATE_PAUSE_EXIT -> {
                        val minutes = args.getInt(
                            EXTRA_PAUSE_EXIT_MINUTES,
                            PreferencesStore.DEFAULT_PAUSE_AUTO_EXIT_MINUTES,
                        ).coerceIn(0, 240)
                        PlaybackBridge.pauseAutoExitMinutes = minutes
                        exoPlayer?.let { syncPauseAutoExitTimer(it, resetTimer = true) }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        val session = MediaSession.Builder(this, forwardingPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()
        mediaSession = session

        applyEffectiveVolume(player)
        exoPlayer = player
        return session
    }

    private fun initPowerAndWifiLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        cpuWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "XinghaiFM::PlaybackWakeLock")?.apply {
            setReferenceCounted(false)
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(wifiMode, "XinghaiFM::PlaybackWifiLock")?.apply {
            setReferenceCounted(false)
        }
    }

    private fun updatePlaybackLocks(keepCpu: Boolean, keepWifi: Boolean) {
        if (keepCpu) {
            runCatching {
                if (cpuWakeLock?.isHeld == false) cpuWakeLock?.acquire()
            }
        } else {
            runCatching {
                if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release()
            }
        }
        if (keepWifi) {
            runCatching {
                if (wifiLock?.isHeld == false) wifiLock?.acquire()
            }
        } else {
            runCatching {
                if (wifiLock?.isHeld == true) wifiLock?.release()
            }
        }
    }

    private fun syncLocksForPlayer(player: ExoPlayer) {
        if (waitingForNetworkRestore || waitingForTrackNetworkRestore) {
            // Parked on NetworkCallback while offline: zero CPU/Wi-Fi drain until signal returns
            updatePlaybackLocks(keepCpu = false, keepWifi = false)
            return
        }
        val activeRadioRecovery = !PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            (radioReconnectJob?.isActive == true || radioConnectTimeoutJob?.isActive == true)
        val activeTrackRecovery = PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            trackReconnectJob?.isActive == true
        val keepCpu = player.isPlaying ||
            (player.playWhenReady && serviceWantsPlayback) ||
            activeRadioRecovery ||
            activeTrackRecovery
        val keepWifi = keepCpu && (
            !PlaybackBridge.isTrackQueueActive ||
                isRemoteMediaItem(player.currentMediaItem)
            )
        updatePlaybackLocks(keepCpu = keepCpu, keepWifi = keepWifi)
    }

    private fun isRemoteMediaItem(mediaItem: MediaItem?): Boolean {
        val scheme = mediaItem?.localConfiguration?.uri?.scheme ?: return false
        return scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)
    }

    private fun isTransientNetworkError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
    }

    private fun evictStaleSockets() {
        val client = okHttpClient ?: return
        serviceScope.launch(Dispatchers.IO) {
            runCatching { client.connectionPool.evictAll() }
        }
    }

    private fun schedulePostSwitchProbe(networkHandle: Long) {
        networkProbeJob?.cancel()
        networkProbeJob = serviceScope.launch {
            val delays = listOf(2_200L, 4_500L)
            for (waitMs in delays) {
                delay(waitMs)
                if (activeDefaultNetworkHandle != networkHandle) return@launch
                val player = exoPlayer ?: return@launch
                if (!serviceWantsPlayback) return@launch
                if (PlaybackBridge.isTrackQueueActive) {
                    if (!isRemoteMediaItem(player.currentMediaItem)) return@launch
                    if (waitingForTrackNetworkRestore || trackReconnectJob?.isActive == true) return@launch
                    val stalled = !player.isPlaying ||
                        player.playbackState != Player.STATE_READY ||
                        player.playerError != null
                    if (stalled) {
                        retryCurrentRemoteTrackFromService(resetAttempts = true)
                        return@launch
                    }
                } else {
                    if (waitingForNetworkRestore || radioReconnectJob?.isActive == true) return@launch
                    val stalled = !player.isPlaying ||
                        player.playbackState != Player.STATE_READY ||
                        player.playerError != null
                    if (stalled) {
                        retryCurrentStationFromService(resetAttempts = true)
                        return@launch
                    }
                }
            }
        }
    }

    private fun registerConnectivityWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        activeDefaultNetworkHandle = cm.activeNetwork?.networkHandle
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                evictStaleSockets()
                serviceScope.launch {
                    val newHandle = network.networkHandle
                    val networkSwitched = activeDefaultNetworkHandle != null &&
                        activeDefaultNetworkHandle != newHandle
                    activeDefaultNetworkHandle = newHandle

                    delay(500L)
                    val player = exoPlayer ?: return@launch
                    if (!serviceWantsPlayback) return@launch

                    if (!PlaybackBridge.isTrackQueueActive) {
                        val immediateRecover = waitingForNetworkRestore ||
                            networkLostDuringPlayback ||
                            radioReconnectJob?.isActive == true ||
                            !player.isPlaying ||
                            player.playbackState != Player.STATE_READY ||
                            player.playerError != null
                        if (immediateRecover) {
                            networkLostDuringPlayback = false
                            waitingForNetworkRestore = false
                            retryCurrentStationFromService(resetAttempts = true)
                        } else if (networkSwitched) {
                            schedulePostSwitchProbe(newHandle)
                        }
                    } else if (isRemoteMediaItem(player.currentMediaItem)) {
                        val immediateRecover = waitingForTrackNetworkRestore ||
                            networkLostDuringPlayback ||
                            trackReconnectJob?.isActive == true ||
                            !player.isPlaying ||
                            player.playbackState != Player.STATE_READY ||
                            player.playerError != null
                        if (immediateRecover) {
                            networkLostDuringPlayback = false
                            waitingForTrackNetworkRestore = false
                            retryCurrentRemoteTrackFromService(resetAttempts = true)
                        } else if (networkSwitched) {
                            schedulePostSwitchProbe(newHandle)
                        }
                    }
                }
            }

            override fun onLost(network: Network) {
                val lostHandle = network.networkHandle
                serviceScope.launch {
                    delay(300L)
                    if (!hasUsableInternet()) {
                        if (activeDefaultNetworkHandle == lostHandle) {
                            activeDefaultNetworkHandle = null
                        }
                        val player = exoPlayer
                        val activeRemotePlayback = serviceWantsPlayback && (
                            !PlaybackBridge.isTrackQueueActive ||
                                isRemoteMediaItem(player?.currentMediaItem)
                            )
                        if (activeRemotePlayback) {
                            networkLostDuringPlayback = true
                        }
                    }
                }
            }
        }
        networkCallback = callback
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
        }
    }

    private fun unregisterConnectivityWatcher() {
        val cm = connectivityManager ?: return
        val cb = networkCallback ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
        networkCallback = null
    }

    private fun hasUsableInternet(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun allRadioStations(): List<RadioStation> {
        val custom = PlaybackBridge.customStations ?: prefsStore.loadCustomRadioStations()
        return if (custom.isEmpty()) StationCatalog.curatedStations else StationCatalog.curatedStations + custom
    }

    private fun resolveAttemptIndex(mediaItem: MediaItem?): Int {
        val id = mediaItem?.mediaId ?: return 0
        val uri = mediaItem.localConfiguration?.uri?.toString() ?: return 0
        val station = allRadioStations().find { it.id == id } ?: return 0
        return if (!station.fallbackUrl.isNullOrBlank() && uri == station.fallbackUrl) 1 else 0
    }

    private fun cancelRadioRecovery(clearState: Boolean) {
        radioAttemptToken++
        radioConnectTimeoutJob?.cancel()
        radioConnectTimeoutJob = null
        radioReconnectJob?.cancel()
        radioReconnectJob = null
        networkProbeJob?.cancel()
        networkProbeJob = null
        waitingForNetworkRestore = false
        networkLostDuringPlayback = false
        if (clearState) {
            PlaybackBridge.clearRadioRecoveryState()
        }
    }

    private fun cancelTrackRecovery(clearState: Boolean) {
        trackReconnectJob?.cancel()
        trackReconnectJob = null
        networkProbeJob?.cancel()
        networkProbeJob = null
        waitingForTrackNetworkRestore = false
        trackReconnectCount = 0
        PlaybackBridge.serviceWantsTrackRecovery = false
        if (clearState) {
            savedTrackMediaId = null
            savedTrackResumeIndex = 0
            savedTrackResumePositionMs = 0L
            PlaybackBridge.clearTrackRecoveryState()
        }
    }

    private fun scheduleServiceRadioTimeout(player: ExoPlayer, stationId: String, attempt: Int) {
        radioConnectTimeoutJob?.cancel()
        val token = ++radioAttemptToken
        val station = allRadioStations().find { it.id == stationId }
        val hasUntriedFallback = attempt == 0 && !station?.fallbackUrl.isNullOrBlank()
        val timeoutMs = if (hasUntriedFallback) RADIO_PRIMARY_FAILOVER_MS else RADIO_CONNECT_TIMEOUT_MS
        radioConnectTimeoutJob = serviceScope.launch {
            delay(timeoutMs)
            if (token != radioAttemptToken ||
                !serviceWantsPlayback ||
                PlaybackBridge.isTrackQueueActive ||
                player.currentMediaItem?.mediaId != stationId ||
                player.isPlaying ||
                radioReconnectJob?.isActive == true ||
                waitingForNetworkRestore
            ) {
                return@launch
            }
            radioAttemptToken++
            internalPlayerTransition = true
            try {
                player.stop()
            } finally {
                internalPlayerTransition = false
            }
            handleServiceRadioFailure(
                player = player,
                stationId = stationId,
                failureLabel = "电台连接超时",
            )
        }
    }

    private fun handleServiceRadioFailure(
        player: ExoPlayer,
        stationId: String,
        failureLabel: String,
    ) {
        if (!serviceWantsPlayback || PlaybackBridge.isTrackQueueActive) return
        val station = allRadioStations().find { it.id == stationId } ?: run {
            serviceWantsPlayback = false
            PlaybackBridge.serviceWantsRadioPlayback = false
            PlaybackBridge.radioRecoveryState.value = ServiceRadioRecoveryState(
                stationId = stationId,
                errorMessage = "$failureLabel，请重试或换台",
                terminalFailed = true,
            )
            updatePlaybackLocks(keepCpu = false, keepWifi = false)
            return
        }

        if (activeAttemptIndex == 0 && !station.fallbackUrl.isNullOrBlank()) {
            activeAttemptIndex = 1
            playStationAttemptInService(player, station, attempt = 1)
            return
        }

        if (!hasUsableInternet()) {
            parkWaitingForNetwork(station.id)
            return
        }

        if (reconnectCount < MAX_SERVICE_RECONNECT_ATTEMPTS) {
            val attemptNum = reconnectCount + 1
            reconnectCount = attemptNum
            val waitSeconds = RECONNECT_BACKOFF_SECONDS.getOrElse(attemptNum - 1) { 15 }
            radioReconnectJob?.cancel()
            radioConnectTimeoutJob?.cancel()
            radioReconnectJob = serviceScope.launch {
                for (sec in waitSeconds downTo 1) {
                    if (!serviceWantsPlayback || PlaybackBridge.isTrackQueueActive) {
                        return@launch
                    }
                    PlaybackBridge.radioRecoveryState.value = ServiceRadioRecoveryState(
                        stationId = station.id,
                        isReconnecting = true,
                        reconnectSecondsLeft = sec,
                        waitingForNetwork = false,
                        errorMessage = "信号波动，正在重连 ($attemptNum/$MAX_SERVICE_RECONNECT_ATTEMPTS)",
                    )
                    syncLocksForPlayer(player)
                    delay(1000L)
                }
                if (!serviceWantsPlayback || PlaybackBridge.isTrackQueueActive) {
                    return@launch
                }
                if (!hasUsableInternet()) {
                    parkWaitingForNetwork(station.id)
                    return@launch
                }
                activeAttemptIndex = 0
                playStationAttemptInService(player, station, attempt = 0)
            }
            syncLocksForPlayer(player)
            return
        }

        serviceWantsPlayback = false
        PlaybackBridge.serviceWantsRadioPlayback = false
        waitingForNetworkRestore = false
        PlaybackBridge.radioRecoveryState.value = ServiceRadioRecoveryState(
            stationId = station.id,
            isReconnecting = false,
            reconnectSecondsLeft = 0,
            errorMessage = "$failureLabel，请重试或换台",
            terminalFailed = true,
        )
        updatePlaybackLocks(keepCpu = false, keepWifi = false)
    }

    private fun parkWaitingForNetwork(stationId: String) {
        radioConnectTimeoutJob?.cancel()
        radioReconnectJob?.cancel()
        waitingForNetworkRestore = true
        networkLostDuringPlayback = true
        PlaybackBridge.radioRecoveryState.value = ServiceRadioRecoveryState(
            stationId = stationId,
            isReconnecting = true,
            reconnectSecondsLeft = 0,
            waitingForNetwork = true,
            errorMessage = "网络已断开，等待恢复后自动续播",
        )
        updatePlaybackLocks(keepCpu = false, keepWifi = false)
    }

    private fun snapshotTrackResumePoint(player: ExoPlayer) {
        val trackId = player.currentMediaItem?.mediaId ?: return
        val idx = player.currentMediaItemIndex.takeIf { it in 0 until player.mediaItemCount } ?: 0
        val rawPos = player.currentPosition
        val validPos = if (rawPos != C.TIME_UNSET && rawPos > 0L) rawPos else 0L
        if (savedTrackMediaId != trackId) {
            savedTrackMediaId = trackId
            savedTrackResumeIndex = idx
            savedTrackResumePositionMs = validPos
        } else {
            savedTrackResumeIndex = idx
            if (validPos > 0L) {
                savedTrackResumePositionMs = validPos
            }
        }
    }

    private fun handleServiceTrackFailure(
        player: ExoPlayer,
        failureLabel: String,
    ) {
        if (!serviceWantsPlayback || !PlaybackBridge.isTrackQueueActive || player.mediaItemCount == 0) return
        val trackId = player.currentMediaItem?.mediaId ?: return
        snapshotTrackResumePoint(player)
        PlaybackBridge.serviceWantsTrackRecovery = true

        if (!hasUsableInternet()) {
            parkTrackWaitingForNetwork(trackId)
            return
        }

        if (trackReconnectCount < MAX_TRACK_RECONNECT_ATTEMPTS) {
            val attemptNum = trackReconnectCount + 1
            trackReconnectCount = attemptNum
            val waitSeconds = TRACK_RECONNECT_BACKOFF_SECONDS.getOrElse(attemptNum - 1) { 8 }
            trackReconnectJob?.cancel()
            trackReconnectJob = serviceScope.launch {
                for (sec in waitSeconds downTo 1) {
                    if (!serviceWantsPlayback || !PlaybackBridge.isTrackQueueActive) {
                        return@launch
                    }
                    PlaybackBridge.trackRecoveryState.value = ServiceTrackRecoveryState(
                        trackId = trackId,
                        isReconnecting = true,
                        reconnectSecondsLeft = sec,
                        waitingForNetwork = false,
                        errorMessage = "网络波动，正在恢复曲库播放 ($attemptNum/$MAX_TRACK_RECONNECT_ATTEMPTS)",
                    )
                    syncLocksForPlayer(player)
                    delay(1000L)
                }
                if (!serviceWantsPlayback || !PlaybackBridge.isTrackQueueActive) {
                    return@launch
                }
                if (!hasUsableInternet()) {
                    parkTrackWaitingForNetwork(trackId)
                    return@launch
                }
                retryCurrentRemoteTrackFromService(resetAttempts = false)
            }
            syncLocksForPlayer(player)
            return
        }

        serviceWantsPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        waitingForTrackNetworkRestore = false
        PlaybackBridge.trackRecoveryState.value = ServiceTrackRecoveryState(
            trackId = trackId,
            isReconnecting = false,
            reconnectSecondsLeft = 0,
            errorMessage = "$failureLabel，请重试",
            terminalFailed = true,
        )
        updatePlaybackLocks(keepCpu = false, keepWifi = false)
    }

    private fun parkTrackWaitingForNetwork(trackId: String) {
        trackReconnectJob?.cancel()
        trackReconnectJob = null
        waitingForTrackNetworkRestore = true
        networkLostDuringPlayback = true
        PlaybackBridge.serviceWantsTrackRecovery = true
        PlaybackBridge.trackRecoveryState.value = ServiceTrackRecoveryState(
            trackId = trackId,
            isReconnecting = true,
            reconnectSecondsLeft = 0,
            waitingForNetwork = true,
            errorMessage = "网络已断开，等待恢复后继续播放",
        )
        updatePlaybackLocks(keepCpu = false, keepWifi = false)
    }

    private fun retryCurrentRemoteTrackFromService(resetAttempts: Boolean) {
        val player = exoPlayer ?: return
        if (!PlaybackBridge.isTrackQueueActive || !serviceWantsPlayback || player.mediaItemCount == 0) return
        if (!isRemoteMediaItem(player.currentMediaItem)) return
        snapshotTrackResumePoint(player)
        if (resetAttempts) {
            trackReconnectCount = 0
        }
        waitingForTrackNetworkRestore = false
        trackReconnectJob?.cancel()
        trackReconnectJob = null
        PlaybackBridge.serviceWantsTrackRecovery = true
        PlaybackBridge.clearTrackRecoveryState()
        evictStaleSockets()

        val targetIndex = savedTrackResumeIndex.coerceIn(0, player.mediaItemCount - 1)
        val resumePos = savedTrackResumePositionMs.coerceAtLeast(0L)
        internalPlayerTransition = true
        try {
            player.seekTo(targetIndex, resumePos)
            player.prepare()
            player.play()
        } finally {
            internalPlayerTransition = false
        }
        applyEffectiveVolume(player)
        syncLocksForPlayer(player)
    }

    private fun retryCurrentStationFromService(resetAttempts: Boolean) {
        val player = exoPlayer ?: return
        if (PlaybackBridge.isTrackQueueActive || !serviceWantsPlayback) return
        val stationId = player.currentMediaItem?.mediaId ?: prefsStore.loadLastStationId() ?: return
        val station = allRadioStations().find { it.id == stationId } ?: return
        if (resetAttempts) {
            reconnectCount = 0
            behindLiveWindowRetries = 0
        }
        activeAttemptIndex = 0
        waitingForNetworkRestore = false
        radioReconnectJob?.cancel()
        playStationAttemptInService(player, station, attempt = 0)
    }

    private fun playStationAttemptInService(player: ExoPlayer, station: RadioStation, attempt: Int) {
        val useFallback = attempt == 1 && !station.fallbackUrl.isNullOrBlank()
        val url = if (useFallback) station.fallbackUrl!! else station.streamUrl
        val isHls = if (useFallback) {
            station.fallbackIsHls ?: url.contains(".m3u8", ignoreCase = true)
        } else {
            station.isHls || url.contains(".m3u8", ignoreCase = true)
        }

        val item = buildStationMediaItem(station, url, isHls)
        PlaybackBridge.isTrackQueueActive = false
        PlaybackBridge.activeReplayGainTrackId = null
        PlaybackBridge.activeReplayGainDb = 0f
        PlaybackBridge.serviceWantsRadioPlayback = true
        PlaybackBridge.clearRadioRecoveryState()

        internalPlayerTransition = true
        try {
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.shuffleModeEnabled = false
            player.setMediaItem(item)
            player.prepare()
            player.play()
        } finally {
            internalPlayerTransition = false
        }
        applyEffectiveVolume(player)
        scheduleServiceRadioTimeout(player, station.id, attempt)
        syncLocksForPlayer(player)
    }

    private fun buildStationMediaItem(
        station: RadioStation,
        url: String,
        isHls: Boolean,
    ): MediaItem {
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
        return itemBuilder.build()
    }

    private fun setSleepTimerInService(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            sleepTargetElapsedMs = 0L
            PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState()
            return
        }
        val clampedMins = minutes.coerceIn(1, 240)
        sleepTargetElapsedMs = SystemClock.elapsedRealtime() + clampedMins * 60_000L
        PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState(
            sleepSecondsLeft = clampedMins * 60,
            activeSleepMinutes = clampedMins,
        )
        sleepTimerJob = serviceScope.launch {
            while (true) {
                val remainingMs = sleepTargetElapsedMs - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) break
                val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState(
                    sleepSecondsLeft = remainingSec,
                    activeSleepMinutes = clampedMins,
                )
                delay(minOf(1000L, remainingMs))
            }
            sleepTargetElapsedMs = 0L
            PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState()
            serviceWantsPlayback = false
            PlaybackBridge.serviceWantsRadioPlayback = false
            cancelRadioRecovery(clearState = true)
            exoPlayer?.pause()
            updatePlaybackLocks(keepCpu = false, keepWifi = false)
            exoPlayer?.let { syncPauseAutoExitTimer(it, resetTimer = true) }
        }
    }

    private fun isPlaybackActivelyRunningOrRecovering(player: ExoPlayer): Boolean {
        val activeRadioRecovery = !PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            (radioReconnectJob?.isActive == true || radioConnectTimeoutJob?.isActive == true || waitingForNetworkRestore)
        val activeTrackRecovery = PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            (trackReconnectJob?.isActive == true || waitingForTrackNetworkRestore)
        return player.isPlaying ||
            (player.playWhenReady && serviceWantsPlayback) ||
            activeRadioRecovery ||
            activeTrackRecovery
    }

    private fun saveTrackPositionSnapshotIfNeeded(player: ExoPlayer) {
        if (!PlaybackBridge.isTrackQueueActive || player.mediaItemCount == 0) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        prefsStore.loadResumeSnapshot()?.let { snap ->
            if (snap.sourceMode.isTrackMode && snap.track != null) {
                prefsStore.saveResumeSnapshot(snap.copy(positionMs = pos))
            }
        }
    }

    private fun cancelPauseAutoExitTimer() {
        pauseExitJob?.cancel()
        pauseExitJob = null
        pauseExitTargetElapsedMs = 0L
        PlaybackBridge.pauseExitSecondsLeft.value = null
    }

    private fun syncPauseAutoExitTimer(player: ExoPlayer, resetTimer: Boolean = false) {
        val timeoutMinutes = PlaybackBridge.pauseAutoExitMinutes
        if (!hasEverStartedPlayback || timeoutMinutes <= 0 || isPlaybackActivelyRunningOrRecovering(player)) {
            cancelPauseAutoExitTimer()
            return
        }
        if (pauseExitJob?.isActive == true && !resetTimer) {
            return
        }
        pauseExitJob?.cancel()
        val clampedMins = timeoutMinutes.coerceIn(1, 240)
        pauseExitTargetElapsedMs = SystemClock.elapsedRealtime() + clampedMins * 60_000L
        PlaybackBridge.pauseExitSecondsLeft.value = clampedMins * 60
        pauseExitJob = serviceScope.launch {
            while (true) {
                val activePlayer = exoPlayer ?: return@launch
                if (PlaybackBridge.pauseAutoExitMinutes <= 0 || isPlaybackActivelyRunningOrRecovering(activePlayer)) {
                    cancelPauseAutoExitTimer()
                    return@launch
                }
                val remainingMs = pauseExitTargetElapsedMs - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) break
                val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                PlaybackBridge.pauseExitSecondsLeft.value = remainingSec
                delay(minOf(1000L, remainingMs))
            }
            performPauseAutoExit()
        }
    }

    private fun performPauseAutoExit() {
        val player = exoPlayer ?: return
        if (PlaybackBridge.pauseAutoExitMinutes <= 0 || isPlaybackActivelyRunningOrRecovering(player)) {
            cancelPauseAutoExitTimer()
            return
        }
        saveTrackPositionSnapshotIfNeeded(player)
        cancelPauseAutoExitTimer()
        serviceWantsPlayback = false
        PlaybackBridge.serviceWantsRadioPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        cancelRadioRecovery(clearState = true)
        cancelTrackRecovery(clearState = true)
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTargetElapsedMs = 0L
        PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState()
        updatePlaybackLocks(keepCpu = false, keepWifi = false)

        internalPlayerTransition = true
        try {
            runCatching {
                player.stop()
                player.clearMediaItems()
            }
        } finally {
            internalPlayerTransition = false
        }
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        releaseAudioEffects()
        mediaSession?.run {
            runCatching { release() }
            mediaSession = null
        }
        runCatching { player.release() }
        exoPlayer = null
        okHttpClient = null
        stopSelf()
    }

    private fun computeTargetVolume(): Float {
        if (PlaybackBridge.isMuted) return 0f
        val base = PlaybackBridge.baseVolume.coerceIn(0f, 1f)
        val rgMultiplier = if (PlaybackBridge.replayGainEnabled && PlaybackBridge.isTrackQueueActive) {
            val clampedDb = PlaybackBridge.activeReplayGainDb.coerceIn(-12f, 4.5f)
            10.0.pow(clampedDb / 20.0).toFloat()
        } else {
            1f
        }
        return (base * rgMultiplier).coerceIn(0f, 1f)
    }

    private fun applyEffectiveVolume(player: ExoPlayer) {
        player.volume = computeTargetVolume()
    }

    private fun skipRadioStationInService(player: ExoPlayer, delta: Int) {
        val stations = allRadioStations()
        if (stations.isEmpty()) return

        val currentId = player.currentMediaItem?.mediaId ?: prefsStore.loadLastStationId()
        val currentIndex = currentId?.let { id -> stations.indexOfFirst { it.id == id } } ?: -1
        val targetIndex = if (currentIndex >= 0) {
            (currentIndex + delta + stations.size) % stations.size
        } else if (delta >= 0) {
            0
        } else {
            stations.lastIndex
        }
        val station = stations[targetIndex]

        cancelRadioRecovery(clearState = true)
        reconnectCount = 0
        behindLiveWindowRetries = 0
        activeAttemptIndex = 0
        serviceWantsPlayback = true
        PlaybackBridge.isTrackQueueActive = false
        PlaybackBridge.serviceWantsRadioPlayback = true
        PlaybackBridge.activeReplayGainTrackId = null
        PlaybackBridge.activeReplayGainDb = 0f

        prefsStore.saveLastStationId(station.id)
        val updatedRecents = (listOf(station.id) + prefsStore.loadRecentIds().filter { it != station.id }).take(12)
        prefsStore.saveRecentIds(updatedRecents)
        prefsStore.saveResumeSnapshot(
            PlaybackResumeSnapshot(
                sourceMode = SourceMode.RADIO,
                stationId = station.id,
                positionMs = 0L,
            )
        )

        playStationAttemptInService(player, station, attempt = 0)
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        releaseAudioEffects()
        try {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = PlaybackBridge.currentEqPreset != EqPreset.FLAT
            }
        } catch (_: Throwable) {
            equalizer = null
        }
        try {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                enabled = PlaybackBridge.currentBoostDb > 0
            }
        } catch (_: Throwable) {
            loudnessEnhancer = null
        }
        applyDspSettings()
    }

    private fun applyDspSettings() {
        val preset = PlaybackBridge.currentEqPreset
        val boostDb = PlaybackBridge.currentBoostDb
        try {
            equalizer?.let { eq ->
                val isFlat = preset == EqPreset.FLAT
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                for (band in 0 until bands) {
                    val centerHz = eq.getCenterFreq(band.toShort()) / 1000
                    val deltaMb = when (preset) {
                        EqPreset.FLAT -> 0
                        EqPreset.BALANCED -> when {
                            centerHz < 200 -> 150
                            centerHz in 1000..4000 -> 120
                            centerHz > 8000 -> 100
                            else -> 0
                        }
                        EqPreset.BASS -> when {
                            centerHz < 200 -> 450
                            centerHz in 200..600 -> 200
                            else -> 0
                        }
                        EqPreset.VOCAL -> when {
                            centerHz < 150 -> -150
                            centerHz in 900..4000 -> 380
                            else -> 80
                        }
                    }
                    val target = deltaMb.coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(band.toShort(), target)
                }
                eq.enabled = !isFlat
            }
        } catch (_: Throwable) {
            // Some OEM audio HALs reject dynamic equalizer tweaks
        }

        try {
            loudnessEnhancer?.let { enhancer ->
                val targetMb = boostDb.coerceIn(0, 6) * 100
                enhancer.setTargetGain(targetMb)
                enhancer.enabled = targetMb > 0
            }
        } catch (_: Throwable) {
            // Ignore unsupported enhancer
        }
    }

    private fun releaseAudioEffects() {
        try {
            equalizer?.release()
        } catch (_: Throwable) {
        } finally {
            equalizer = null
        }
        try {
            loudnessEnhancer?.release()
        } catch (_: Throwable) {
        } finally {
            loudnessEnhancer = null
        }
    }

    private fun isTrustedSystemMediaController(controller: MediaSession.ControllerInfo): Boolean {
        if (controller.isTrusted) return true
        val pkg = controller.packageName
        if (pkg !in TRUSTED_SYSTEM_MEDIA_PACKAGES) return false
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val isSelf = controllerInfo.packageName == packageName
        if (!isSelf && !isTrustedSystemMediaController(controllerInfo)) {
            return null
        }
        return ensurePlayerAndSessionInitialized()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        val keepAliveForRadioRecovery = !PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            (radioReconnectJob?.isActive == true || waitingForNetworkRestore)
        val keepAliveForTrackRecovery = PlaybackBridge.isTrackQueueActive &&
            serviceWantsPlayback &&
            (trackReconnectJob?.isActive == true || waitingForTrackNetworkRestore)
        if (player == null || ((!player.playWhenReady || player.mediaItemCount == 0) && !keepAliveForRadioRecovery && !keepAliveForTrackRecovery)) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        unregisterConnectivityWatcher()
        cancelRadioRecovery(clearState = false)
        cancelTrackRecovery(clearState = false)
        cancelPauseAutoExitTimer()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        PlaybackBridge.serviceWantsRadioPlayback = false
        PlaybackBridge.serviceWantsTrackRecovery = false
        PlaybackBridge.clearRadioRecoveryState()
        PlaybackBridge.clearTrackRecoveryState()
        PlaybackBridge.sleepTimerState.value = ServiceSleepTimerState()
        updatePlaybackLocks(keepCpu = false, keepWifi = false)
        serviceScope.cancel()
        releaseAudioEffects()
        mediaSession?.run {
            exoPlayer?.release()
            release()
            mediaSession = null
        }
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        const val CMD_UPDATE_DSP = "com.xinghaifm.radio.UPDATE_DSP"
        const val CMD_UPDATE_VOLUME = "com.xinghaifm.radio.UPDATE_VOLUME"
        const val CMD_CANCEL_RADIO_RECOVERY = "com.xinghaifm.radio.CANCEL_RADIO_RECOVERY"
        const val CMD_SET_SLEEP_TIMER = "com.xinghaifm.radio.SET_SLEEP_TIMER"
        const val EXTRA_SLEEP_MINUTES = "sleep_minutes"
        const val CMD_UPDATE_PAUSE_EXIT = "com.xinghaifm.radio.UPDATE_PAUSE_EXIT"
        const val EXTRA_PAUSE_EXIT_MINUTES = "pause_exit_minutes"

        private val TRUSTED_SYSTEM_MEDIA_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.bluetooth",
            "com.google.android.projection.gearhead",
            "com.android.car.media",
            "com.google.android.car.media",
        )

        private const val RADIO_PRIMARY_FAILOVER_MS = 12_000L
        private const val RADIO_CONNECT_TIMEOUT_MS = 16_000L
        private const val MAX_SERVICE_RECONNECT_ATTEMPTS = 5
        private const val MAX_TRACK_RECONNECT_ATTEMPTS = 4
        private const val MAX_BEHIND_LIVE_WINDOW_RETRIES = 5
        private val RECONNECT_BACKOFF_SECONDS = listOf(2, 4, 6, 10, 15)
        private val TRACK_RECONNECT_BACKOFF_SECONDS = listOf(2, 4, 6, 10)
    }
}
