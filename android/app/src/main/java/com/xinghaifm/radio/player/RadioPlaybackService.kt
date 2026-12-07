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
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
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
import com.xinghaifm.radio.data.WebDavAuthHolder
import com.xinghaifm.radio.model.EqPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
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
            direct = directFactory.createDataSource(),
            cached = cacheFactory.createDataSource(),
        )
    }
}

private class SmartCacheRoutingDataSource(
    private val direct: DataSource,
    private val cached: DataSource,
) : DataSource {
    private var activeSource: DataSource? = null
    private val transferListeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        direct.addTransferListener(transferListener)
        cached.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val useCache = dataSpec.key?.startsWith(PlaybackCacheManager.TRACK_CACHE_KEY_PREFIX) == true &&
            (dataSpec.uri.scheme.equals("http", ignoreCase = true) ||
                dataSpec.uri.scheme.equals("https", ignoreCase = true))
        val target = if (useCache) cached else direct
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

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var fadeJob: Job? = null
    private var shouldFadeInOnNextPlaying = false

    override fun onCreate() {
        super.onCreate()

        val okHttpClient = OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .pingInterval(25, TimeUnit.SECONDS)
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

        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("XinghaiFM/${BuildConfig.VERSION_NAME} (Android; Media3 ExoPlayer)")
        val directDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val simpleCache = PlaybackCacheManager.getCache(this)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(httpDataSourceFactory)
            .setCacheReadDataSourceFactory(directDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val routingDataSourceFactory = SmartCacheRoutingDataSourceFactory(
            directFactory = directDataSourceFactory,
            cacheFactory = cacheDataSourceFactory,
        )

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                45_000,
                1_500,
                3_000,
            )
            .setBackBuffer(10_000, false)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(routingDataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))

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

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && !player.isPlaying) {
                    shouldFadeInOnNextPlaying = true
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (shouldFadeInOnNextPlaying) {
                        shouldFadeInOnNextPlaying = false
                        fadeInToTargetVolume(player)
                    } else {
                        applyEffectiveVolume(player)
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    shouldFadeInOnNextPlaying = false
                    applyEffectiveVolume(player)
                } else {
                    shouldFadeInOnNextPlaying = true
                }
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
                if (PlaybackBridge.isTrackQueueActive && player.mediaItemCount > 1) {
                    if (player.hasNextMediaItem()) {
                        super.seekToNextMediaItem()
                    } else {
                        super.seekTo(0, 0L)
                    }
                } else {
                    PlaybackBridge.onNextRequested?.invoke() ?: super.seekToNext()
                }
            }

            override fun seekToPrevious() {
                if (PlaybackBridge.isTrackQueueActive && player.mediaItemCount > 1) {
                    if (player.currentPosition > 3_500L) {
                        super.seekTo(0L)
                    } else if (player.hasPreviousMediaItem()) {
                        super.seekToPreviousMediaItem()
                    } else {
                        super.seekTo(player.mediaItemCount - 1, 0L)
                    }
                } else {
                    PlaybackBridge.onPreviousRequested?.invoke() ?: super.seekToPrevious()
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
        fadeJob?.cancel()
        player.volume = computeTargetVolume()
    }

    private fun fadeInToTargetVolume(player: ExoPlayer) {
        fadeJob?.cancel()
        val target = computeTargetVolume()
        if (target <= 0.02f) {
            player.volume = target
            return
        }
        fadeJob = serviceScope.launch {
            val steps = 6
            val start = (target * 0.25f).coerceAtLeast(0.05f)
            for (i in 1..steps) {
                val frac = i.toFloat() / steps.toFloat()
                player.volume = start + (target - start) * frac
                delay(24L)
            }
            player.volume = computeTargetVolume()
        }
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        releaseAudioEffects()
        try {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = true
            }
        } catch (_: Throwable) {
            equalizer = null
        }
        try {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                enabled = true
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
        fadeJob?.cancel()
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
    }
}
