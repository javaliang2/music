package com.xinghaifm.radio.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xinghaifm.radio.BuildConfig
import com.xinghaifm.radio.data.trackCoverCacheKey
import com.xinghaifm.radio.model.AudioTrack
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.LyricLine
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.model.TrackPlayMode
import com.xinghaifm.radio.model.TrackSource
import com.xinghaifm.radio.model.isTrackMode
import com.xinghaifm.radio.player.PlaybackCacheManager
import com.xinghaifm.radio.ui.RadioUiState
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MiniPlayerBar(
    state: RadioUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val station = state.currentStation
    val activeTrack = if (state.sourceMode.isTrackMode) state.currentTrack else null
    val isTrack = activeTrack != null
    val isLocalTrack = activeTrack?.source == TrackSource.LOCAL

    val title = activeTrack?.title ?: (station?.name ?: "星海FM")
    val subtitle = if (activeTrack != null) {
        val defaultArtist = if (isLocalTrack) "本地曲库" else "远程 WebDAV"
        "${activeTrack.artist.ifBlank { defaultArtist }} · ${activeTrack.extension}"
    } else {
        "${station?.frequency ?: "FM"} · ${station?.currentProgram ?: "华语音乐广播"}"
    }

    val isActive = state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.CONNECTING
    val outlineBrush = Brush.linearGradient(
        listOf(
            if (glass.isDark) Color(0xFFF45C4C).copy(alpha = 0.82f) else AccentCrimson.copy(alpha = 0.72f),
            if (glass.isDark) Color(0xFFF05243) else AccentCrimson,
            AccentCrimson.copy(alpha = if (isActive) 0.92f else 0.72f),
        )
    )

    GlassDockSurface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = AccentCrimson.copy(alpha = 0.28f),
                spotColor = AccentCrimson.copy(alpha = 0.28f),
            )
            .clickable(onClick = onOpenNowPlaying),
        shape = RoundedCornerShape(24.dp),
        cornerRadius = 24.dp,
        shadowElevation = 10.dp,
        borderWidth = 1.4.dp,
        borderBrush = outlineBrush,
        refraction = 6.5.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, AccentCrimson.copy(alpha = 0.38f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (activeTrack != null) {
                        val trackArt = state.currentTrackArt ?: state.trackCovers[trackCoverCacheKey(activeTrack)]
                        if (trackArt != null) {
                            Image(
                                bitmap = trackArt,
                                contentDescription = activeTrack.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(AccentCrimson.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isLocalTrack) Icons.Rounded.MusicNote else Icons.Rounded.LibraryMusic,
                                    contentDescription = null,
                                    tint = AccentCrimson,
                                )
                            }
                        }
                    } else if (station != null) {
                        StationArtworkTile(station = station, compact = true, modifier = Modifier.matchParentSize())
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            state.isReconnecting -> if (state.reconnectSecondsLeft > 0) {
                                "${state.errorMessage ?: "正在重连"} (${state.reconnectSecondsLeft}s)"
                            } else {
                                state.errorMessage ?: "等待网络恢复…"
                            }
                            state.status == PlaybackStatus.CONNECTING -> "正在缓冲连接…"
                            else -> subtitle
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (state.status == PlaybackStatus.PLAYING) AccentCrimson else glass.textPrimary.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onTogglePlayPause) {
                    when (state.status) {
                        PlaybackStatus.CONNECTING -> CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = AccentCrimson,
                            strokeWidth = 2.dp,
                        )
                        PlaybackStatus.PLAYING -> Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "暂停",
                            tint = AccentCrimson,
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = glass.textPrimary,
                        )
                    }
                }

                IconButton(onClick = onNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = if (isTrack) "下一首" else "下一台",
                        tint = glass.textPrimary,
                    )
                }
            }

            if (isTrack && state.trackDurationMs > 0L) {
                val fraction = (state.trackPositionMs.toFloat() / state.trackDurationMs.toFloat())
                    .coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(glass.divider),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(AccentCrimson),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NowPlayingModalSheet(
    state: RadioUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRandom: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onSelectStation: (RadioStation) -> Unit,
    onSelectTrack: (AudioTrack) -> Unit,
    onSeekTrack: (Long) -> Unit,
    onRetryOnlineLyrics: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onBoostDbChange: (Int) -> Unit,
    onReplayGainChange: (Boolean) -> Unit,
    onOpenDetail: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val station = state.currentStation
    val activeTrack = if (state.sourceMode.isTrackMode) state.currentTrack else null
    val isTrack = activeTrack != null
    val isLocalTrack = activeTrack?.source == TrackSource.LOCAL
    val isFav = station != null && station.id in state.favorites
    var controlsSheetOpen by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var queueSheetOpen by rememberSaveable { mutableStateOf(false) }

    val displayVolumePct = if (state.isMuted) 0 else (state.volume * 100).roundToInt()
    val sleepBadge = state.sleepSecondsLeft?.let { "定时 ${(it + 59) / 60}分" }
    val controlSummary = listOfNotNull(
        if (displayVolumePct == 0) "静音" else "$displayVolumePct%",
        state.eqPreset.label,
        sleepBadge,
    ).joinToString(" · ")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogView = LocalView.current
        val keepScreenAwake = state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.CONNECTING
        DisposableEffect(dialogView, keepScreenAwake) {
            dialogView.keepScreenOn = keepScreenAwake
            val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
            if (keepScreenAwake) {
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            onDispose {
                dialogView.keepScreenOn = false
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(glass.background, glass.backgroundBottom)
                    )
                ),
        ) {
            // Live diffused album art / chromatic ambient glow behind the Liquid Glass sheet
            if (glass.supportsLiveBlur) {
                val trackArt = activeTrack?.let {
                    state.currentTrackArt ?: state.trackCovers[trackCoverCacheKey(it)]
                }
                if (trackArt != null) {
                    Image(
                        bitmap = trackArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .align(Alignment.TopCenter)
                            .blur(60.dp)
                            .alpha(if (glass.isDark) 0.36f else 0.28f),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(380.dp)
                    .align(Alignment.TopCenter)
                    .offset(y = (-65).dp)
                    .then(
                        if (glass.supportsLiveBlur) {
                            Modifier.blur(46.dp)
                        } else {
                            Modifier
                        }
                    )
                    .background(
                        Brush.radialGradient(listOf(glass.ambientGlowTop, Color.Transparent))
                    ),
            )
            Box(
                modifier = Modifier
                    .size(300.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 80.dp, y = 40.dp)
                    .then(
                        if (glass.supportsLiveBlur) {
                            Modifier.blur(48.dp)
                        } else {
                            Modifier
                        }
                    )
                    .background(
                        Brush.radialGradient(listOf(glass.ambientGlowSide, Color.Transparent))
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(glass.sheetFill),
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                val minViewportHeight = maxHeight
                val topTrackInlineLayout = isTrack && !showLyrics
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minViewportHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = 22.dp,
                            vertical = if (topTrackInlineLayout) 10.dp else 14.dp,
                        ),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val headerContent: @Composable () -> Unit = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = onDismiss,
                                shape = CircleShape,
                                color = glass.nestedControlFill,
                                border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "收起全屏播放器",
                                        tint = glass.textPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = when {
                                        isLocalTrack -> "本地无损曲库"
                                        isTrack -> "WebDAV 私人曲库"
                                        else -> station?.region?.label ?: "星海FM"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = glass.textSecondary,
                                )
                                Text(
                                    text = if (activeTrack != null) activeTrack.extension else (station?.frequency ?: "FM"),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AccentCrimson,
                                )
                            }

                            if (!isTrack && station != null) {
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onOpenDetail()
                                    },
                                    shape = CircleShape,
                                    color = glass.nestedControlFill,
                                    border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.CalendarMonth,
                                            contentDescription = "节目单",
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else if (isTrack) {
                                Surface(
                                    onClick = { showLyrics = !showLyrics },
                                    shape = CircleShape,
                                    color = if (showLyrics) AccentCrimson.copy(alpha = 0.16f) else glass.nestedControlFill,
                                    border = BorderStroke(
                                        width = 0.85.dp,
                                        color = if (showLyrics) AccentCrimson.copy(alpha = 0.55f) else glass.nestedControlBorder,
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lyrics,
                                            contentDescription = if (showLyrics) "返回封面" else "全屏歌词",
                                            tint = if (showLyrics) AccentCrimson else glass.textPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.size(40.dp))
                            }
                        }
                    }

                    val centerHeroStage: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = if (topTrackInlineLayout) 6.dp else 12.dp,
                                    bottom = if (topTrackInlineLayout) 10.dp else 12.dp,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (isTrack && showLyrics) {
                                SyncedLyricsStage(
                                    lyrics = state.currentTrackLyrics,
                                    sourceLabel = state.lyricsSourceLabel,
                                    loading = state.lyricsLoading,
                                    positionMs = state.trackPositionMs,
                                    onSeek = onSeekTrack,
                                    onRetryOnline = onRetryOnlineLyrics,
                                    onCloseLyrics = { showLyrics = false },
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (isTrack) Modifier.size(190.dp)
                                            else Modifier.width(268.dp).height(201.dp)
                                        )
                                        .shadow(elevation = 16.dp, shape = RoundedCornerShape(26.dp))
                                        .clip(RoundedCornerShape(26.dp))
                                        .border(1.dp, glass.cardBorderTop, RoundedCornerShape(26.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (activeTrack != null) {
                                        val trackArt = state.currentTrackArt ?: state.trackCovers[trackCoverCacheKey(activeTrack)]
                                        if (trackArt != null) {
                                            Image(
                                                bitmap = trackArt,
                                                contentDescription = activeTrack.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(AccentCrimson.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = if (isLocalTrack) Icons.Rounded.MusicNote else Icons.Rounded.LibraryMusic,
                                                    contentDescription = null,
                                                    tint = AccentCrimson,
                                                    modifier = Modifier.size(64.dp),
                                                )
                                            }
                                        }
                                    } else if (station != null) {
                                        StationArtworkTile(station = station, compact = false, modifier = Modifier.matchParentSize())
                                    }
                                }
                            }

                            if (topTrackInlineLayout) {
                                Spacer(modifier = Modifier.height(12.dp))
                                CompactThreeLineLyricsBox(
                                    lyrics = state.currentTrackLyrics,
                                    loading = state.lyricsLoading,
                                    positionMs = state.trackPositionMs,
                                    onOpenFullLyrics = { showLyrics = true },
                                    onRetryOnline = onRetryOnlineLyrics,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            } else {
                                Spacer(modifier = Modifier.height(20.dp))
                            }

                            Text(
                                text = activeTrack?.title ?: (station?.name ?: "星海FM"),
                                fontSize = if (topTrackInlineLayout) 18.5.sp else 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = glass.textPrimary,
                                maxLines = if (topTrackInlineLayout) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(if (topTrackInlineLayout) 3.dp else 5.dp))
                            Text(
                                text = if (activeTrack != null) {
                                    val defaultSource = if (isLocalTrack) "本地曲库" else "远程 WebDAV 曲库"
                                    val rgBadge = if (state.replayGainEnabled && abs(state.activeReplayGainDb) > 0.15f) {
                                        String.format(Locale.US, " · RG %+.1fdB", state.activeReplayGainDb)
                                    } else {
                                        ""
                                    }
                                    "${activeTrack.artist.ifBlank { defaultSource }} · ${activeTrack.extension}$rgBadge"
                                } else {
                                    "${station?.frequency ?: ""} · ${station?.city ?: ""} · ${station?.codec ?: ""} ${station?.bitrate ?: 0}kbps"
                                },
                                fontSize = if (topTrackInlineLayout) 12.sp else 13.sp,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Spacer(modifier = Modifier.height(if (topTrackInlineLayout) 7.dp else 14.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LiveSpectrumBars(status = state.status, barCount = 10)
                                Text(
                                    text = when {
                                        state.isReconnecting -> if (state.reconnectSecondsLeft > 0) {
                                            "${state.errorMessage ?: "信号重连中"} (${state.reconnectSecondsLeft}s)"
                                        } else {
                                            state.errorMessage ?: "等待网络恢复…"
                                        }
                                        state.status == PlaybackStatus.PLAYING && isLocalTrack ->
                                            "本地曲库播放中 · ${activeTrack?.folderLabel?.ifBlank { "本机音频" } ?: "本机音频"}"
                                        state.status == PlaybackStatus.PLAYING && isTrack ->
                                            "远程曲库播放中"
                                        state.status == PlaybackStatus.PLAYING ->
                                            "直播中 · 已收听 ${formatDurationSeconds(state.elapsedSeconds)}"
                                        state.status == PlaybackStatus.CONNECTING ->
                                            if (isTrack) "正在加载音频…" else "正在缓冲连接直播流…"
                                        state.status == PlaybackStatus.ERROR -> state.errorMessage ?: "播放出错"
                                        else -> if (isTrack) {
                                            if (isLocalTrack) "本地音乐待命" else "远程曲库待命"
                                        } else {
                                            station?.currentProgram ?: "准备收听"
                                        }
                                    },
                                    fontSize = if (topTrackInlineLayout) 11.5.sp else 12.sp,
                                    color = if (state.status == PlaybackStatus.ERROR) AccentCrimson else glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (isTrack) {
                                Spacer(modifier = Modifier.height(if (topTrackInlineLayout) 12.dp else 18.dp))
                                TrackProgressScrubber(
                                    positionMs = state.trackPositionMs,
                                    durationMs = state.trackDurationMs,
                                    extension = activeTrack?.extension ?: "AUDIO",
                                    onSeek = onSeekTrack,
                                )
                            }

                            Spacer(modifier = Modifier.height(if (topTrackInlineLayout) 14.dp else 22.dp))

                            // Primary Playback Controls
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isTrack) {
                                    IconButton(onClick = onCyclePlayMode) {
                                        val modeIcon = when (state.trackPlayMode) {
                                            TrackPlayMode.LOOP_ALL -> Icons.Rounded.Repeat
                                            TrackPlayMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
                                            TrackPlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                                        }
                                        Icon(
                                            imageVector = modeIcon,
                                            contentDescription = state.trackPlayMode.label,
                                            tint = AccentCrimson,
                                        )
                                    }
                                } else {
                                    IconButton(onClick = onRandom) {
                                        Icon(
                                            Icons.Rounded.Shuffle,
                                            contentDescription = "随机电台",
                                            tint = glass.textSecondary,
                                        )
                                    }
                                }
                                IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一曲", tint = glass.textPrimary, modifier = Modifier.size(32.dp))
                                }
                                Surface(
                                    onClick = onTogglePlayPause,
                                    shape = CircleShape,
                                    color = AccentCrimson,
                                    modifier = Modifier.size(if (topTrackInlineLayout) 62.dp else 68.dp),
                                    shadowElevation = 8.dp,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        when (state.status) {
                                            PlaybackStatus.CONNECTING -> CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                color = Color.White,
                                                strokeWidth = 2.5.dp,
                                            )
                                            PlaybackStatus.PLAYING -> Icon(
                                                imageVector = Icons.Rounded.Pause,
                                                contentDescription = "暂停",
                                                tint = Color.White,
                                                modifier = Modifier.size(32.dp),
                                            )
                                            else -> Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "播放",
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp),
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一曲", tint = glass.textPrimary, modifier = Modifier.size(32.dp))
                                }
                                if (!isTrack && station != null) {
                                    IconButton(onClick = { onToggleFavorite(station.id) }) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "收藏",
                                            tint = if (isFav) AccentCrimson else glass.textSecondary,
                                        )
                                    }
                                } else if (isTrack) {
                                    IconButton(
                                        onClick = { queueSheetOpen = true },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                            contentDescription = "播放队列",
                                            tint = if (state.trackQueue.size > 1) glass.textPrimary else glass.textSecondary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(48.dp))
                                }
                            }

                            if (!isTrack) {
                                Spacer(modifier = Modifier.height(18.dp))
                                GlassInsetPanel(
                                    cornerRadius = 16.dp,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                        FmDialScaleRow(
                                            stations = state.stations,
                                            activeStation = station,
                                            onSelectStation = onSelectStation,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (topTrackInlineLayout) {
                        // Anchor header + album cover + 3-line lyrics + controls near the top, keeping bottom dock below
                        Column(modifier = Modifier.fillMaxWidth()) {
                            headerContent()
                            Spacer(modifier = Modifier.height(8.dp))
                            centerHeroStage()
                        }
                    } else {
                        headerContent()
                        centerHeroStage()
                    }

                    // Bottom Control Dock: Single Unified Button opening Audio/Timer Popup Sheet
                    Surface(
                        onClick = { controlsSheetOpen = true },
                        shape = RoundedCornerShape(18.dp),
                        color = if (controlsSheetOpen) AccentCrimson.copy(alpha = 0.12f) else glass.nestedControlFill,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (controlsSheetOpen) AccentCrimson.copy(alpha = 0.55f) else glass.nestedControlBorder,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = AccentCrimson,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "音量 · 音效 · 定时",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = glass.textPrimary,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 8.dp),
                            ) {
                                Text(
                                    text = controlSummary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "打开调音面板",
                                    tint = if (controlsSheetOpen) AccentCrimson else glass.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            NowPlayingControlsOverlaySheet(
                visible = controlsSheetOpen,
                state = state,
                onDismiss = { controlsSheetOpen = false },
                onVolumeChange = onVolumeChange,
                onToggleMute = onToggleMute,
                onEqPresetChange = onEqPresetChange,
                onBoostDbChange = onBoostDbChange,
                onReplayGainChange = onReplayGainChange,
                onSetSleepTimer = onSetSleepTimer,
            )

            if (isTrack && queueSheetOpen) {
                TrackQueueOverlaySheet(
                    state = state,
                    onDismiss = { queueSheetOpen = false },
                    onSelectTrack = { track ->
                        onSelectTrack(track)
                        queueSheetOpen = false
                    },
                    onCyclePlayMode = onCyclePlayMode,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingControlsOverlaySheet(
    visible: Boolean,
    state: RadioUiState,
    onDismiss: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onBoostDbChange: (Int) -> Unit,
    onReplayGainChange: (Boolean) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val displayVolumePct = if (state.isMuted) 0 else (state.volume * 100).roundToInt()

    BackHandler(enabled = visible, onBack = onDismiss)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = glass.sheetFill,
                    border = BorderStroke(0.9.dp, glass.cardBorderTop),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 600.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(top = 10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(glass.nestedControlBorder),
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = AccentCrimson,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "音量 · 音效 · 定时",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = glass.textPrimary,
                                )
                            }
                            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "关闭调音面板",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = glass.divider)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Volume Control
                            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("音量调节", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                                        Text(
                                            text = if (state.isMuted || displayVolumePct == 0) "已静音" else "$displayVolumePct%",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = AccentCrimson,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = onToggleMute) {
                                            Icon(
                                                imageVector = if (state.isMuted || state.volume == 0f)
                                                    Icons.AutoMirrored.Rounded.VolumeOff
                                                else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = "静音切换",
                                                tint = glass.textSecondary,
                                            )
                                        }
                                        Slider(
                                            value = if (state.isMuted) 0f else state.volume,
                                            onValueChange = onVolumeChange,
                                            modifier = Modifier.weight(1f),
                                            colors = SliderDefaults.colors(
                                                thumbColor = AccentCrimson,
                                                activeTrackColor = AccentCrimson,
                                                inactiveTrackColor = glass.nestedControlBorder,
                                            ),
                                        )
                                    }
                                }
                            }

                            // Native Media3 Audio DSP Equalizer + Boost + ReplayGain
                            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Media3 原生音效引擎", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        EqPreset.entries.forEach { preset ->
                                            val selected = state.eqPreset == preset
                                            FilterChip(
                                                selected = selected,
                                                onClick = { onEqPresetChange(preset) },
                                                label = { Text(preset.label, fontSize = 12.sp) },
                                                colors = glassFilterChipColors(),
                                                border = glassFilterChipBorder(selected),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(0, 3, 6).forEach { db ->
                                            val selected = state.boostDb == db
                                            FilterChip(
                                                selected = selected,
                                                onClick = { onBoostDbChange(db) },
                                                label = { Text(if (db == 0) "标准响度" else "+${db}dB 增益", fontSize = 12.sp) },
                                                colors = glassFilterChipColors(),
                                                border = glassFilterChipBorder(selected),
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    HorizontalDivider(color = glass.divider)
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("ReplayGain 响度均衡", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                                            Text(
                                                text = "自动平衡曲目间音量差异",
                                                fontSize = 11.sp,
                                                color = glass.textSecondary,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Switch(
                                            checked = state.replayGainEnabled,
                                            onCheckedChange = onReplayGainChange,
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = AccentCrimson,
                                                uncheckedThumbColor = glass.textSecondary,
                                                uncheckedTrackColor = glass.nestedControlFill,
                                                uncheckedBorderColor = glass.nestedControlBorder,
                                            ),
                                        )
                                    }
                                }
                            }

                            // Sleep Timer with Custom Duration
                            SleepTimerControlCard(
                                sleepSecondsLeft = state.sleepSecondsLeft,
                                activeSleepMinutes = state.activeSleepMinutes,
                                onSetSleepTimer = onSetSleepTimer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackQueueOverlaySheet(
    state: RadioUiState,
    onDismiss: () -> Unit,
    onSelectTrack: (AudioTrack) -> Unit,
    onCyclePlayMode: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val queue = state.trackQueue
    val activeIndex = remember(queue, state.currentTrack?.id) {
        state.currentTrack?.let { cur -> queue.indexOfFirst { it.id == cur.id } } ?: -1
    }
    val listState = rememberLazyListState()

    BackHandler(onBack = onDismiss)

    LaunchedEffect(activeIndex) {
        if (activeIndex > 0) {
            listState.scrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = glass.sheetFill,
            border = BorderStroke(0.9.dp, glass.cardBorderTop),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 10.dp, bottom = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(glass.nestedControlBorder),
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = AccentCrimson,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "播放队列 (${queue.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = glass.textPrimary,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = onCyclePlayMode,
                            shape = RoundedCornerShape(999.dp),
                            color = glass.nestedControlFill,
                            border = BorderStroke(0.85.dp, glass.nestedControlBorder),
                        ) {
                            Text(
                                text = state.trackPlayMode.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = AccentCrimson,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭队列",
                                tint = glass.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = glass.divider)

                if (queue.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("当前播放队列为空", fontSize = 13.sp, color = glass.textSecondary)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        itemsIndexed(queue, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                            val isCurrent = state.currentTrack?.id == track.id
                            val art = state.trackCovers[trackCoverCacheKey(track)]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) AccentCrimson.copy(alpha = 0.11f) else Color.Transparent)
                                    .clickable { onSelectTrack(track) }
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.width(28.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isCurrent) {
                                        Icon(
                                            imageVector = if (state.status == PlaybackStatus.PLAYING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        Text(
                                            text = "${idx + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = glass.textSecondary,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(glass.nestedControlFill),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (art != null) {
                                        Image(
                                            bitmap = art,
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (track.source == TrackSource.LOCAL) Icons.Rounded.MusicNote else Icons.Rounded.LibraryMusic,
                                            contentDescription = null,
                                            tint = AccentCrimson,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) AccentCrimson else glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val subParts = buildList {
                                        add(track.artist.ifBlank { if (track.source == TrackSource.LOCAL) "本地音乐" else "WebDAV" })
                                        if (track.extension.isNotBlank()) add(track.extension)
                                        if (track.durationMs > 0L) add(formatDurationMs(track.durationMs))
                                    }
                                    Text(
                                        text = subParts.joinToString(" · "),
                                        fontSize = 11.sp,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (idx < queue.lastIndex) {
                                HorizontalDivider(color = glass.divider.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactThreeLineLyricsBox(
    lyrics: List<LyricLine>,
    loading: Boolean,
    positionMs: Long,
    onOpenFullLyrics: () -> Unit,
    onRetryOnline: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val hasTimestamps = remember(lyrics) { lyrics.any { it.timeMs >= 0L } }
    val activeIdx = remember(lyrics, positionMs, hasTimestamps) {
        if (!hasTimestamps) -1
        else lyrics.indexOfLast { it.timeMs in 0L..positionMs }
    }

    val displaySlots: List<Pair<String, Boolean>> = remember(lyrics, activeIdx, hasTimestamps) {
        if (lyrics.isEmpty()) {
            emptyList()
        } else if (!hasTimestamps) {
            (0 until 3).map { i -> (lyrics.getOrNull(i)?.text ?: "") to false }
        } else {
            val startIdx = when {
                lyrics.size <= 3 -> 0
                activeIdx <= 0 -> 0
                activeIdx >= lyrics.lastIndex -> lyrics.size - 3
                else -> activeIdx - 1
            }
            (0 until 3).map { offset ->
                val idx = startIdx + offset
                val lineText = lyrics.getOrNull(idx)?.text.orEmpty()
                val isActive = idx == activeIdx && lineText.isNotEmpty()
                lineText to isActive
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (lyrics.isEmpty() && !loading) onRetryOnline() else onOpenFullLyrics()
            }
            .heightIn(min = 74.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = AccentCrimson,
                        strokeWidth = 1.8.dp,
                    )
                    Text(
                        text = "正在匹配歌词…",
                        fontSize = 12.sp,
                        color = glass.textSecondary,
                    )
                }
            }
            displaySlots.isEmpty() -> {
                Text(
                    text = "暂无歌词 · 点击联网匹配",
                    fontSize = 12.sp,
                    color = glass.textSecondary.copy(alpha = 0.80f),
                    textAlign = TextAlign.Center,
                )
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    displaySlots.forEach { (text, isActive) ->
                        Text(
                            text = text.ifEmpty { " " },
                            fontSize = if (isActive) 13.5.sp else 12.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                text.isEmpty() -> Color.Transparent
                                isActive -> AccentCrimson
                                else -> glass.textSecondary.copy(alpha = 0.78f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsStage(
    lyrics: List<LyricLine>,
    sourceLabel: String?,
    loading: Boolean,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onRetryOnline: () -> Unit,
    onCloseLyrics: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val listState = rememberLazyListState()
    val hasTimestamps = remember(lyrics) { lyrics.any { it.timeMs >= 0L } }
    val activeIdx = remember(lyrics, positionMs, hasTimestamps) {
        if (!hasTimestamps) -1
        else lyrics.indexOfLast { it.timeMs in 0L..positionMs }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    GlassInsetPanel(
        cornerRadius = 24.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(256.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AccentCrimson, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("正在读取与匹配歌词…", fontSize = 12.sp, color = glass.textSecondary)
                    }
                }
                lyrics.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("未找到本地或在线歌词", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onRetryOnline,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("尝试联网匹配歌词", fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "返回专辑封面视图",
                            fontSize = 11.sp,
                            color = glass.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onCloseLyrics)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(lyrics) { idx, line ->
                            val isActive = idx == activeIdx
                            Text(
                                text = line.text,
                                fontSize = if (isActive) 15.5.sp else 13.5.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                color = if (isActive) AccentCrimson else glass.textSecondary.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                                lineHeight = 22.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (line.timeMs >= 0L) onSeek(line.timeMs)
                                    }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onCloseLyrics,
                            shape = RoundedCornerShape(999.dp),
                            color = glass.nestedControlFill,
                            border = BorderStroke(0.75.dp, glass.nestedControlBorder),
                        ) {
                            Text(
                                text = "返回封面",
                                fontSize = 10.sp,
                                color = glass.textSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }

                        Surface(
                            onClick = onRetryOnline,
                            shape = RoundedCornerShape(999.dp),
                            color = glass.nestedControlFill,
                            border = BorderStroke(0.75.dp, glass.nestedControlBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!sourceLabel.isNullOrBlank()) {
                                    Text(
                                        text = sourceLabel,
                                        fontSize = 10.sp,
                                        color = AccentCrimson,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "重新联网匹配歌词",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackProgressScrubber(
    positionMs: Long,
    durationMs: Long,
    extension: String,
    onSeek: (Long) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val density = LocalDensity.current
    var barWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentOnSeek by rememberUpdatedState(onSeek)

    val safeDuration = durationMs.coerceAtLeast(0L)
    val liveFraction = if (safeDuration > 0L) {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayFraction = if (isDragging) dragFraction else liveFraction
    val displayPosMs = if (safeDuration > 0L) {
        (displayFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
    } else {
        0L
    }
    val remainingMs = (safeDuration - displayPosMs).coerceAtLeast(0L)

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 9.dp else 5.dp,
        label = "scrubberTrackHeight",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isDragging) 18.dp else 13.dp,
        label = "scrubberThumbSize",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val dur = currentDurationMs
                        if (dur > 0L) {
                            val w = barWidthPx.coerceAtLeast(1).toFloat()
                            val f = (offset.x / w).coerceIn(0f, 1f)
                            currentOnSeek((f * dur).toLong())
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (currentDurationMs > 0L) {
                                isDragging = true
                                val w = barWidthPx.coerceAtLeast(1).toFloat()
                                dragFraction = (offset.x / w).coerceIn(0f, 1f)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (isDragging) {
                                change.consume()
                                val w = barWidthPx.coerceAtLeast(1).toFloat()
                                dragFraction = (change.position.x / w).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            if (isDragging) {
                                val dur = currentDurationMs
                                if (dur > 0L) {
                                    currentOnSeek((dragFraction * dur).toLong())
                                }
                                isDragging = false
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Pill Rail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(glass.insetFill)
                    .border(0.75.dp, glass.nestedControlBorder, RoundedCornerShape(999.dp)),
            ) {
                if (safeDuration > 0L && displayFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(displayFraction.coerceIn(0.005f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFFFF6B5B), AccentCrimson)
                                )
                            ),
                    )
                }
            }

            // Glowing Thumb Indicator
            if (safeDuration > 0L) {
                val thumbPx = with(density) { thumbSize.toPx() }
                val maxOffset = (barWidthPx - thumbPx).roundToInt().coerceAtLeast(0)
                val xPx = ((displayFraction * barWidthPx) - thumbPx / 2f)
                    .roundToInt()
                    .coerceIn(0, maxOffset)

                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = xPx, y = 0) }
                        .size(thumbSize)
                        .shadow(elevation = if (isDragging) 6.dp else 3.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.dp, AccentCrimson, CircleShape),
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDurationMs(displayPosMs),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = if (isDragging) FontWeight.Bold else FontWeight.Medium,
                color = if (isDragging) AccentCrimson else glass.textSecondary,
            )
            GlassInsetPanel(cornerRadius = 6.dp) {
                Text(
                    text = extension.ifBlank { "AUDIO" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = glass.textSecondary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            Text(
                text = if (safeDuration > 0L) {
                    "-${formatDurationMs(remainingMs)} / ${formatDurationMs(safeDuration)}"
                } else {
                    "--:--"
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = glass.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerControlCard(
    sleepSecondsLeft: Int?,
    activeSleepMinutes: Int?,
    onSetSleepTimer: (Int?) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val presetMinutes = listOf(15, 30, 45, 60)
    val isCustomActive = sleepSecondsLeft != null &&
        activeSleepMinutes != null &&
        activeSleepMinutes !in presetMinutes

    var customEditorOpen by rememberSaveable { mutableStateOf(false) }
    var customInputText by rememberSaveable {
        mutableStateOf(
            if (isCustomActive && activeSleepMinutes != null) activeSleepMinutes.toString() else "25"
        )
    }

    fun submitCustom() {
        val parsed = customInputText.trim().toIntOrNull()
        if (parsed != null && parsed > 0) {
            onSetSleepTimer(parsed.coerceIn(1, 240))
            customEditorOpen = false
        }
    }

    GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = sleepSecondsLeft?.let { "睡眠定时 · 剩余 ${formatDurationSeconds(it)}" } ?: "睡眠定时关闭",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = glass.textPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf<Int?>(null, 15, 30, 45, 60).forEach { mins ->
                    val selected = if (mins == null) {
                        sleepSecondsLeft == null
                    } else {
                        activeSleepMinutes == mins && sleepSecondsLeft != null
                    }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            customEditorOpen = false
                            onSetSleepTimer(mins)
                        },
                        label = { Text(if (mins == null) "关闭" else "${mins}分钟", fontSize = 12.sp) },
                        colors = glassFilterChipColors(),
                        border = glassFilterChipBorder(selected),
                    )
                }
                FilterChip(
                    selected = customEditorOpen || isCustomActive,
                    onClick = { customEditorOpen = !customEditorOpen },
                    label = {
                        Text(
                            text = if (isCustomActive) "自定义 ${activeSleepMinutes}分" else "自定义",
                            fontSize = 12.sp,
                        )
                    },
                    colors = glassFilterChipColors(),
                    border = glassFilterChipBorder(customEditorOpen || isCustomActive),
                )
            }

            AnimatedVisibility(visible = customEditorOpen) {
                GlassInsetPanel(
                    cornerRadius = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = {
                                val cur = customInputText.toIntOrNull() ?: 25
                                customInputText = (cur - 5).coerceIn(1, 240).toString()
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "减少5分钟", tint = glass.textPrimary, modifier = Modifier.size(16.dp))
                        }

                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(glass.controlFill)
                                .border(0.9.dp, glass.nestedControlBorder, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicTextField(
                                value = customInputText,
                                onValueChange = { next ->
                                    if (next.length <= 3 && next.all { it.isDigit() }) {
                                        customInputText = next
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitCustom() }),
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = glass.textPrimary,
                                    textAlign = TextAlign.Center,
                                ),
                                cursorBrush = SolidColor(AccentCrimson),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                val cur = customInputText.toIntOrNull() ?: 25
                                customInputText = (cur + 5).coerceIn(1, 240).toString()
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "增加5分钟", tint = glass.textPrimary, modifier = Modifier.size(16.dp))
                        }

                        Text(
                            text = "分钟",
                            fontSize = 12.sp,
                            color = glass.textSecondary,
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        Button(
                            onClick = { submitCustom() },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Text("设定", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationDetailModalSheet(
    station: RadioStation,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDeleteCustom: (() -> Unit)? = null,
) {
    val glass = LocalGlassPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = glass.sheetFill,
        contentColor = glass.textPrimary,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(glass.dockSheenTop, Color.Transparent)
                        )
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StationArtworkTile(
                    station = station,
                    compact = false,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(station.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${station.frequency} · ${station.region.label} · ${station.city}",
                        fontSize = 12.sp,
                        color = glass.textSecondary,
                    )
                    Text(
                        text = "${station.codec} ${station.bitrate}kbps · ${if (station.isHls) "HLS 自适应流" else "音频直连流"}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = AccentCrimson,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(station.description, fontSize = 13.sp, color = glass.textSecondary, lineHeight = 20.sp)
            if (station.isCustom) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = station.streamUrl,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = glass.textSecondary,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = onPlay,
                    shape = RoundedCornerShape(14.dp),
                    color = AccentCrimson,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isCurrent) "正在收听" else "立即收听", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
                Surface(
                    onClick = onToggleFavorite,
                    shape = RoundedCornerShape(14.dp),
                    color = glass.nestedControlFill,
                    border = BorderStroke(0.9.dp, glass.nestedControlBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isFavorite) AccentCrimson else glass.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isFavorite) "已收藏" else "收藏", fontSize = 14.sp)
                    }
                }
                if (station.isCustom && onDeleteCustom != null) {
                    Surface(
                        onClick = onDeleteCustom,
                        shape = RoundedCornerShape(14.dp),
                        color = AccentCrimson.copy(alpha = 0.12f),
                        border = BorderStroke(0.9.dp, AccentCrimson.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除自定义电台",
                                tint = AccentCrimson,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("删除", fontSize = 14.sp, color = AccentCrimson, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (station.schedule.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Text("参考节目单", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))

                GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        station.schedule.forEachIndexed { idx, slot ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(slot.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text("主持 · ${slot.host}", fontSize = 11.sp, color = glass.textSecondary)
                                }
                                Text(
                                    text = slot.time,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AccentCrimson,
                                )
                            }
                            if (idx < station.schedule.lastIndex) {
                                HorizontalDivider(color = glass.divider)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsModalSheet(
    state: RadioUiState,
    onDismiss: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onBoostDbChange: (Int) -> Unit,
    onReplayGainChange: (Boolean) -> Unit,
    onFilterShortLocalAudioChange: (Boolean) -> Unit,
    onPauseAutoExitMinutesChange: (Int) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    onGlassOpacityChange: (Float) -> Unit,
    onEcoGlassChange: (Boolean) -> Unit,
    onRefreshCovers: () -> Unit,
    onClearCoverCache: () -> Unit,
    onAutoTrackCoversChange: (Boolean) -> Unit,
    onClearTrackCoverCache: () -> Unit,
    onAutoFetchLyricsChange: (Boolean) -> Unit,
    onClearLyricsCache: () -> Unit,
    onMediaCacheMaxBytesChange: (Long) -> Unit,
    onClearMediaAudioCache: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val displayVolume = if (state.isMuted) 0f else state.volume

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.sheetFill,
        contentColor = glass.textPrimary,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(glass.dockSheenTop, Color.Transparent)
                        )
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("播放与音效设置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = glass.textPrimary)
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = glass.textSecondary,
                )
            }

            // Volume Control
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("音量调节", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                        Text(
                            text = if (state.isMuted || displayVolume == 0f) "已静音" else "${(displayVolume * 100).roundToInt()}%",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = AccentCrimson,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleMute) {
                            Icon(
                                imageVector = if (state.isMuted || state.volume == 0f)
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "静音切换",
                                tint = glass.textSecondary,
                            )
                        }
                        Slider(
                            value = displayVolume,
                            onValueChange = onVolumeChange,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = AccentCrimson,
                                activeTrackColor = AccentCrimson,
                                inactiveTrackColor = glass.nestedControlBorder,
                            ),
                        )
                    }
                }
            }

            // Equalizer + Loudness Boost
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Media3 原生音效引擎", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EqPreset.entries.forEach { preset ->
                            val selected = state.eqPreset == preset
                            FilterChip(
                                selected = selected,
                                onClick = { onEqPresetChange(preset) },
                                label = { Text(preset.label, fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 3, 6).forEach { db ->
                            val selected = state.boostDb == db
                            FilterChip(
                                selected = selected,
                                onClick = { onBoostDbChange(db) },
                                label = { Text(if (db == 0) "标准响度" else "+${db}dB 增益", fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = glass.divider)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ReplayGain 音轨响度均衡", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            Text(
                                text = "自动读取 ID3/FLAC 响度标签，减少切歌时音量忽大忽小",
                                fontSize = 11.sp,
                                color = glass.textSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.replayGainEnabled,
                            onCheckedChange = onReplayGainChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentCrimson,
                                uncheckedThumbColor = glass.textSecondary,
                                uncheckedTrackColor = glass.nestedControlFill,
                                uncheckedBorderColor = glass.nestedControlBorder,
                            ),
                        )
                    }
                }
            }

            // Sleep Timer with Custom Duration
            SleepTimerControlCard(
                sleepSecondsLeft = state.sleepSecondsLeft,
                activeSleepMinutes = state.activeSleepMinutes,
                onSetSleepTimer = onSetSleepTimer,
            )

            // Background & Screen-off Playback Protection
            BackgroundPlaybackProtectionCard(
                pauseAutoExitMinutes = state.pauseAutoExitMinutes,
                pauseExitSecondsLeft = state.pauseExitSecondsLeft,
                onPauseAutoExitMinutesChange = onPauseAutoExitMinutesChange,
            )

            // Theme Mode & Layered Glass Transparency Control
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("界面主题与多层玻璃", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { pref ->
                            val selected = state.themePreference == pref
                            FilterChip(
                                selected = selected,
                                onClick = { onThemePreferenceChange(pref) },
                                label = { Text(pref.label, fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    GlassInsetPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("玻璃叠加透明度", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = glass.textPrimary)
                                Text(
                                    text = "${(state.glassOpacity * 100).roundToInt()}%",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AccentCrimson,
                                )
                            }
                            Slider(
                                value = state.glassOpacity,
                                onValueChange = onGlassOpacityChange,
                                valueRange = 0.35f..0.95f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentCrimson,
                                    activeTrackColor = AccentCrimson,
                                    inactiveTrackColor = glass.nestedControlBorder,
                                ),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    0.45f to "清透 45%",
                                    0.72f to "均衡 72%",
                                    0.90f to "浓磨砂 90%",
                                ).forEach { (presetAlpha, label) ->
                                    val selected = kotlin.math.abs(state.glassOpacity - presetAlpha) < 0.04f
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onGlassOpacityChange(presetAlpha) },
                                        label = { Text(label, fontSize = 11.sp) },
                                        colors = glassFilterChipColors(),
                                        border = glassFilterChipBorder(selected),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    GlassInsetPanel(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("省电简洁玻璃", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        "关闭实时高斯模糊与 AGSL 折射着色器，显著降低滑动时 GPU 耗电"
                                    } else {
                                        "保持静态简洁半透明玻璃，减少绘制开销"
                                    },
                                    fontSize = 11.sp,
                                    color = glass.textSecondary,
                                    lineHeight = 15.sp,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Switch(
                                checked = state.ecoGlassEnabled,
                                onCheckedChange = onEcoGlassChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AccentCrimson,
                                    uncheckedThumbColor = glass.textSecondary,
                                    uncheckedTrackColor = glass.nestedControlFill,
                                    uncheckedBorderColor = glass.nestedControlBorder,
                                ),
                            )
                        }
                    }
                }
            }

            // Network Cover Cache Status & Actions
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Image, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("网络封面缓存", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                        }
                        Text(
                            text = if (state.coverCacheDownloading) {
                                "正在拉取 (${state.coverCacheCount}/${state.coverCacheTotal})"
                            } else {
                                "${state.coverCacheCount}/${state.coverCacheTotal} 台 · ${formatBytesCompact(state.coverCacheBytes)}"
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (state.coverCacheDownloading) AccentCrimson else glass.textSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "自动从多组城市地标与音乐场景图库为各电台拉取独立网络封面并缓存在本地，无网时自动显示预装封面。",
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                        lineHeight = 16.sp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onRefreshCovers,
                            enabled = !state.coverCacheDownloading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(if (state.coverCacheDownloading) "拉取中…" else "拉取更多网络封面", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onClearCoverCache,
                            enabled = state.cachedCovers.isNotEmpty() && !state.coverCacheDownloading,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("清理", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = glass.divider)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("歌曲专辑网络封面", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "本地与 WebDAV 歌曲优先读取内嵌封面，缺失时自动从 iTunes / MusicBrainz 拉取缓存",
                                fontSize = 11.sp,
                                color = glass.textSecondary,
                                lineHeight = 15.sp,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = state.autoFetchTrackCovers,
                            onCheckedChange = onAutoTrackCoversChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentCrimson,
                                uncheckedThumbColor = glass.textSecondary,
                                uncheckedTrackColor = glass.nestedControlFill,
                                uncheckedBorderColor = glass.nestedControlBorder,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已缓存专辑图 ${state.trackCoverCacheCount} 张 · ${formatBytesCompact(state.trackCoverCacheBytes)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = glass.textSecondary,
                        )
                        OutlinedButton(
                            onClick = onClearTrackCoverCache,
                            enabled = state.trackCoverCacheCount > 0,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("清理专辑缓存", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = glass.divider)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("歌曲在线自动匹配歌词", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "本地与 WebDAV 歌曲缺少 .lrc 或内嵌歌词时，自动从 LRCLIB / Lyrics.ovh 拉取并缓存",
                                fontSize = 11.sp,
                                color = glass.textSecondary,
                                lineHeight = 15.sp,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = state.autoFetchLyrics,
                            onCheckedChange = onAutoFetchLyricsChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentCrimson,
                                uncheckedThumbColor = glass.textSecondary,
                                uncheckedTrackColor = glass.nestedControlFill,
                                uncheckedBorderColor = glass.nestedControlBorder,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已缓存歌词 ${state.lyricsCacheCount} 份 · ${formatBytesCompact(state.lyricsCacheBytes)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = glass.textSecondary,
                        )
                        OutlinedButton(
                            onClick = onClearLyricsCache,
                            enabled = state.lyricsCacheCount > 0,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("清理歌词缓存", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Media3 SimpleCache (Configurable Cap) & Local Library Filter
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Media3 音频边听边存", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                        }
                        Text(
                            text = "${formatBytesCompact(state.mediaCacheUsedBytes)} / ${formatCacheCapacityLabel(state.mediaCacheMaxBytes)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = AccentCrimson,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "远程 WebDAV 歌曲自动采用 LRU 磁盘缓存（上限 ${formatCacheCapacityLabel(state.mediaCacheMaxBytes)}），重复收听与拖拽进度无需重复走流量。",
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                        lineHeight = 16.sp,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaybackCacheManager.CACHE_SIZE_OPTIONS.forEach { optionBytes ->
                            val selected = state.mediaCacheMaxBytes == optionBytes
                            FilterChip(
                                selected = selected,
                                onClick = { onMediaCacheMaxBytesChange(optionBytes) },
                                label = { Text(formatCacheCapacityLabel(optionBytes), fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
                        }
                    }
                    if (state.mediaCacheActiveMaxBytes != state.mediaCacheMaxBytes) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "已保存上限 ${formatCacheCapacityLabel(state.mediaCacheMaxBytes)}，重启应用后对缓存淘汰器生效",
                            fontSize = 11.sp,
                            color = AccentCrimson,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val cacheFraction = if (state.mediaCacheMaxBytes > 0L) {
                        (state.mediaCacheUsedBytes.toFloat() / state.mediaCacheMaxBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(glass.insetFill)
                            .border(0.7.dp, glass.nestedControlBorder, RoundedCornerShape(999.dp)),
                    ) {
                        if (cacheFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(cacheFraction.coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .background(AccentCrimson),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已缓存音轨分片 ${state.mediaCacheEntryCount} 条",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = glass.textSecondary,
                        )
                        OutlinedButton(
                            onClick = onClearMediaAudioCache,
                            enabled = state.mediaCacheUsedBytes > 0L || state.mediaCacheEntryCount > 0,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("清理播放缓存", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = glass.divider)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("过滤 30 秒以下短音频", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                            Text(
                                text = "本地曲库自动隐藏提示音、铃声与短语音文件",
                                fontSize = 11.sp,
                                color = glass.textSecondary,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.filterShortLocalAudio,
                            onCheckedChange = onFilterShortLocalAudioChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentCrimson,
                                uncheckedThumbColor = glass.textSecondary,
                                uncheckedTrackColor = glass.nestedControlFill,
                                uncheckedBorderColor = glass.nestedControlBorder,
                            ),
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundPlaybackProtectionCard(
    pauseAutoExitMinutes: Int,
    pauseExitSecondsLeft: Int?,
    onPauseAutoExitMinutesChange: (Int) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkIgnoringBattery(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var ignoringBatteryOpt by remember { mutableStateOf(checkIgnoringBattery()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoringBatteryOpt = checkIgnoringBattery()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun requestBatteryExemption() {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    fun openAppBatteryDetails() {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = AccentCrimson,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("后台与熄屏播放保护", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                }
                Text(
                    text = if (ignoringBatteryOpt) "已加入白名单" else "建议开启",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ignoringBatteryOpt) Color(0xFF16A34A) else AccentCrimson,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (ignoringBatteryOpt) {
                    "已忽略系统电池优化，并启用后台 Wi-Fi/CPU 保活与断网自动续播。如仍偶发熄屏中断，可在系统应用详情中设为「允许后台运行 / 自启动」。"
                } else {
                    "部分手机熄屏后会限制后台联网或挂起电台重连。建议开启「忽略电池优化 / 无限制耗电」以确保熄屏连续收听稳定不中断。"
                },
                fontSize = 11.sp,
                color = glass.textSecondary,
                lineHeight = 16.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ignoringBatteryOpt) {
                    Button(
                        onClick = { requestBatteryExemption() },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("忽略电池优化", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                OutlinedButton(
                    onClick = { openAppBatteryDetails() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = if (ignoringBatteryOpt) Modifier.fillMaxWidth() else Modifier,
                ) {
                    Text(if (ignoringBatteryOpt) "前往系统应用详情" else "应用详情", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = glass.divider)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("暂停超时自动退出后台", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = glass.textPrimary)
                Text(
                    text = when {
                        pauseExitSecondsLeft != null -> "${formatDurationSeconds(pauseExitSecondsLeft)} 后退出"
                        pauseAutoExitMinutes <= 0 -> "已关闭"
                        else -> "暂停 ${pauseAutoExitMinutes} 分钟后"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = if (pauseExitSecondsLeft != null || pauseAutoExitMinutes > 0) AccentCrimson else glass.textSecondary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "暂停播放超过设定时间未恢复时，自动清除通知栏控件并完全退出后台播放服务以节省电量。",
                fontSize = 11.sp,
                color = glass.textSecondary,
                lineHeight = 16.sp,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 5, 10, 30).forEach { mins ->
                    val selected = pauseAutoExitMinutes == mins
                    FilterChip(
                        selected = selected,
                        onClick = { onPauseAutoExitMinutesChange(mins) },
                        label = { Text(if (mins == 0) "关闭" else "${mins}分钟", fontSize = 12.sp) },
                        colors = glassFilterChipColors(),
                        border = glassFilterChipBorder(selected),
                    )
                }
            }
        }
    }
}

@Composable
private fun glassFilterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = LocalGlassPalette.current.nestedControlFill,
    labelColor = LocalGlassPalette.current.textSecondary,
    selectedContainerColor = AccentCrimson.copy(alpha = 0.18f),
    selectedLabelColor = if (LocalGlassPalette.current.isDark) Color(0xFFFF7A6B) else Color(0xFFC52B1C),
)

@Composable
private fun glassFilterChipBorder(selected: Boolean) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = LocalGlassPalette.current.nestedControlBorder,
    selectedBorderColor = AccentCrimson.copy(alpha = 0.65f),
    borderWidth = 1.dp,
    selectedBorderWidth = 1.dp,
)

private fun formatCacheCapacityLabel(bytes: Long): String {
    val mb = bytes / (1024L * 1024L)
    return if (mb >= 1024L) {
        val gb = mb / 1024.0
        if (gb % 1.0 == 0.0) String.format(Locale.US, "%.0f GB", gb)
        else String.format(Locale.US, "%.1f GB", gb)
    } else {
        "$mb MB"
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) String.format(Locale.US, "%.1f MB", kb / 1024.0)
    else String.format(Locale.US, "%.0f KB", kb)
}

private fun formatDurationSeconds(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatDurationMs(ms: Long): String = formatDurationSeconds((ms / 1000L).toInt().coerceAtLeast(0))
