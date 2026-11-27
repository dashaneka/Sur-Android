package io.github.rajnish.sur.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

val SurTextPrimary = Color(0xFFF3F2F8)
val SurTextSecondary = Color(0xFFA7A4BA)

private val SurDarkColorScheme = darkColorScheme(
    primary = Color(0xFF927BFF),
    onPrimary = Color(0xFF0F0B22),
    primaryContainer = Color(0xFF2B205C),
    onPrimaryContainer = Color(0xFFE7E0FF),
    secondary = Color(0xFFFFB84D),
    onSecondary = Color(0xFF1F1400),
    background = Color(0xFF0A0A0F),
    onBackground = SurTextPrimary,
    surface = Color(0xFF12121A),
    onSurface = SurTextPrimary,
    surfaceVariant = Color(0xFF1C1C28),
    onSurfaceVariant = SurTextSecondary,
    outline = Color(0xFF2D2C3D),
)

@Composable
fun SurTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SurDarkColorScheme) {
        CompositionLocalProvider(LocalContentColor provides SurTextPrimary) {
            content()
        }
    }
}
