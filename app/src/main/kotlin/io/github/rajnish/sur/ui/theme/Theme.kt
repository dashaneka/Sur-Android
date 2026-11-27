package io.github.rajnish.sur.ui.theme

import android.content.Context
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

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

private fun loadSurFontFamily(context: Context): FontFamily {
    return try {
        val fonts = context.assets.list("fonts")?.toSet().orEmpty()
        if ("anthropic_sans_regular.otf" in fonts && "anthropic_sans_medium.otf" in fonts) {
            FontFamily(
                Font("fonts/anthropic_sans_regular.otf", context.assets, FontWeight.Normal),
                Font("fonts/anthropic_sans_medium.otf", context.assets, FontWeight.Medium),
                Font("fonts/anthropic_sans_medium.otf", context.assets, FontWeight.SemiBold),
                Font("fonts/anthropic_sans_medium.otf", context.assets, FontWeight.Bold),
            )
        } else {
            FontFamily.SansSerif
        }
    } catch (_: Exception) {
        FontFamily.SansSerif
    }
}

private fun buildSurTypography(family: FontFamily): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
}

@Composable
fun SurTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val typography = remember(context) { buildSurTypography(loadSurFontFamily(context)) }
    MaterialTheme(
        colorScheme = SurDarkColorScheme,
        typography = typography,
    ) {
        CompositionLocalProvider(LocalContentColor provides SurTextPrimary) {
            content()
        }
    }
}
