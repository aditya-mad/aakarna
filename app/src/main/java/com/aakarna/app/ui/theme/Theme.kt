package com.aakarna.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = WarmAmberPrimary,
    onPrimary = Color.White,
    primaryContainer = WarmAmberSecondary,
    onPrimaryContainer = Color.White,
    secondary = DeepTealJade,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF115E59),
    tertiary = RefinedCrimson,
    onTertiary = Color.White,
    background = WarmIvoryBackground,
    onBackground = RichNavySlate,
    surface = PureWhiteSurface,
    onSurface = RichNavySlate,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = CoolSlateMedium,
    outline = LightBorder
)

private val DarkColorScheme = darkColorScheme(
    primary = LuminousGoldPrimary,
    onPrimary = DeepObsidianBackground,
    primaryContainer = LuminousGoldSecondary,
    onPrimaryContainer = DeepObsidianBackground,
    secondary = LuminescentEmerald,
    onSecondary = DeepObsidianBackground,
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = VibrantCoralRose,
    onTertiary = Color.White,
    background = DeepObsidianBackground,
    onBackground = CrispOffWhite,
    surface = ObsidianSurface,
    onSurface = CrispOffWhite,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = SoftSlateMedium,
    outline = DarkBorder
)

@Composable
fun AakarnaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
