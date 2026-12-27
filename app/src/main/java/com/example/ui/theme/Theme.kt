package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AstraDarkColorScheme = darkColorScheme(
    primary = PulseHealthy,
    onPrimary = OnAccentDark,
    primaryContainer = PulseHealthyContainer,
    onPrimaryContainer = PulseHealthy,
    secondary = PulseCyan,
    onSecondary = OnAccentDark,
    secondaryContainer = PulseCyanContainer,
    onSecondaryContainer = PulseCyan,
    tertiary = PulseWarning,
    onTertiary = OnAccentDark,
    tertiaryContainer = PulseWarningContainer,
    onTertiaryContainer = PulseWarning,
    error = PulseAlert,
    onError = TextPrimary,
    errorContainer = PulseAlertContainer,
    onErrorContainer = PulseAlert,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle
)

val AstraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AstraPulseTheme(
    isArabic: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AstraDarkColorScheme,
        typography = buildAstraTypography(isArabic),
        shapes = AstraShapes,
        content = content
    )
}
