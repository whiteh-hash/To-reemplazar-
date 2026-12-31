package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.security.CapitainAccentTheme

private fun buildColorScheme(accent: CapitainAccentTheme, highContrast: Boolean) = darkColorScheme(
    primary = when (accent) {
        CapitainAccentTheme.CYAN -> CyanPresence
        CapitainAccentTheme.EMERALD -> EmeraldNominal
        CapitainAccentTheme.AMBER -> AmberAttention
        CapitainAccentTheme.TITANIUM -> TitaniumPrimary
    },
    onPrimary = ObsidianVoid,
    primaryContainer = when (accent) {
        CapitainAccentTheme.CYAN -> CyanDeepContainer
        CapitainAccentTheme.EMERALD -> Color(0xFF0E3328)
        CapitainAccentTheme.AMBER -> AmberContainer
        CapitainAccentTheme.TITANIUM -> ObsidianHighest
    },
    onPrimaryContainer = when (accent) {
        CapitainAccentTheme.CYAN -> CyanMuted
        CapitainAccentTheme.EMERALD -> EmeraldNominal
        CapitainAccentTheme.AMBER -> AmberAttention
        CapitainAccentTheme.TITANIUM -> TitaniumPrimary
    },
    secondary = if (highContrast) TitaniumPrimary else TitaniumSecondary,
    onSecondary = ObsidianVoid,
    secondaryContainer = ObsidianElevated,
    onSecondaryContainer = TitaniumPrimary,
    tertiary = AmberAttention,
    onTertiary = ObsidianVoid,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberAttention,
    background = if (highContrast) Color(0xFF000000) else ObsidianVoid,
    onBackground = if (highContrast) Color.White else TitaniumPrimary,
    surface = if (highContrast) Color(0xFF080B10) else ObsidianSurface,
    onSurface = if (highContrast) Color.White else TitaniumPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = if (highContrast) TitaniumPrimary else TitaniumSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHighest,
    surfaceContainerHighest = ObsidianOutlineStrong,
    outline = if (highContrast) ObsidianOutlineStrong else ObsidianOutline,
    outlineVariant = ObsidianOutlineStrong,
    error = CrimsonRisk,
    onError = ObsidianVoid,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonRisk
)

private val CapitainShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CapitainTheme(
    accentTheme: CapitainAccentTheme = CapitainAccentTheme.CYAN,
    highContrast: Boolean = false,
    fontScaleBoost: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val currentDensity = LocalDensity.current
    val customDensity = Density(
        density = currentDensity.density,
        fontScale = (currentDensity.fontScale * fontScaleBoost).coerceIn(0.85f, 1.55f)
    )
    CompositionLocalProvider(LocalDensity provides customDensity) {
        MaterialTheme(
            colorScheme = buildColorScheme(accentTheme, highContrast),
            typography = CapitainTypography,
            shapes = CapitainShapes,
            content = content
        )
    }
}
