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
        val layer1Alpha = (alpha * 0.78f).coerceIn(0.36f, 0.86f)
        val insetAlpha = (0.40f + 0.22f * alpha).coerceIn(0.42f, 0.64f)
        val controlAlpha = (alpha * 0.72f).coerceIn(0.32f, 0.80f)
        val dockAlpha = (0.76f + 0.18f * alpha).coerceIn(0.80f, 0.96f)
        val sheetAlpha = (alpha * 0.96f).coerceIn(0.74f, 0.96f)
        GlassPalette(
            isDark = true,
            glassOpacity = alpha,
            background = Color(0xFF191F2B),
            backgroundBottom = Color(0xFF11151E),
            cardFill = Color(0xFF283142).copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFF422C36).copy(alpha = (layer1Alpha + 0.12f).coerceAtMost(0.90f)),
            cardSheenTop = Color.White.copy(alpha = (0.14f * alpha + 0.04f).coerceIn(0.06f, 0.18f)),
            cardSheenBottom = Color(0xFF0B0F17).copy(alpha = 0.24f),
            cardBorderTop = Color.White.copy(alpha = (0.30f * alpha + 0.12f).coerceIn(0.18f, 0.44f)),
            cardBorderBottom = Color.White.copy(alpha = 0.12f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.84f),
            insetFill = Color(0xFF131823).copy(alpha = insetAlpha),
            insetBorder = Color.White.copy(alpha = 0.18f),
            controlFill = Color(0xFF2D3648).copy(alpha = controlAlpha),
            controlBorder = Color.White.copy(alpha = 0.24f),
            nestedControlFill = Color(0xFF171D29).copy(alpha = (0.36f + 0.20f * alpha).coerceIn(0.38f, 0.56f)),
            nestedControlBorder = Color.White.copy(alpha = 0.20f),
            dockFill = Color(0xFF1F2635).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.12f),
            dockBorder = Color.White.copy(alpha = 0.26f),
            sheetFill = Color(0xFF1D2331).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFD0D8E6),
            divider = Color.White.copy(alpha = 0.15f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.24f),
            ambientGlowSide = Color(0xFF60A5FA).copy(alpha = 0.18f),
            ambientGlowBottom = Color(0xFFA855F7).copy(alpha = 0.12f),
        )
    } else {
        val layer1Alpha = (alpha * 0.84f).coerceIn(0.42f, 0.90f)
        val controlAlpha = (alpha * 0.82f).coerceIn(0.38f, 0.88f)
        val dockAlpha = (0.91f + 0.07f * alpha).coerceIn(0.92f, 0.98f)
        val sheetAlpha = (alpha * 0.97f).coerceIn(0.80f, 0.97f)
        GlassPalette(
            isDark = false,
            glassOpacity = alpha,
            background = Color(0xFFD7DFEE),
            backgroundBottom = Color(0xFFE3E9F4),
            cardFill = Color(0xFFFCFDFF).copy(alpha = layer1Alpha),
            cardActiveFill = Color(0xFFFFEFEA).copy(alpha = (layer1Alpha + 0.08f).coerceAtMost(0.95f)),
            cardSheenTop = Color.White.copy(alpha = (0.34f * alpha + 0.10f).coerceIn(0.18f, 0.44f)),
            cardSheenBottom = Color(0xFFDCE4F2).copy(alpha = 0.18f),
            cardBorderTop = Color.White.copy(alpha = (0.68f * alpha + 0.22f).coerceIn(0.48f, 0.92f)),
            cardBorderBottom = Color(0xFF0F172A).copy(alpha = 0.14f),
            cardActiveBorder = AccentCrimson.copy(alpha = 0.65f),
            insetFill = Color(0xFF0F172A).copy(alpha = (0.055f + 0.032f * alpha).coerceIn(0.060f, 0.092f)),
            insetBorder = Color(0xFF0F172A).copy(alpha = 0.13f),
            controlFill = Color(0xFFF9FBFF).copy(alpha = controlAlpha),
            controlBorder = Color(0xFF0F172A).copy(alpha = 0.15f),
            nestedControlFill = Color(0xFF0F172A).copy(alpha = (0.060f + 0.035f * alpha).coerceIn(0.068f, 0.105f)),
            nestedControlBorder = Color(0xFF0F172A).copy(alpha = 0.15f),
            dockFill = Color(0xFFF6F8FD).copy(alpha = dockAlpha),
            dockSheenTop = Color.White.copy(alpha = 0.56f),
            dockBorder = Color(0xFF0F172A).copy(alpha = 0.14f),
            sheetFill = Color(0xFFEDF1F8).copy(alpha = sheetAlpha),
            textPrimary = Color(0xFF101319),
            textSecondary = Color(0xFF3D4452),
            divider = Color(0xFF0F172A).copy(alpha = 0.13f),
            ambientGlowTop = AccentCrimson.copy(alpha = 0.18f),
            ambientGlowSide = Color(0xFF60A5FA).copy(alpha = 0.22f),
            ambientGlowBottom = Color(0xFFF59E0B).copy(alpha = 0.14f),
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
