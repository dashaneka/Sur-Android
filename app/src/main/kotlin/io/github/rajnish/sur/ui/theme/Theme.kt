package io.github.rajnish.sur.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SurDarkColorScheme = darkColorScheme(
    primary = Color(0xFF927BFF),
    onPrimary = Color(0xFF0F0B22),
    primaryContainer = Color(0xFF2B205C),
    onPrimaryContainer = Color(0xFFE7E0FF),
    secondary = Color(0xFFFFB84D),
    onSecondary = Color(0xFF1F1400),
    background = Color(0xFF0A0A0F),
    onBackground = Color(0xFFF3F2F8),
    surface = Color(0xFF12121A),
    onSurface = Color(0xFFF3F2F8),
    surfaceVariant = Color(0xFF1C1C28),
    onSurfaceVariant = Color(0xFFA7A4BA),
    outline = Color(0xFF2D2C3D),
)

@Composable
fun SurTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SurDarkColorScheme,
        content = content,
    )
}
