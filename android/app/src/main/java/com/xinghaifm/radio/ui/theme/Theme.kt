package com.xinghaifm.radio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.xinghaifm.radio.model.ThemePreference

val AccentCrimson = Color(0xFFE13B2B)
val AccentCrimsonDark = Color(0xFFC52F20)

data class GlassPalette(
    val isDark: Boolean,
    val glassOpacity: Float,
    val background: Color,
    val backgroundBottom: Color,
    // Layer 1: Primary glass cards
    val cardFill: Color,
    val cardActiveFill: Color,
    val cardSheenTop: Color,
    val cardSheenBottom: Color,
    val cardBorderTop: Color,
    val cardBorderBottom: Color,
    val cardActiveBorder: Color,
    // Layer 2: Nested inner glass layer (recessed inside Layer 1 GlassCard / Sheet)
    val insetFill: Color,
    val insetBorder: Color,
    // Layer 3a: Floating glass pills/buttons directly over screen canvas
    val controlFill: Color,
    val controlBorder: Color,
    // Layer 3b: Nested controls inside GlassCard / Sheet (avoids white-on-white boxes in light mode)
    val nestedControlFill: Color,
    val nestedControlBorder: Color,
    // Layer 4: Floating top bar, mini-player & bottom dock
    val dockFill: Color,
    val dockSheenTop: Color,
    val dockBorder: Color,
    // Layer 5: Modal bottom sheets
    val sheetFill: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val ambientGlowTop: Color,
    val ambientGlowSide: Color,
    val ambientGlowBottom: Color,
) {
    // Convenience alias kept compatible with existing call sites
    val cardBorder: Color get() = cardBorderTop
}

fun buildGlassPalette(isDark: Boolean, rawOpacity: Float): GlassPalette {
    val alpha = rawOpacity.coerceIn(0.35f, 0.95f)
    return if (isDark) {
        val layer1Alpha = (alpha * 0.68f).coerceIn(0.24f, 0.78f)
        val layer2Alpha = (alpha * 0.42f).coerceIn(0.16f, 0.56f)
        val controlAlpha = (alpha * 0.54f).coerceIn(0.20f, 0.68f)
        val dockAlpha = (alpha * 0.88f).coerceIn(0.46f, 0.92f)
        val sheetAlpha = (alpha * 0.96f).coerceIn(0.68f, 0.96f)
        GlassPalette(
            isDark = true,
            glassOpacity = alpha,
            background = Color(0xFF1E2430),
            backgroundBottom = Color(0xFF141822),
            cardFill = Color(0xFF333C4F).copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFF4B3842).copy(alpha = (layer1Alpha + 0.12f).coerceAtMost(0.88f)),
            cardSheenTop = Color.White.copy(alpha = (0.14f * alpha + 0.04f).coerceIn(0.06f, 0.18f)),
            cardSheenBottom = Color(0xFF10141D).copy(alpha = 0.18f),
            cardBorderTop = Color.White.copy(alpha = (0.28f * alpha + 0.10f).coerceIn(0.16f, 0.42f)),
            cardBorderBottom = Color.White.copy(alpha = 0.08f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.72f),
            insetFill = Color(0xFF4B566F).copy(alpha = layer2Alpha),
            insetBorder = Color.White.copy(alpha = 0.14f),
            controlFill = Color(0xFF424C63).copy(alpha = controlAlpha),
            controlBorder = Color.White.copy(alpha = 0.20f),
            nestedControlFill = Color.White.copy(alpha = (0.08f * alpha + 0.04f).coerceIn(0.06f, 0.12f)),
            nestedControlBorder = Color.White.copy(alpha = 0.14f),
            dockFill = Color(0xFF283040).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.11f),
            dockBorder = Color.White.copy(alpha = 0.24f),
            sheetFill = Color(0xFF262D3B).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFFF7F8FC),
            textSecondary = Color(0xFFC5CDDC),
            divider = Color.White.copy(alpha = 0.10f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.24f),
            ambientGlowSide = Color(0xFF60A5FA).copy(alpha = 0.18f),
            ambientGlowBottom = Color(0xFFA855F7).copy(alpha = 0.12f),
        )
    } else {
        val layer1Alpha = (alpha * 0.80f).coerceIn(0.36f, 0.88f)
        val controlAlpha = (alpha * 0.74f).coerceIn(0.32f, 0.84f)
        val dockAlpha = (alpha * 0.90f).coerceIn(0.52f, 0.93f)
        val sheetAlpha = (alpha * 0.97f).coerceIn(0.76f, 0.97f)
        GlassPalette(
            isDark = false,
            glassOpacity = alpha,
            background = Color(0xFFE3E9F4),
            backgroundBottom = Color(0xFFEDF1F8),
            cardFill = Color.White.copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFFFFF7F6).copy(alpha = (layer1Alpha + 0.08f).coerceAtMost(0.94f)),
            cardSheenTop = Color.White.copy(alpha = (0.34f * alpha + 0.10f).coerceIn(0.18f, 0.44f)),
            cardSheenBottom = Color(0xFFE5ECF6).copy(alpha = 0.14f),
            cardBorderTop = Color.White.copy(alpha = (0.65f * alpha + 0.20f).coerceIn(0.45f, 0.90f)),
            cardBorderBottom = Color(0xFF0F172A).copy(alpha = 0.07f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.48f),
            // Recessed cool slate mist inside light cards instead of stark white-on-white boxes
            insetFill = Color(0xFF0F172A).copy(alpha = (0.028f + 0.022f * alpha).coerceIn(0.032f, 0.052f)),
            insetBorder = Color(0xFF0F172A).copy(alpha = 0.055f),
            controlFill = Color.White.copy(alpha = controlAlpha),
            controlBorder = Color(0xFF0F172A).copy(alpha = 0.08f),
            nestedControlFill = Color(0xFF0F172A).copy(alpha = (0.035f + 0.025f * alpha).coerceIn(0.038f, 0.062f)),
            nestedControlBorder = Color(0xFF0F172A).copy(alpha = 0.07f),
            dockFill = Color(0xFFFAFBFD).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.45f),
            dockBorder = Color.White.copy(alpha = 0.85f),
            sheetFill = Color(0xFFF6F8FC).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFF16181D),
            textSecondary = Color(0xFF545B68),
            divider = Color(0xFF0F172A).copy(alpha = 0.07f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.17f),
            ambientGlowSide = Color(0xFF60A5FA).copy(alpha = 0.20f),
            ambientGlowBottom = Color(0xFFF59E0B).copy(alpha = 0.12f),
        )
    }
}

private val DefaultLightGlass = buildGlassPalette(isDark = false, rawOpacity = 0.72f)

val LocalGlassPalette = staticCompositionLocalOf { DefaultLightGlass }

@Composable
fun XinghaiTheme(
    preference: ThemePreference,
    glassOpacity: Float = 0.72f,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (preference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val palette = buildGlassPalette(isDark = useDark, rawOpacity = glassOpacity)
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = AccentCrimson,
            onPrimary = Color(0xFFF7F8FC),
            background = palette.background,
            surface = Color(0xFF283040),
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFF394254),
            onSurfaceVariant = palette.textSecondary,
        )
    } else {
        lightColorScheme(
            primary = AccentCrimson,
            onPrimary = Color.White,
            background = palette.background,
            surface = Color.White,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFFE9ECF2),
            onSurfaceVariant = palette.textSecondary,
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
