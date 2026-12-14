package com.xinghaifm.radio.ui.theme

import android.os.Build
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
    val ecoGlass: Boolean,
    val supportsLiveBlur: Boolean,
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
    val dockRimRefraction: Color,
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

fun buildGlassPalette(isDark: Boolean, rawOpacity: Float, ecoGlass: Boolean = false): GlassPalette {
    val alpha = rawOpacity.coerceIn(0.35f, 0.95f)
    val liveBlur = !ecoGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return if (isDark) {
        val layer1Alpha = if (liveBlur) {
            (alpha * 0.64f).coerceIn(0.32f, 0.72f)
        } else {
            (alpha * 0.78f).coerceIn(0.36f, 0.86f)
        }
        val insetAlpha = (0.36f + 0.22f * alpha).coerceIn(0.38f, 0.60f)
        val controlAlpha = (alpha * 0.68f).coerceIn(0.30f, 0.76f)
        val dockAlpha = if (liveBlur) {
            (0.36f + 0.30f * alpha).coerceIn(0.42f, 0.70f)
        } else {
            (0.76f + 0.18f * alpha).coerceIn(0.80f, 0.96f)
        }
        val sheetAlpha = if (liveBlur) {
            (0.62f + 0.24f * alpha).coerceIn(0.68f, 0.88f)
        } else {
            (alpha * 0.96f).coerceIn(0.78f, 0.96f)
        }
        GlassPalette(
            isDark = true,
            glassOpacity = alpha,
            ecoGlass = ecoGlass,
            supportsLiveBlur = liveBlur,
            background = Color(0xFF141A26),
            backgroundBottom = Color(0xFF0D111A),
            cardFill = Color(0xFF273144).copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFF472C38).copy(alpha = (layer1Alpha + 0.12f).coerceAtMost(0.84f)),
            cardSheenTop = Color.White.copy(alpha = (0.18f * alpha + 0.06f).coerceIn(0.10f, 0.24f)),
            cardSheenBottom = Color(0xFF0A0E16).copy(alpha = 0.22f),
            cardBorderTop = Color.White.copy(alpha = (0.34f * alpha + 0.16f).coerceIn(0.24f, 0.50f)),
            cardBorderBottom = Color.White.copy(alpha = 0.14f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.86f),
            insetFill = Color(0xFF101520).copy(alpha = insetAlpha),
            insetBorder = Color.White.copy(alpha = 0.19f),
            controlFill = Color(0xFF2D374B).copy(alpha = controlAlpha),
            controlBorder = Color.White.copy(alpha = 0.28f),
            nestedControlFill = Color(0xFF161C28).copy(alpha = (0.34f + 0.20f * alpha).coerceIn(0.36f, 0.54f)),
            nestedControlBorder = Color.White.copy(alpha = 0.22f),
            dockFill = Color(0xFF1B2334).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.22f),
            dockBorder = Color.White.copy(alpha = 0.38f),
            dockRimRefraction = Color(0xFF60A5FA).copy(alpha = 0.28f),
            sheetFill = Color(0xFF192030).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFD0D8E6),
            divider = Color.White.copy(alpha = 0.16f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.30f),
            ambientGlowSide = Color(0xFF60A5FA).copy(alpha = 0.26f),
            ambientGlowBottom = Color(0xFFA855F7).copy(alpha = 0.20f),
        )
    } else {
        val layer1Alpha = if (liveBlur) {
            (alpha * 0.72f).coerceIn(0.40f, 0.78f)
        } else {
            (alpha * 0.84f).coerceIn(0.46f, 0.90f)
        }
        val controlAlpha = (alpha * 0.76f).coerceIn(0.38f, 0.84f)
        val dockAlpha = if (liveBlur) {
            (0.42f + 0.30f * alpha).coerceIn(0.48f, 0.74f)
        } else {
            (0.88f + 0.08f * alpha).coerceIn(0.90f, 0.96f)
        }
        val sheetAlpha = if (liveBlur) {
            (0.66f + 0.22f * alpha).coerceIn(0.72f, 0.90f)
        } else {
            (alpha * 0.97f).coerceIn(0.82f, 0.97f)
        }
        GlassPalette(
            isDark = false,
            glassOpacity = alpha,
            ecoGlass = ecoGlass,
            supportsLiveBlur = liveBlur,
            background = Color(0xFFD6E0F2),
            backgroundBottom = Color(0xFFE6ECF7),
            cardFill = Color(0xFFFCFDFF).copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFFFFEFEA).copy(alpha = (layer1Alpha + 0.08f).coerceAtMost(0.88f)),
            cardSheenTop = Color.White.copy(alpha = (0.42f * alpha + 0.14f).coerceIn(0.24f, 0.56f)),
            cardSheenBottom = Color(0xFFD9E3F5).copy(alpha = 0.16f),
            cardBorderTop = Color.White.copy(alpha = (0.76f * alpha + 0.20f).coerceIn(0.62f, 0.98f)),
            cardBorderBottom = Color(0xFF0F172A).copy(alpha = 0.12f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.68f),
            insetFill = Color(0xFF0F172A).copy(alpha = (0.050f + 0.030f * alpha).coerceIn(0.055f, 0.085f)),
            insetBorder = Color(0xFF0F172A).copy(alpha = 0.12f),
            controlFill = Color(0xFFF9FBFF).copy(alpha = controlAlpha),
            controlBorder = Color.White.copy(alpha = 0.84f),
            nestedControlFill = Color(0xFF0F172A).copy(alpha = (0.055f + 0.032f * alpha).coerceIn(0.062f, 0.098f)),
            nestedControlBorder = Color(0xFF0F172A).copy(alpha = 0.14f),
            dockFill = Color(0xFFF5F8FF).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.68f),
            dockBorder = Color.White.copy(alpha = 0.92f),
            dockRimRefraction = Color(0xFF93C5FD).copy(alpha = 0.44f),
            sheetFill = Color(0xFFEDF2FA).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFF101319),
            textSecondary = Color(0xFF3A4250),
            divider = Color(0xFF0F172A).copy(alpha = 0.12f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.24f),
            ambientGlowSide = Color(0xFF3B82F6).copy(alpha = 0.24f),
            ambientGlowBottom = Color(0xFFF59E0B).copy(alpha = 0.18f),
        )
    }
}

private val DefaultLightGlass = buildGlassPalette(isDark = false, rawOpacity = 0.72f)

val LocalGlassPalette = staticCompositionLocalOf { DefaultLightGlass }

@Composable
fun XinghaiTheme(
    preference: ThemePreference,
    glassOpacity: Float = 0.72f,
    ecoGlass: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (preference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val palette = buildGlassPalette(isDark = useDark, rawOpacity = glassOpacity, ecoGlass = ecoGlass)
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = AccentCrimson,
            onPrimary = Color(0xFFF8FAFC),
            background = palette.background,
            surface = Color(0xFF232B3A),
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFF2E3749),
            onSurfaceVariant = palette.textSecondary,
            outline = palette.nestedControlBorder,
            outlineVariant = palette.divider,
        )
    } else {
        lightColorScheme(
            primary = AccentCrimsonDark,
            onPrimary = Color.White,
            background = palette.background,
            surface = Color(0xFFF8FAFE),
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            surfaceVariant = Color(0xFFDCE2EE),
            onSurfaceVariant = palette.textSecondary,
            outline = palette.nestedControlBorder,
            outlineVariant = palette.divider,
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
