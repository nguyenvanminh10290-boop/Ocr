package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val HanSubDarkColorScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = TextPrimary,
    primaryContainer = AmberContainer,
    onPrimaryContainer = AmberLight,
    secondary = JadeSecondary,
    onSecondary = ObsidianBg,
    secondaryContainer = JadeContainer,
    onSecondaryContainer = JadeSecondary,
    tertiary = IndigoTertiary,
    onTertiary = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHighlight,
    outline = StudioOutline,
    outlineVariant = StudioSurfaceHighlight,
    error = RoseError,
    onError = TextPrimary,
    errorContainer = RoseContainer,
    onErrorContainer = RoseError
)

private val HanSubShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun HanSubTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HanSubDarkColorScheme,
        typography = AppTypography,
        shapes = HanSubShapes,
        content = content
    )
}
