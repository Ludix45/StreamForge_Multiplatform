package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

// 60/30/10 Dark Color Scheme inspired by mobile-app-ui-design
private val DarkColorScheme = darkColorScheme(
    primary = ForgeOrange,
    onPrimary = Color(0xFF0A0C10),
    primaryContainer = AccentTint,
    onPrimaryContainer = ForgeGold,
    secondary = ForgeGold,
    onSecondary = Color(0xFF0A0C10),
    tertiary = InfoSky,
    onTertiary = Color(0xFF0A0C10),
    error = CrimsonOffset,
    onError = PureWhite,
    background = DarkBackground,
    onBackground = SoftWhite,
    surface = DarkSurface,
    onSurface = SoftWhite,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = SteelGrey,
    outline = SubtleBorder,
    outlineVariant = AccentBorder
)

// Modern rounded card geometry (8pt grid)
val StreamForgeShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * MyApplicationTheme
 *
 * Cinematic dark theme adhering to 60/30/10 color balance,
 * 8-point spacing rhythm, and clean 4-tier typographic hierarchy.
 */
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        shapes = StreamForgeShapes,
        content = content
    )
}
