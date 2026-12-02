package com.xinghaifm.radio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinghaifm.radio.model.EqPreset
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.SourceMode
import com.xinghaifm.radio.ui.RadioUiState
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import java.util.Locale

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
    val track = state.currentTrack
    val isWebDav = state.sourceMode == SourceMode.WEBDAV && track != null

    val title = if (isWebDav) track!!.title else (station?.name ?: "星海调频")
    val subtitle = if (isWebDav) {
        "${track!!.artist.ifBlank { "个人曲库" }} · ${track.extension}"
    } else {
        "${station?.frequency ?: "FM"} · ${station?.currentProgram ?: "华语音乐广播"}"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenNowPlaying),
        shape = RoundedCornerShape(22.dp),
        color = glass.dockFill,
        border = BorderStroke(1.dp, glass.dockBorder),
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
                if (isWebDav) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(AccentCrimson.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = AccentCrimson,
                        )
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
    val track = state.currentTrack
    val isWebDav = state.sourceMode == SourceMode.WEBDAV && track != null
    val isFav = station != null && station.id in state.favorites

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (glass.isDark) Color(0xFF14171E) else Color(0xFFF7F8FB),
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
                    .size(164.dp)
                    .clip(RoundedCornerShape(32.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (isWebDav) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(AccentCrimson.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = AccentCrimson,
                            modifier = Modifier.size(64.dp),
                        )
                    }
                } else if (station != null) {
                    StationArtworkTile(station = station, compact = false, modifier = Modifier.matchParentSize())
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (isWebDav) track!!.title else (station?.name ?: "星海调频"),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = glass.textPrimary,
                maxLines = 2,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isWebDav) {
                    "${track!!.artist.ifBlank { "个人 WebDAV 曲库" }} · ${track.extension}"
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
                        state.status == PlaybackStatus.PLAYING && !isWebDav ->
                            "直播中 · 已收听 ${formatDurationSeconds(state.elapsedSeconds)}"
                        state.status == PlaybackStatus.CONNECTING -> "正在缓冲连接直播流…"
                        state.status == PlaybackStatus.ERROR -> state.errorMessage ?: "播放出错"
                        else -> if (isWebDav) "个人曲库待命" else (station?.currentProgram ?: "准备收听")
                    },
                    fontSize = 12.sp,
                    color = if (state.status == PlaybackStatus.ERROR) AccentCrimson else glass.textSecondary,
                )
            }

            if (isWebDav && state.trackDurationMs > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                Slider(
                    value = state.trackPositionMs.toFloat(),
                    onValueChange = { onSeekTrack(it.toLong()) },
                    valueRange = 0f..state.trackDurationMs.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCrimson,
                        activeTrackColor = AccentCrimson,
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
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一台", modifier = Modifier.size(32.dp))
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
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一台", modifier = Modifier.size(32.dp))
                }
                if (!isWebDav && station != null) {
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

            if (!isWebDav) {
                Spacer(modifier = Modifier.height(16.dp))
                FmDialScaleRow(
                    stations = state.stations,
                    activeStation = station,
                    onSelectStation = onSelectStation,
                )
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
                            FilterChip(
                                selected = state.eqPreset == preset,
                                onClick = { onEqPresetChange(preset) },
                                label = { Text(preset.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCrimson.copy(alpha = 0.18f),
                                    selectedLabelColor = AccentCrimson,
                                ),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 3, 6).forEach { db ->
                            FilterChip(
                                selected = state.boostDb == db,
                                onClick = { onBoostDbChange(db) },
                                label = { Text(if (db == 0) "标准响度" else "+${db}dB 增益", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCrimson.copy(alpha = 0.18f),
                                    selectedLabelColor = AccentCrimson,
                                ),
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
                        if (!isWebDav && station != null) {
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
                            val selected = (mins == null && state.sleepSecondsLeft == null)
                            FilterChip(
                                selected = selected,
                                onClick = { onSetSleepTimer(mins) },
                                label = { Text(if (mins == null) "关闭" else "${mins}分钟", fontSize = 12.sp) },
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
        containerColor = if (glass.isDark) Color(0xFF14171E) else Color(0xFFF7F8FB),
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
                    color = glass.controlFill,
                    border = BorderStroke(1.dp, glass.controlBorder),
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

private fun formatDurationSeconds(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatDurationMs(ms: Long): String = formatDurationSeconds((ms / 1000L).toInt().coerceAtLeast(0))
