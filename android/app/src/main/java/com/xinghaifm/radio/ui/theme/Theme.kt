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
    val background: Color,
    val cardFill: Color,
    val cardActiveFill: Color,
    val cardBorder: Color,
    val cardActiveBorder: Color,
    val controlFill: Color,
    val controlBorder: Color,
    val dockFill: Color,
    val dockBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val ambientGlowTop: Color,
    val ambientGlowSide: Color,
)

private val LightGlass = GlassPalette(
    isDark = false,
    background = Color(0xFFF2F3F7),
    cardFill = Color(0xE0FFFFFF),
    cardActiveFill = Color(0xF5FFFFFF),
    cardBorder = Color(0xCCFFFFFF),
    cardActiveBorder = Color(0x70E13B2B),
    controlFill = Color(0xD8FFFFFF),
    controlBorder = Color(0xB3FFFFFF),
    dockFill = Color(0xEBFFFFFF),
    dockBorder = Color(0xCCFFFFFF),
    textPrimary = Color(0xFF18191C),
    textSecondary = Color(0xFF5A606D),
    divider = Color(0x12000000),
    ambientGlowTop = Color(0x1AE13B2B),
    ambientGlowSide = Color(0x1864748B),
)

private val DarkGlass = GlassPalette(
    isDark = true,
    background = Color(0xFF282E3B),
    cardFill = Color(0xD8343B4B),
    cardActiveFill = Color(0xEC453B49),
    cardBorder = Color(0x40FFFFFF),
    cardActiveBorder = Color(0x99E13B2B),
    controlFill = Color(0xCE3E4659),
    controlBorder = Color(0x38FFFFFF),
    dockFill = Color(0xEC303746),
    dockBorder = Color(0x42FFFFFF),
    textPrimary = Color(0xFFF7F8FC),
    textSecondary = Color(0xFFC8CFDD),
    divider = Color(0x22FFFFFF),
    ambientGlowTop = Color(0x26E13B2B),
    ambientGlowSide = Color(0x3094A3B8),
)

val LocalGlassPalette = staticCompositionLocalOf { LightGlass }

@Composable
fun XinghaiTheme(
    preference: ThemePreference,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (preference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val palette = if (useDark) DarkGlass else LightGlass
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = AccentCrimson,
            onPrimary = Color(0xFFF7F8FC),
            background = palette.background,
            surface = Color(0xFF2C3341),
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
