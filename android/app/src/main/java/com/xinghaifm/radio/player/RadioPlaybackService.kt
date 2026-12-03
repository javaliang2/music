@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xinghaifm.radio.player

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.xinghaifm.radio.MainActivity
import com.xinghaifm.radio.R
import com.xinghaifm.radio.data.WebDavAuthHolder
import com.xinghaifm.radio.model.EqPreset
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object PlaybackBridge {
    @Volatile
    var onNextRequested: (() -> Unit)? = null

    @Volatile
    var onPreviousRequested: (() -> Unit)? = null

    @Volatile
    var currentEqPreset: EqPreset = EqPreset.BALANCED

    @Volatile
    var currentBoostDb: Int = 0
}

class RadioPlaybackService : MediaSessionService() {

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    override fun onCreate() {
        super.onCreate()

        val okHttpClient = OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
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
            .setUserAgent("XinghaiFM/1.0 (Android; Media3 ExoPlayer)")
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }
        })

        // Expose Next / Previous buttons cleanly on lock screen & Bluetooth even for live radio streams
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
                PlaybackBridge.onNextRequested?.invoke() ?: super.seekToNext()
            }

            override fun seekToPrevious() {
                PlaybackBridge.onPreviousRequested?.invoke() ?: super.seekToPrevious()
            }

            override fun seekToNextMediaItem() {
                PlaybackBridge.onNextRequested?.invoke() ?: super.seekToNextMediaItem()
            }

            override fun seekToPreviousMediaItem() {
                PlaybackBridge.onPreviousRequested?.invoke() ?: super.seekToPreviousMediaItem()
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
                if (customCommand.customAction == CMD_UPDATE_DSP) {
                    applyDspSettings()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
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

        exoPlayer = player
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
    }
}
