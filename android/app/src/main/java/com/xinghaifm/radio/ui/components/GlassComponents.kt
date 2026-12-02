package com.xinghaifm.radio.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.model.RegionCode
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import kotlin.math.abs

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    cornerRadius: Dp = 24.dp,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = if (active) glass.cardActiveFill else glass.cardFill,
        border = BorderStroke(
            width = if (active) 1.2.dp else 1.dp,
            color = if (active) glass.cardActiveBorder else glass.cardBorder
        ),
        shadowElevation = if (glass.isDark) 8.dp else 4.dp,
        content = content,
    )
}

@Composable
fun StationArtworkTile(
    station: RadioStation,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val gradientColors = when (station.region) {
        RegionCode.MAINLAND -> listOf(Color(0xFF9F1239), Color(0xFFE13B2B))
        RegionCode.HONGKONG -> listOf(Color(0xFF1E3A8A), Color(0xFF4F46E5))
        RegionCode.TAIWAN -> listOf(Color(0xFF0F766E), Color(0xFF0284C7))
        RegionCode.MACAU -> listOf(Color(0xFF7C2D12), Color(0xFFD97706))
        RegionCode.SOUTHEAST_ASIA -> listOf(Color(0xFF047857), Color(0xFF0D9488))
        RegionCode.AMERICAS_OCEANIA -> listOf(Color(0xFF312E81), Color(0xFF6366F1))
        RegionCode.GLOBAL_NET -> listOf(Color(0xFF4C1D95), Color(0xFFDB2777))
        RegionCode.NEWS -> listOf(Color(0xFF1F2937), Color(0xFFDC2626))
        RegionCode.ALL -> listOf(Color(0xFF334155), Color(0xFF1E293B))
    }

    Box(
        modifier = modifier
            .background(Brush.linearGradient(gradientColors)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(4.dp),
        ) {
            Text(
                text = station.frequency.replace("FM ", "").replace("AM ", ""),
                color = Color.White,
                fontSize = if (compact) 12.sp else 17.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
            if (!compact) {
                Text(
                    text = station.city.substringBefore("·").trim(),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun LiveSpectrumBars(
    status: PlaybackStatus,
    barCount: Int = 8,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val isLive = status == PlaybackStatus.PLAYING
    val transition = rememberInfiniteTransition(label = "spectrum")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 780, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "phase",
    )

    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 0 until barCount) {
            val weight = ((i * 37) % 10) / 10f
            val ratio = if (isLive) {
                0.28f + 0.72f * abs(((phase + weight) % 1f) * 2f - 1f)
            } else {
                0.22f
            }
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((16 * ratio).dp.coerceAtLeast(3.dp))
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isLive) AccentCrimson else glass.textSecondary.copy(alpha = 0.4f))
            )
        }
    }
}

@Composable
fun FmDialScaleRow(
    stations: List<RadioStation>,
    activeStation: RadioStation?,
    onSelectStation: (RadioStation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassPalette.current
    val sorted = stations.sortedBy { it.frequencyNum }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sorted.take(24), key = { it.id }) { station ->
            val selected = station.id == activeStation?.id
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (selected) AccentCrimson.copy(alpha = 0.14f)
                        else glass.controlFill
                    )
                    .border(
                        width = 1.dp,
                        color = if (selected) AccentCrimson.copy(alpha = 0.65f) else glass.controlBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectStation(station) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(
                    text = station.frequency,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) AccentCrimson else glass.textPrimary,
                )
                Text(
                    text = station.city.substringBefore("·").substringBefore("/").trim(),
                    fontSize = 10.sp,
                    color = glass.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun StationRowItem(
    station: RadioStation,
    isCurrent: Boolean,
    status: PlaybackStatus,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onDetailClick: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val isLive = isCurrent && status == PlaybackStatus.PLAYING
    val isBuffering = isCurrent && status == PlaybackStatus.CONNECTING

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) AccentCrimson.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onPlayClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = if (isCurrent) 1.5.dp else 1.dp,
                    color = if (isCurrent) AccentCrimson else glass.cardBorder,
                    shape = RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center,
        ) {
            StationArtworkTile(station = station, compact = true, modifier = Modifier.matchParentSize())
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        isBuffering -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = AccentCrimson,
                            strokeWidth = 2.dp,
                        )
                        isLive -> Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "暂停",
                            tint = AccentCrimson,
                            modifier = Modifier.size(20.dp),
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = station.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) AccentCrimson else glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = station.frequency,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = glass.textPrimary.copy(alpha = 0.85f),
                )
                Text(
                    text = " · ${station.city} · ${station.genre.label}",
                    fontSize = 11.sp,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onDetailClick) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = "节目单",
                tint = glass.textSecondary,
                modifier = Modifier.size(19.dp),
            )
        }

        IconButton(onClick = onFavoriteClick) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "取消收藏" else "收藏",
                tint = if (isFavorite) AccentCrimson else glass.textSecondary,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}
