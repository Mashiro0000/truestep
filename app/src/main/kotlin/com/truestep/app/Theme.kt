package com.truestep.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// The look comes from the road: asphalt, white lines and yellow paint.
val Asphalt = Color(0xFF1D2024)
val RoadLine = Color(0xFFF7F8F8)
val RoadGrey = Color(0xFFAEB4BB)
val RoadPaint = Color(0xFFFFC629)

private val Day = lightColorScheme(
    primary = Asphalt, onPrimary = RoadLine,
    primaryContainer = Color(0xFFFFE8A3), onPrimaryContainer = Asphalt,
    secondary = Asphalt, secondaryContainer = RoadPaint, onSecondaryContainer = Asphalt, surfaceContainer = Color.White,
    background = Color(0xFFE9ECEE), onBackground = Asphalt,
    surface = Color(0xFFE9ECEE), onSurface = Asphalt, onSurfaceVariant = Color(0xFF4B5259),
    surfaceContainerHighest = Color.White, outline = Color(0xFF747C84), outlineVariant = Color(0xFFC3C9CE),
)

private val Night = darkColorScheme(
    primary = RoadPaint, onPrimary = Asphalt,
    primaryContainer = Color(0xFF3B3212), onPrimaryContainer = Color(0xFFFFE8A3),
    secondary = RoadPaint, secondaryContainer = RoadPaint, onSecondaryContainer = Asphalt, surfaceContainer = Color(0xFF16191C),
    background = Color(0xFF0E1012), onBackground = RoadLine,
    surface = Color(0xFF0E1012), onSurface = RoadLine, onSurfaceVariant = RoadGrey,
    surfaceContainerHighest = Asphalt, outline = Color(0xFF858D95), outlineVariant = Color(0xFF383D43),
)

@Composable
fun TrueStepTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(if (dark) Night else Day, content = content)

/** Narrow letters like the ones painted on roads. Part of Android, so nothing to download. */
val RoadLettering = FontFamily(Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold))
