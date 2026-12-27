package com.aistudio.streamforge.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

/** 60/30/10 Design Tokens (mobile-app-ui-design) shared across the desktop app. */
object DesktopColors {
    val Background = Color(0xFF0A0C10)
    val Surface = Color(0xFF12161F)
    val SurfaceVariant = Color(0xFF1A202C)
    val SurfaceHighlight = Color(0xFF232B3B)
    val Border = Color(0x14FFFFFF)
    val Accent = Color(0xFFFF6D00)
    val AccentGold = Color(0xFFFFAB00)
    val AccentTint = Color(0x14FF6D00)
    val AccentBorder = Color(0x45FF6D00)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextBody = Color(0xD1F1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val Danger = Color(0xFFEF4444)
    val Success = Color(0xFF22C55E)
}

/** Starts the desktop shell; Android keeps its own MainActivity unchanged. */
fun main() = application {
    val windowState = rememberWindowState(placement = WindowPlacement.Maximized)
    Window(
        title = "StreamForge Desktop",
        icon = painterResource("streamforge-logo.png"),
        state = windowState,
        onCloseRequest = ::exitApplication
    ) {
        window.minimumSize = Dimension(960, 640)
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = DesktopColors.Accent,
                onPrimary = Color(0xFF0A0C10),
                primaryContainer = DesktopColors.AccentTint,
                onPrimaryContainer = DesktopColors.AccentGold,
                secondary = DesktopColors.AccentGold,
                onSecondary = Color(0xFF0A0C10),
                background = DesktopColors.Background,
                onBackground = DesktopColors.TextPrimary,
                surface = DesktopColors.Surface,
                onSurface = DesktopColors.TextPrimary,
                surfaceVariant = DesktopColors.SurfaceVariant,
                onSurfaceVariant = DesktopColors.TextSecondary,
                error = DesktopColors.Danger,
                outline = DesktopColors.Border
            ),
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(24.dp)
            ),
            typography = Typography(
                displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
                headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = (-0.25).sp),
                titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
                titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
                bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
                bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
                bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
                labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
                labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp)
            )
        ) { StreamForgeDesktopApp(windowState) }
    }
}
