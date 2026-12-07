package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TrasaDarkColorScheme = darkColorScheme(
    primary = AcidLime,
    onPrimary = OnAcidLime,
    primaryContainer = Color(0xFF232C08),
    onPrimaryContainer = AcidLime,
    secondary = NitroCyan,
    onSecondary = OnNitroCyan,
    secondaryContainer = NitroCyanContainer,
    onSecondaryContainer = NitroCyan,
    tertiary = AmberFlash,
    onTertiary = OnAcidLime,
    tertiaryContainer = AmberFlashContainer,
    onTertiaryContainer = AmberFlash,
    background = AsphaltBlack,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AsphaltBlack,
    surfaceContainerLow = Color(0xFF0E121A),
    surfaceContainer = CarbonSurface,
    surfaceContainerHigh = CarbonElevated,
    surfaceContainerHighest = CarbonHigh,
    outline = ChromeOutline,
    outlineVariant = ChromeSubtle,
    error = RadarCrimson,
    onError = TextPrimary,
    errorContainer = RadarCrimsonContainer,
    onErrorContainer = RadarCrimson
)

private val TrasaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TrasaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TrasaDarkColorScheme,
        typography = Typography,
        shapes = TrasaShapes,
        content = content
    )
}
