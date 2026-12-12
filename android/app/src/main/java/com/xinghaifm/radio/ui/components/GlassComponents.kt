package com.xinghaifm.radio.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinghaifm.radio.data.resolveCoverLocation
import com.xinghaifm.radio.data.stationCoverKey
import com.xinghaifm.radio.model.PlaybackStatus
import com.xinghaifm.radio.model.RadioStation
import com.xinghaifm.radio.ui.theme.AccentCrimson
import com.xinghaifm.radio.ui.theme.LocalGlassPalette
import kotlin.math.abs

val LocalCachedCovers = staticCompositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

/**
 * Layer 1 outer frosted glass container with alpha-controlled fill,
 * vertical specular refraction sheen, and bevelled luminous rim border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    cornerRadius: Dp = 24.dp,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                glass.cardActiveBorder,
                glass.cardActiveBorder.copy(alpha = 0.35f),
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                glass.cardBorderTop,
                glass.cardBorderBottom,
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (active) glass.cardActiveFill else glass.cardFill)
            .background(
                Brush.verticalGradient(
                    colors = listOf(glass.cardSheenTop, glass.cardSheenBottom)
                )
            )
            .border(
                width = if (active) 1.1.dp else 0.9.dp,
                brush = borderBrush,
                shape = shape,
            ),
    ) {
        content()
    }
}

/**
 * Layer 2 translucent glass container:
 * - nested (default): cool recessed mist inside Layer 1 GlassCard / Sheet (no white-on-white boxes)
 * - standalone: frosted glass surface sitting directly on the screen backdrop (e.g. search bar)
 */
@Composable
fun GlassInsetPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    standalone: Boolean = false,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val fill = if (standalone) glass.controlFill else glass.insetFill
    val border = if (standalone) glass.controlBorder else glass.insetBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(width = 0.85.dp, color = border, shape = shape),
    ) {
        content()
    }
}

/**
 * Layer 3 elevated floating glass dock (used for top header, mini-player, bottom nav).
 */
@Composable
fun GlassDockSurface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    @Suppress("UNUSED_PARAMETER") shadowElevation: Dp = 0.dp,
    borderWidth: Dp = 0.9.dp,
    borderBrush: Brush? = null,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val resolvedBorder = borderBrush ?: Brush.verticalGradient(
        listOf(
            glass.dockBorder,
            if (glass.isDark) glass.cardBorderBottom else Color(0xFF0F172A).copy(alpha = 0.16f),
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(glass.dockFill)
            .background(
                Brush.verticalGradient(
                    listOf(glass.dockSheenTop, Color.Transparent)
                )
            )
            .border(
                width = borderWidth,
                brush = resolvedBorder,
                shape = shape,
            ),
    ) {
        content()
    }
}

@Composable
fun StationArtworkTile(
    station: RadioStation,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val covers = LocalCachedCovers.current
    val location = resolveCoverLocation(station)
    val cachedBitmap = covers[stationCoverKey(station.id)] ?: covers[location.key]

    Box(
        modifier = modifier.background(Color(0xFF2B3242)),
        contentAlignment = Alignment.Center,
    ) {
        if (cachedBitmap != null) {
            Image(
                bitmap = cachedBitmap,
                contentDescription = "${station.city} · ${station.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(id = location.fallbackRes),
                contentDescription = "${station.city} · ${station.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!compact) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.28f),
                            )
                        )
                    )
            )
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
                    .background(if (isLive) AccentCrimson else glass.textSecondary.copy(alpha = 0.58f))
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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(sorted.take(24), key = { it.id }) { station ->
            val selected = station.id == activeStation?.id
            val itemShape = RoundedCornerShape(12.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(itemShape)
                    .then(
                        if (selected) {
                            Modifier
                                .background(AccentCrimson.copy(alpha = 0.14f))
                                .border(
                                    width = 0.9.dp,
                                    color = AccentCrimson.copy(alpha = 0.50f),
                                    shape = itemShape,
                                )
                        } else {
                            Modifier
                        }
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
    onDeleteClick: (() -> Unit)? = null,
) {
    val glass = LocalGlassPalette.current
    val isLive = isCurrent && status == PlaybackStatus.PLAYING
    val isBuffering = isCurrent && status == PlaybackStatus.CONNECTING

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) AccentCrimson.copy(alpha = 0.11f) else Color.Transparent)
            .clickable(onClick = onPlayClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    width = if (isCurrent) 1.5.dp else 0.9.dp,
                    color = if (isCurrent) AccentCrimson else glass.nestedControlBorder,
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
                    color = glass.textPrimary.copy(alpha = 0.92f),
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

        if (station.isCustom && onDeleteClick != null) {
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除自定义电台",
                    tint = AccentCrimson,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
