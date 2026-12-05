package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = AntiqueGold,
    onPrimary = AntiqueGoldDark,
    primaryContainer = AntiqueGoldContainer,
    onPrimaryContainer = AntiqueGoldLight,
    secondary = NusantaraEmerald,
    onSecondary = NusantaraEmeraldDark,
    secondaryContainer = NusantaraEmeraldContainer,
    onSecondaryContainer = NusantaraEmeraldLight,
    tertiary = ParchmentSage,
    onTertiary = ParchmentSageDark,
    tertiaryContainer = ParchmentSageContainer,
    onTertiaryContainer = IvoryText,
    background = ObsidianBg,
    onBackground = IvoryText,
    surface = ObsidianSurface,
    onSurface = IvoryText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = MutedSandText,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceBright,
    outline = WarmOutline,
    error = ErrorCoral,
    errorContainer = ErrorContainerDark,
)

private val StudioLightColorScheme = lightColorScheme(
    primary = BrassPrimary,
    onPrimary = ParchmentBg,
    primaryContainer = BrassContainer,
    onPrimaryContainer = AntiqueGoldDark,
    secondary = NusantaraEmeraldContainer,
    onSecondary = ParchmentBg,
    secondaryContainer = NusantaraEmeraldLight,
    onSecondaryContainer = NusantaraEmeraldDark,
    tertiary = ParchmentSageContainer,
    onTertiary = ParchmentBg,
    background = ParchmentBg,
    onBackground = EspressoInk,
    surface = ParchmentSurface,
    onSurface = EspressoInk,
    surfaceVariant = ParchmentSurfaceHigh,
    onSurfaceVariant = MutedUmber,
    outline = WarmOutline,
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KisahLayarTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = KisahLayarTypography,
        shapes = StudioShapes,
        content = content,
    )
}
