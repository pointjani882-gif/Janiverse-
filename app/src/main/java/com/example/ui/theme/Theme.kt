package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val JaniverseColorScheme = darkColorScheme(
    primary = HoloCyan,
    onPrimary = VoidBlack,
    primaryContainer = ColorContainerCyan,
    onPrimaryContainer = HoloCyan,
    secondary = HoloBlue,
    onSecondary = TextPrimary,
    secondaryContainer = ColorContainerBlue,
    onSecondaryContainer = StatusInfo,
    tertiary = HoloCrimson,
    onTertiary = TextPrimary,
    tertiaryContainer = ColorContainerCrimson,
    onTertiaryContainer = HoloCrimsonSoft,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = DeepSpace,
    onSurface = TextPrimary,
    surfaceVariant = GlassPanel,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = VoidBlack,
    surfaceContainerLow = DeepSpace,
    surfaceContainer = GlassPanel,
    surfaceContainerHigh = GlassPanelElevated,
    surfaceContainerHighest = GlassPanelBright,
    outline = BorderSubtle,
    outlineVariant = ColorBorderMuted,
    error = HoloCrimson,
    onError = TextPrimary,
    errorContainer = ColorContainerCrimson,
    onErrorContainer = HoloCrimsonSoft,
)

private val ColorContainerCyan get() = androidx.compose.ui.graphics.Color(0xFF002B36)
private val ColorContainerBlue get() = androidx.compose.ui.graphics.Color(0xFF0A214A)
private val ColorContainerCrimson get() = androidx.compose.ui.graphics.Color(0xFF3A0A16)
private val ColorBorderMuted get() = androidx.compose.ui.graphics.Color(0xFF142238)

val JaniverseShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun JaniverseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JaniverseColorScheme,
        typography = JaniverseTypography,
        shapes = JaniverseShapes,
        content = content
    )
}
