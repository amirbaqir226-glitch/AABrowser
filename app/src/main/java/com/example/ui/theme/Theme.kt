package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DevBridgeDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = OnElectricCyanContainer,
    secondary = IndigoGlow,
    onSecondary = OnIndigoGlow,
    secondaryContainer = IndigoGlowContainer,
    onSecondaryContainer = OnIndigoGlowContainer,
    tertiary = EmeraldPulse,
    onTertiary = OnElectricCyan,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = OnEmeraldContainer,
    error = RoseAlert,
    onError = OnRoseAlert,
    errorContainer = RoseAlertContainer,
    onErrorContainer = OnRoseAlertContainer,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = OutlineSubtle,
    outlineVariant = OutlineVariantDark
)

val DevBridgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DevBridgeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DevBridgeDarkColorScheme,
        typography = DevBridgeTypography,
        shapes = DevBridgeShapes,
        content = content
    )
}
