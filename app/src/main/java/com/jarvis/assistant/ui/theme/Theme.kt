package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AcousticObsidianColorScheme = darkColorScheme(
    primary = BurnishedAmber,
    onPrimary = ObsidianCanvas,
    primaryContainer = AmberDeep,
    onPrimaryContainer = AlabasterBone,
    secondary = MutedAsh,
    onSecondary = ObsidianCanvas,
    tertiary = MutedSage,
    onTertiary = ObsidianCanvas,
    background = ObsidianCanvas,
    onBackground = AlabasterBone,
    surface = ObsidianCanvas,
    onSurface = AlabasterBone,
    surfaceVariant = GraphiteElevated,
    onSurfaceVariant = MutedAsh,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = GraphiteElevated,
    surfaceContainer = GraphiteElevated,
    surfaceContainerHigh = AnodizedSurface,
    surfaceContainerHighest = AnodizedSurface,
    outline = HairlineRule,
    outlineVariant = ContourRim,
    error = MutedSignalRed,
    onError = ObsidianCanvas,
)

/**
 * Custom Acoustic Obsidian Material 3 theme.
 *
 * Dynamic color is intentionally disabled so Android OEM palettes
 * never dilute Jarvis's visual identity.
 */
@Composable
fun JarvisTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AcousticObsidianColorScheme,
        typography = JarvisTypography,
        content = content,
    )
}
