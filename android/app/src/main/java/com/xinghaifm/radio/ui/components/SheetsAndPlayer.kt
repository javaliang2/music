package com.xinghaifm.radio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinghaifm.radio.data.trackCoverCacheKey
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.ThemePreference
import com.xinghaifm.radio.model.TrackSource
import com.xinghaifm.radio.model.isTrackMode
import com.xinghaifm.radio.ui.RadioUiState
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import java.util.Locale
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

    GlassDockSurface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenNowPlaying),
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 10.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp)),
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
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (state.status == PlaybackStatus.CONNECTING) "正在缓冲连接…" else subtitle,
                    fontSize = 11.sp,
                    color = if (state.status == PlaybackStatus.PLAYING) AccentCrimson else glass.textSecondary,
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
                    contentDescription = "下一台",
                    tint = glass.textPrimary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NowPlayingModalSheet(
    state: RadioUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRandom: () -> Unit,
    onSelectStation: (RadioStation) -> Unit,
    onSeekTrack: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onBoostDbChange: (Int) -> Unit,
    onOpenDetail: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val station = state.currentStation
    val activeTrack = if (state.sourceMode.isTrackMode) state.currentTrack else null
    val isTrack = activeTrack != null
    val isLocalTrack = activeTrack?.source == TrackSource.LOCAL
    val isFav = station != null && station.id in state.favorites

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.sheetFill,
        contentColor = glass.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .then(
                        if (isTrack) Modifier.size(164.dp)
                        else Modifier.width(228.dp).height(171.dp)
                    )
                    .clip(RoundedCornerShape(28.dp)),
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

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = activeTrack?.title ?: (station?.name ?: "星海FM"),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = glass.textPrimary,
                maxLines = 2,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (activeTrack != null) {
                    val defaultSource = if (isLocalTrack) "本地曲库" else "远程 WebDAV 曲库"
                    "${activeTrack.artist.ifBlank { defaultSource }} · ${activeTrack.extension}"
                } else {
                    "${station?.frequency ?: ""} · ${station?.city ?: ""} · ${station?.codec ?: ""} ${station?.bitrate ?: 0}kbps"
                },
                fontSize = 13.sp,
                color = glass.textSecondary,
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LiveSpectrumBars(status = state.status, barCount = 12)
                Text(
                    text = when {
                        state.isReconnecting -> "${state.errorMessage} (${state.reconnectSecondsLeft}s)"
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
                    fontSize = 12.sp,
                    color = if (state.status == PlaybackStatus.ERROR) AccentCrimson else glass.textSecondary,
                )
            }

            if (isTrack && state.trackDurationMs > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                Slider(
                    value = state.trackPositionMs.toFloat(),
                    onValueChange = { onSeekTrack(it.toLong()) },
                    valueRange = 0f..state.trackDurationMs.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCrimson,
                        activeTrackColor = AccentCrimson,
                        inactiveTrackColor = glass.nestedControlBorder,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatDurationMs(state.trackPositionMs),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                    )
                    Text(
                        text = formatDurationMs(state.trackDurationMs),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = glass.textSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Playback Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onRandom) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "随机电台", tint = glass.textSecondary)
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一曲", modifier = Modifier.size(32.dp))
                }
                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = AccentCrimson,
                    modifier = Modifier.size(64.dp),
                    shadowElevation = 6.dp,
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
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一曲", modifier = Modifier.size(32.dp))
                }
                if (!isTrack && station != null) {
                    IconButton(onClick = { onToggleFavorite(station.id) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "收藏",
                            tint = if (isFav) AccentCrimson else glass.textSecondary,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            if (!isTrack) {
                Spacer(modifier = Modifier.height(14.dp))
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

            Spacer(modifier = Modifier.height(16.dp))

            // Volume Control
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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

            Spacer(modifier = Modifier.height(14.dp))

            // Native Media3 Audio DSP Equalizer + Boost
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Media3 原生音效引擎", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Sleep Timer + Schedule shortcut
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
                                text = state.sleepSecondsLeft?.let { "睡眠定时 · 剩余 ${formatDurationSeconds(it)}" } ?: "睡眠定时关闭",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!isTrack && station != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onOpenDetail()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = glass.textSecondary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("节目单", fontSize = 12.sp, color = glass.textSecondary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf<Int?>(null, 15, 30, 45, 60).forEach { mins ->
                            val selected = if (mins == null) {
                                state.sleepSecondsLeft == null
                            } else {
                                state.activeSleepMinutes == mins && state.sleepSecondsLeft != null
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onSetSleepTimer(mins) },
                                label = { Text(if (mins == null) "关闭" else "${mins}分钟", fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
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
) {
    val glass = LocalGlassPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = glass.sheetFill,
        contentColor = glass.textPrimary,
    ) {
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
            }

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsModalSheet(
    state: RadioUiState,
    onDismiss: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onBoostDbChange: (Int) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    onGlassOpacityChange: (Float) -> Unit,
    onRefreshCovers: () -> Unit,
    onClearCoverCache: () -> Unit,
    onAutoTrackCoversChange: (Boolean) -> Unit,
    onClearTrackCoverCache: () -> Unit,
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
                    text = "v1.1.1",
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
                }
            }

            // Sleep Timer
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = state.sleepSecondsLeft?.let { "睡眠定时 · 剩余 ${formatDurationSeconds(it)}" } ?: "睡眠定时关闭",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = glass.textPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf<Int?>(null, 15, 30, 45, 60).forEach { mins ->
                            val selected = if (mins == null) {
                                state.sleepSecondsLeft == null
                            } else {
                                state.activeSleepMinutes == mins && state.sleepSecondsLeft != null
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { onSetSleepTimer(mins) },
                                label = { Text(if (mins == null) "关闭" else "${mins}分钟", fontSize = 12.sp) },
                                colors = glassFilterChipColors(),
                                border = glassFilterChipBorder(selected),
                            )
                        }
                    }
                }
            }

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
