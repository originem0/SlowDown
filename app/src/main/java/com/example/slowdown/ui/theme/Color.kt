package com.sharonZ.slowdown.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

internal val DayColors = lightColorScheme(
    primary = Color(0xFF006B5E), onPrimary = Color.White,
    primaryContainer = Color(0xFFC8F1E5), onPrimaryContainer = Color(0xFF004D42),
    secondary = Color(0xFF42655F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F0EA), onSecondaryContainer = Color(0xFF164B43),
    tertiary = Color(0xFF865119), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE8C4), onTertiaryContainer = Color(0xFF643904),
    background = Color(0xFFF2F6F3), onBackground = Color(0xFF162F2B),
    surface = Color.White, onSurface = Color(0xFF162F2B),
    surfaceVariant = Color(0xFFE5EDE9), onSurfaceVariant = Color(0xFF48615B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFEDF3EF), surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE5EDE9),
    outline = Color(0xFF6A817A), outlineVariant = Color(0xFFD8E4DF),
    error = Color(0xFFAC362F), onError = Color.White,
    errorContainer = Color(0xFFFFE4DE), onErrorContainer = Color(0xFF75211B),
    inverseSurface = Color(0xFF153D37), inverseOnSurface = Color.White,
    inversePrimary = Color(0xFF91E8CE)
)

internal val NightColors = darkColorScheme(
    primary = Color(0xFF81E2C8), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF184D44), onPrimaryContainer = Color(0xFFC4F7E9),
    secondary = Color(0xFFB3D6CA), onSecondary = Color(0xFF113932),
    secondaryContainer = Color(0xFF244740), onSecondaryContainer = Color(0xFFD5F0E8),
    tertiary = Color(0xFFFFCB82), onTertiary = Color(0xFF472901),
    tertiaryContainer = Color(0xFF543C1C), onTertiaryContainer = Color(0xFFFFE6BF),
    background = Color(0xFF0E1918), onBackground = Color(0xFFE6F4EF),
    surface = Color(0xFF182825), onSurface = Color(0xFFE6F4EF),
    surfaceVariant = Color(0xFF2A3B38), onSurfaceVariant = Color(0xFFB3CAC3),
    surfaceContainerLowest = Color(0xFF101D1A), surfaceContainerLow = Color(0xFF142320),
    surfaceContainer = Color(0xFF20322F), surfaceContainerHigh = Color(0xFF223732),
    surfaceContainerHighest = Color(0xFF304642),
    outline = Color(0xFF8AA49C), outlineVariant = Color(0xFF344B45),
    error = Color(0xFFFFB4A9), onError = Color(0xFF5D130F),
    errorContainer = Color(0xFF5B2822), onErrorContainer = Color(0xFFFFDBD5),
    inverseSurface = Color(0xFFE6F4EF), inverseOnSurface = Color(0xFF153D37),
    inversePrimary = Color(0xFF005C50)
)

// Fixed illustration colors are also used for the dark intervention screens.
internal val Pine = Color(0xFF0B3836)
internal val DeepPine = Color(0xFF092523)
internal val Mint = Color(0xFF98E6CC)
internal val Sunlight = Color(0xFFFFD58B)
internal val Mist = Color(0xFFDAF4EA)

// Keep the intervention screens and statistics charts on the shared palette.
internal val Teal500 = Color(0xFF006B5E)
internal val Sage400 = Color(0xFFC8F1E5)
internal val Sage500 = Color(0xFF81E2C8)
internal val Success = Color(0xFF2E7D32)
internal val Error = Color(0xFFAC362F)
internal val ChartColors = listOf(
    Color(0xFF006B5E),
    Color(0xFF865119),
    Color(0xFF7C5684),
    Color(0xFF3D718A),
    Color(0xFF59752F),
    Color(0xFFAC4F49)
)

private val NightChartColors = listOf(
    Color(0xFF81E2C8), Color(0xFFFFCB82), Color(0xFFD9B5E0),
    Color(0xFF91CBE6), Color(0xFFC0DA91), Color(0xFFFFB4A9)
)

@Composable
internal fun chartColors(): List<Color> =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) NightChartColors else ChartColors
