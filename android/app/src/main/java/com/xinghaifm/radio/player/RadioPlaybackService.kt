@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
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
import com.xinghaifm.radio.model.SourceMode
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.pow

object PlaybackBridge {
    @Volatile
    var onNextRequested: (() -> Unit)? = null

    @Volatile
    var onPreviousRequested: (() -> Unit)? = null

    @Volatile
    var isTrackQueueActive: Boolean = false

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

    val trackReplayGainCache: ConcurrentHashMap<String, Float> = ConcurrentHashMap()

    fun cacheTrackReplayGain(trackId: String, db: Float) {
        if (trackReplayGainCache.size >= 1024 && !trackReplayGainCache.containsKey(trackId)) {
            trackReplayGainCache.clear()
        }
        trackReplayGainCache[trackId] = db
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
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val prefsStore by lazy { PreferencesStore(applicationContext) }
    private val coverCacheManager by lazy { CoverCacheManager(applicationContext) }

    override fun onCreate() {
        super.onCreate()

        val userAgent = "XinghaiFM/${BuildConfig.VERSION_NAME} (Android; Media3 ExoPlayer)"
        val radioUserAgent =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

        val radioHttpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(radioUserAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
        val directDataSourceFactory = DefaultDataSource.Factory(this, radioHttpDataSourceFactory)

        val okHttpClient = OkHttpClient.Builder()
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

        val webDavHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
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
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 35_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000,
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
                } else {
                    PlaybackBridge.activeReplayGainTrackId = null
                    PlaybackBridge.activeReplayGainDb = 0f
                }
                applyEffectiveVolume(player)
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
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(SessionCommand(CMD_UPDATE_DSP, Bundle.EMPTY))
                    .add(SessionCommand(CMD_UPDATE_VOLUME, Bundle.EMPTY))
                    .build()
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
                when (customCommand.customAction) {
                    CMD_UPDATE_DSP -> {
                        applyDspSettings()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CMD_UPDATE_VOLUME -> {
                        exoPlayer?.let { applyEffectiveVolume(it) }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_radio_note)
            }
        )

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()

        applyEffectiveVolume(player)
        exoPlayer = player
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
        val stations = StationCatalog.curatedStations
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

        PlaybackBridge.isTrackQueueActive = false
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
            .setUri(Uri.parse(station.streamUrl))
            .setMediaMetadata(metaBuilder.build())
        if (station.isHls || station.streamUrl.contains(".m3u8", ignoreCase = true)) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        player.repeatMode = Player.REPEAT_MODE_OFF
        player.shuffleModeEnabled = false
        player.setMediaItem(itemBuilder.build())
        player.prepare()
        player.play()
        applyEffectiveVolume(player)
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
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
    }
}
