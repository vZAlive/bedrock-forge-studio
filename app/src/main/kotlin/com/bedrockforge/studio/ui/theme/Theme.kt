package com.bedrockforge.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class AccentPalette(
    val key: String,
    val label: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val glow: Color
)

val ACCENTS = listOf(
    AccentPalette("cyan", "Cyan Pulse", Color(0xFF22D3EE), Color(0xFFA855F7), Color(0xFF3B82F6), Color(0x3322D3EE)),
    AccentPalette("nebula", "Nebula Violet", Color(0xFFB06CFF), Color(0xFF22D3EE), Color(0xFFEC4899), Color(0x33B06CFF)),
    AccentPalette("azure", "Azure Frost", Color(0xFF4C9BFF), Color(0xFF06B6D4), Color(0xFF8B5CF6), Color(0x334C9BFF)),
    AccentPalette("ember", "Ember Forge", Color(0xFFFF8A3D), Color(0xFFB06CFF), Color(0xFFF43F5E), Color(0x33FF8A3D))
)

fun accentFor(key: String): AccentPalette = ACCENTS.firstOrNull { it.key == key } ?: ACCENTS.first()

object ForgeColors {
    val Base = Color(0xFF0B0E14)
    val Surface = Color(0xFF121722)
    val Card = Color(0xFF171D2B)
    val CardHover = Color(0xFF1E2638)
    val Border = Color(0xFF2A3348)
    val Text = Color(0xFFF1F5F9)
    val Muted = Color(0xFF94A3B8)
    val Subtle = Color(0xFF64748B)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFFB7185)
}

data class ForgeThemeState(
    val accent: AccentPalette,
    val reducedMotion: Boolean
)

val LocalForgeTheme = staticCompositionLocalOf {
    ForgeThemeState(ACCENTS.first(), false)
}

@Composable
fun ForgeTheme(
    accentKey: String,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    val accent = accentFor(accentKey)
    val scheme = darkColorScheme(
        primary = accent.primary,
        secondary = accent.secondary,
        tertiary = accent.tertiary,
        background = ForgeColors.Base,
        surface = ForgeColors.Surface,
        surfaceVariant = ForgeColors.Card,
        onPrimary = ForgeColors.Base,
        onBackground = ForgeColors.Text,
        onSurface = ForgeColors.Text,
        error = ForgeColors.Danger
    )
    CompositionLocalProvider(LocalForgeTheme provides ForgeThemeState(accent, reducedMotion)) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            content = content
        )
    }
}
