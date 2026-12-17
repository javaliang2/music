package com.xinghaifm.radio.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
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
 * Shared real-time backdrop recorder for floating Liquid Glass docks (Android 12+ RenderEffect / Android 13+ AGSL).
 */
class LiquidBackdropState(
    val layer: GraphicsLayer,
) {
    var rootOriginInWindow by mutableStateOf(Offset.Zero)
    var scrollRevision by mutableIntStateOf(0)

    fun notifyBackdropDirty() {
        scrollRevision++
    }
}

val LocalLiquidBackdrop = staticCompositionLocalOf<LiquidBackdropState?> { null }

private const val LIQUID_GLASS_AGSL_SOURCE = """
uniform shader content;
uniform float2 resolution;
uniform float cornerRadius;
uniform float refractionStrength;
uniform float dispersionStrength;
uniform float isDark;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = resolution * 0.5;
    float minHalf = max(1.0, min(halfSize.x, halfSize.y));
    float r = clamp(cornerRadius, 1.0, minHalf);
    float2 p = fragCoord - halfSize;

    float d = sdRoundedBox(p, halfSize, r);
    float edgeDist = max(0.0, -d);

    float2 gx = float2(1.5, 0.0);
    float2 gy = float2(0.0, 1.5);
    float dx = sdRoundedBox(p + gx, halfSize, r) - sdRoundedBox(p - gx, halfSize, r);
    float dy = sdRoundedBox(p + gy, halfSize, r) - sdRoundedBox(p - gy, halfSize, r);
    float2 grad = float2(dx, dy);
    float gradLen = length(grad);
    float2 normal = gradLen > 0.0001 ? grad / gradLen : float2(0.0, 0.0);

    float bevelWidth = clamp(minHalf * 0.62, 14.0, 44.0);
    float rimFactor = 1.0 - smoothstep(0.0, bevelWidth, edgeDist);
    float curve = rimFactor * rimFactor;

    float2 maxCoord = max(resolution - float2(1.0, 1.0), float2(1.0, 1.0));
    float2 uvR = clamp(fragCoord - normal * (curve * (refractionStrength + dispersionStrength)), float2(0.0, 0.0), maxCoord);
    float2 uvG = clamp(fragCoord - normal * (curve * refractionStrength), float2(0.0, 0.0), maxCoord);
    float2 uvB = clamp(fragCoord - normal * (curve * max(0.0, refractionStrength - dispersionStrength)), float2(0.0, 0.0), maxCoord);

    half4 centerCol = content.eval(uvG);
    half rCh = content.eval(uvR).r;
    half bCh = content.eval(uvB).b;
    half4 refracted = half4(rCh, centerCol.g, bCh, centerCol.a);

    float2 lightDir = normalize(float2(-0.48, -0.88));
    float dirFactor = clamp(dot(normal, lightDir) * 0.5 + 0.5, 0.0, 1.0);
    float bottomBounce = max(0.0, -dot(normal, lightDir)) * 0.35;
    float rimMask = 1.0 - smoothstep(0.0, 4.5, edgeDist);
    float innerGlow = 1.0 - smoothstep(0.0, bevelWidth * 0.65, edgeDist);

    float highlightStrength = mix(0.24, 0.14, isDark);
    float c = rimMask * (0.28 + 0.72 * dirFactor + bottomBounce) * highlightStrength
            + innerGlow * 0.06 * dirFactor;
    half hc = half(c);
    half hb = half(c * 1.04);
    half3 lit = refracted.rgb + half3(hc, hc, hb) * refracted.a;
    return half4(clamp(lit, half3(0.0, 0.0, 0.0), half3(1.0, 1.0, 1.0)), refracted.a);
}
"""

@RequiresApi(Build.VERSION_CODES.S)
private fun createBlurOnlyEffect(blurRadiusPx: Float): AndroidRenderEffect {
    val safeBlur = blurRadiusPx.coerceIn(1f, 80f)
    return AndroidRenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.CLAMP)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidShaderChainEffect(
    blurEffect: AndroidRenderEffect,
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    refractionPx: Float,
    dispersionPx: Float,
    isDark: Boolean,
): AndroidRenderEffect {
    val shader = RuntimeShader(LIQUID_GLASS_AGSL_SOURCE).apply {
        setFloatUniform("resolution", widthPx, heightPx)
        setFloatUniform("cornerRadius", cornerRadiusPx)
        setFloatUniform("refractionStrength", refractionPx)
        setFloatUniform("dispersionStrength", dispersionPx)
        setFloatUniform("isDark", if (isDark) 1f else 0f)
    }
    val shaderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
    return AndroidRenderEffect.createChainEffect(shaderEffect, blurEffect)
}

private fun buildLiquidGlassComposeRenderEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    blurRadiusPx: Float,
    refractionPx: Float,
    dispersionPx: Float,
    isDark: Boolean,
): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val blurEffect = createBlurOnlyEffect(blurRadiusPx)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && widthPx >= 4f && heightPx >= 4f) {
        val chained = runCatching {
            createLiquidShaderChainEffect(
                blurEffect = blurEffect,
                widthPx = widthPx,
                heightPx = heightPx,
                cornerRadiusPx = cornerRadiusPx,
                refractionPx = refractionPx,
                dispersionPx = dispersionPx,
                isDark = isDark,
            )
        }.getOrElse { blurEffect }
        return chained.asComposeRenderEffect()
    }
    return blurEffect.asComposeRenderEffect()
}

/**
 * Samples the live scrolling backdrop behind a floating panel and applies real-time blur (API 31+)
 * plus curved Liquid Glass AGSL refraction & specular rim lighting (API 33+).
 */
@Composable
fun LiquidGlassBackdropLayer(
    shape: Shape,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 26.dp,
    refraction: Dp = 6.dp,
) {
    val backdrop = LocalLiquidBackdrop.current ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val glass = LocalGlassPalette.current
    val density = LocalDensity.current

    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var panelOriginInWindow by remember { mutableStateOf(Offset.Zero) }

    val blurRadiusPx = with(density) { blurRadius.toPx() }
    val cornerRadiusPx = with(density) { cornerRadius.toPx() }
    val refractionPx = with(density) { refraction.toPx() }
    val dispersionPx = with(density) { 1.1.dp.toPx() }

    val effect = remember(
        panelSize.width,
        panelSize.height,
        cornerRadiusPx,
        blurRadiusPx,
        refractionPx,
        dispersionPx,
        glass.isDark,
    ) {
        buildLiquidGlassComposeRenderEffect(
            widthPx = panelSize.width.toFloat(),
            heightPx = panelSize.height.toFloat(),
            cornerRadiusPx = cornerRadiusPx,
            blurRadiusPx = blurRadiusPx,
            refractionPx = refractionPx,
            dispersionPx = dispersionPx,
            isDark = glass.isDark,
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .onSizeChanged { panelSize = it }
            .onGloballyPositioned { coords ->
                panelOriginInWindow = coords.positionInWindow()
            }
            .graphicsLayer {
                clip = true
                this.shape = shape
                renderEffect = effect
            }
            .drawBehind {
                @Suppress("UNUSED_VARIABLE")
                val rev = backdrop.scrollRevision
                val offset = panelOriginInWindow - backdrop.rootOriginInWindow
                translate(left = -offset.x, top = -offset.y) {
                    drawLayer(backdrop.layer)
                }
            },
    )
}

/**
 * Layer 1 outer liquid glass container with translucent fill,
 * vertical specular sheen, and diagonal luminous rim border.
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
        Brush.linearGradient(
            listOf(
                glass.cardBorderTop,
                glass.cardActiveBorder,
                glass.cardActiveBorder.copy(alpha = 0.45f),
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                glass.cardBorderTop,
                glass.dockRimRefraction.copy(alpha = if (glass.isDark) 0.20f else 0.34f),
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
                    colors = listOf(glass.cardSheenTop, Color.Transparent, glass.cardSheenBottom)
                )
            )
            .border(
                width = if (active) 1.15.dp else 0.95.dp,
                brush = borderBrush,
                shape = shape,
            ),
    ) {
        content()
    }
}

/**
 * Lazy-friendly grouped card slice so large station lists inside a LazyColumn
 * render on demand while preserving a continuous Layer 1 GlassCard container.
 */
@Composable
fun GlassGroupedRowSurface(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    content: @Composable () -> Unit,
) {
    if (isFirst && isLast) {
        GlassCard(cornerRadius = cornerRadius, modifier = modifier) {
            content()
        }
        return
    }

    val glass = LocalGlassPalette.current
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerRadius.toPx() }
    val strokePx = with(density) { 0.95.dp.toPx() }
    val shape = when {
        isFirst -> RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
        isLast -> RoundedCornerShape(bottomStart = cornerRadius, bottomEnd = cornerRadius)
        else -> RectangleShape
    }
    val topColor = glass.cardBorderTop
    val midColor = glass.dockRimRefraction.copy(alpha = if (glass.isDark) 0.20f else 0.34f)
    val bottomColor = glass.cardBorderBottom

    Column(
        modifier = modifier
            .clip(shape)
            .background(glass.cardFill)
            .then(
                when {
                    isFirst -> Modifier.background(
                        Brush.verticalGradient(listOf(glass.cardSheenTop, Color.Transparent))
                    )
                    isLast -> Modifier.background(
                        Brush.verticalGradient(listOf(Color.Transparent, glass.cardSheenBottom))
                    )
                    else -> Modifier
                }
            )
            .drawBehind {
                val half = strokePx / 2f
                val w = size.width
                val h = size.height
                if (w <= strokePx || h <= strokePx) return@drawBehind
                val r = minOf(cornerPx, w / 2f, h - half).coerceAtLeast(0f)
                when {
                    isFirst -> {
                        val path = Path().apply {
                            moveTo(half, h)
                            lineTo(half, half + r)
                            if (r > 0f) {
                                arcTo(
                                    rect = Rect(half, half, half + 2f * r, half + 2f * r),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                            }
                            lineTo(w - half - r, half)
                            if (r > 0f) {
                                arcTo(
                                    rect = Rect(w - half - 2f * r, half, w - half, half + 2f * r),
                                    startAngleDegrees = 270f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                            }
                            lineTo(w - half, h)
                        }
                        drawPath(
                            path = path,
                            brush = Brush.verticalGradient(listOf(topColor, midColor)),
                            style = Stroke(width = strokePx),
                        )
                    }
                    isLast -> {
                        val path = Path().apply {
                            moveTo(half, 0f)
                            lineTo(half, h - half - r)
                            if (r > 0f) {
                                arcTo(
                                    rect = Rect(half, h - half - 2f * r, half + 2f * r, h - half),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = -90f,
                                    forceMoveTo = false,
                                )
                            }
                            lineTo(w - half - r, h - half)
                            if (r > 0f) {
                                arcTo(
                                    rect = Rect(w - half - 2f * r, h - half - 2f * r, w - half, h - half),
                                    startAngleDegrees = 90f,
                                    sweepAngleDegrees = -90f,
                                    forceMoveTo = false,
                                )
                            }
                            lineTo(w - half, 0f)
                        }
                        drawPath(
                            path = path,
                            brush = Brush.verticalGradient(listOf(midColor, bottomColor)),
                            style = Stroke(width = strokePx),
                        )
                    }
                    else -> {
                        drawLine(
                            color = midColor,
                            start = Offset(half, 0f),
                            end = Offset(half, h),
                            strokeWidth = strokePx,
                        )
                        drawLine(
                            color = midColor,
                            start = Offset(w - half, 0f),
                            end = Offset(w - half, h),
                            strokeWidth = strokePx,
                        )
                    }
                }
            },
    ) {
        content()
        if (!isLast) {
            HorizontalDivider(color = glass.divider)
        }
    }
}

/**
 * Layer 2 translucent glass container:
 * - nested (default): cool recessed mist inside Layer 1 GlassCard / Sheet
 * - standalone: frosted glass surface sitting directly on the screen backdrop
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
            .border(width = 0.9.dp, color = border, shape = shape),
    ) {
        content()
    }
}

/**
 * Layer 3 floating real-time Liquid Glass dock (used for mini-player & floating bottom nav):
 * captures live scrolling pixels behind itself (API 31+ blur, API 33+ AGSL refraction & chromatic rim)
 * and renders crisp foreground controls on top.
 */
@Composable
fun GlassDockSurface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    cornerRadius: Dp = 24.dp,
    @Suppress("UNUSED_PARAMETER") shadowElevation: Dp = 0.dp,
    borderWidth: Dp = 1.05.dp,
    borderBrush: Brush? = null,
    refraction: Dp = 6.5.dp,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val resolvedBorder = borderBrush ?: Brush.linearGradient(
        listOf(
            glass.dockBorder,
            glass.dockRimRefraction,
            if (glass.isDark) glass.cardBorderBottom else Color(0xFF0F172A).copy(alpha = 0.14f),
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .border(
                width = borderWidth,
                brush = resolvedBorder,
                shape = shape,
            ),
    ) {
        LiquidGlassBackdropLayer(
            shape = shape,
            cornerRadius = cornerRadius,
            blurRadius = 26.dp,
            refraction = refraction,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(glass.dockFill)
                .background(
                    Brush.verticalGradient(
                        listOf(glass.dockSheenTop, Color.Transparent)
                    )
                ),
        )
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
    val location = remember(station.id, station.artworkKey, station.city, station.genre, station.region) {
        resolveCoverLocation(station)
    }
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
