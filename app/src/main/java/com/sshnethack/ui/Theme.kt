package com.sshnethack.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TerminalBg = Color(0xFF0D1117)
val SurfaceDark = Color(0xFF161B22)
val SurfaceElevated = Color(0xFF21262D)
val BorderSubtle = Color(0xFF30363D)
val AccentBlue = Color(0xFF58A6FF)
val AccentGreen = Color(0xFF3FB950)
val AccentAmber = Color(0xFFF0B429)
val AccentRed = Color(0xFFF85149)
val AccentPurple = Color(0xFFBC8CFF)
val TextPrimary = Color(0xFFE6EDF3)
val TextSecondary = Color(0xFF8B949E)

private val SshNethackDarkColors = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color(0xFF051D38),
    primaryContainer = Color(0xFF1F3A5F),
    onPrimaryContainer = Color(0xFFD0E6FF),
    secondary = AccentGreen,
    onSecondary = Color(0xFF06260E),
    secondaryContainer = Color(0xFF173B21),
    onSecondaryContainer = Color(0xFFC2F5CC),
    tertiary = AccentAmber,
    onTertiary = Color(0xFF2C1D00),
    background = TerminalBg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = AccentRed,
    outline = BorderSubtle
)

@Composable
fun SshNethackTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SshNethackDarkColors,
        content = content
    )
}
