package io.github.jwillhub.gallery

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// The mockup's look: near-black ground, dark cards, one coral accent
val Bg = Color(0xFF0D0E11)
val CardC = Color(0xFF17191E)
val Card2 = Color(0xFF1F2228)
val Ink = Color(0xFFF2F1EE)
val Mute = Color(0xFF9A9CA3)
val Coral = Color(0xFFFF6B5A)
val Line = Color(0xFF1E2026)

val Schibsted = FontFamily(
    Font(R.font.schibsted_400, FontWeight.Normal),
    Font(R.font.schibsted_500, FontWeight.Medium),
    Font(R.font.schibsted_700, FontWeight.Bold),
    Font(R.font.schibsted_800, FontWeight.ExtraBold),
)

private fun TextStyle.f() = copy(fontFamily = Schibsted)
private val base = Typography()
private val GalleryType = Typography(
    displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
    headlineLarge = base.headlineLarge.f(), headlineMedium = base.headlineMedium.f(), headlineSmall = base.headlineSmall.f(),
    titleLarge = base.titleLarge.f(), titleMedium = base.titleMedium.f(), titleSmall = base.titleSmall.f(),
    bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
    labelLarge = base.labelLarge.f(), labelMedium = base.labelMedium.f(), labelSmall = base.labelSmall.f(),
)

@Composable
fun GalleryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Coral, onPrimary = Color.Black,
            background = Bg, onBackground = Ink,
            surface = CardC, onSurface = Ink,
            surfaceVariant = CardC, onSurfaceVariant = Mute,
            surfaceContainer = CardC, surfaceContainerHigh = Card2, surfaceContainerLow = CardC,
            secondaryContainer = Card2, onSecondaryContainer = Ink,
            outline = Line,
        ),
        typography = GalleryType,
    ) {
        CompositionLocalProvider(LocalContentColor provides Ink) { content() }
    }
}
