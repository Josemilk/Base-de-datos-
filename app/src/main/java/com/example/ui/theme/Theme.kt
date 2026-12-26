package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CoreDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldPrimary,
    secondary = CyanSecondary,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = CyanSecondary,
    tertiary = AmberWarning,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarning,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = CarbonSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = CarbonBorder,
    outlineVariant = CarbonBorder,
    error = CrimsonError,
    onError = ObsidianBg,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonError,
)

@Composable
fun CoreDbTheme(content: @Composable () -> Unit) {
    ProvideCoreAdaptiveLayout(baseTypography = CoreTypography) { adaptedTypography, adaptedShapes ->
        MaterialTheme(
            colorScheme = CoreDarkColorScheme,
            typography = adaptedTypography,
            shapes = adaptedShapes,
            content = content,
        )
    }
}
