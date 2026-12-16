package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TabPilotColorScheme =
    darkColorScheme(
        primary = CyanElectric,
        onPrimary = SlateCanvas,
        primaryContainer = CyanContainer,
        onPrimaryContainer = TextPrimary,
        secondary = AmberTeach,
        onSecondary = SlateCanvas,
        secondaryContainer = AmberContainer,
        onSecondaryContainer = TextPrimary,
        tertiary = EmeraldSafe,
        onTertiary = SlateCanvas,
        tertiaryContainer = EmeraldContainer,
        onTertiaryContainer = TextPrimary,
        error = CoralStop,
        onError = TextPrimary,
        errorContainer = CoralStopContainer,
        onErrorContainer = TextPrimary,
        background = SlateCanvas,
        onBackground = TextPrimary,
        surface = SlateSurface,
        onSurface = TextPrimary,
        surfaceVariant = SlateSurfaceElevated,
        onSurfaceVariant = TextSecondary,
        outline = SlateSurfaceBorder,
    )

private val TabPilotShapes =
    Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
    )

@Composable
fun TabPilotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TabPilotColorScheme,
        typography = TabPilotTypography,
        shapes = TabPilotShapes,
        content = content,
    )
}
