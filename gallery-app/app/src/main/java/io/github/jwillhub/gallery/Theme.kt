package io.github.jwillhub.gallery

import android.net.Uri
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

// Glass look: blue ground from the mockup, frosted panels, one seafoam accent
val Bg = Color(0xFF0E1826)
val CardC = Color(0xFF1A2636)
val Card2 = Color(0xFF223246)
val Ink = Color(0xFFF3EFE9)
val Mute = Color(0xFFB9B2A8)
val Accent = Color(0xFF7DE0C3)
val OnAccent = Color(0xFF0C2A22)
val Line = Color(0xFF26364C)

/** The mockup's blue, without the photo: lighter blue at the top right easing to deep navy at the bottom left. */
val AppBrush = Brush.linearGradient(
    listOf(Color(0xFF1F4B7E), Color(0xFF15304D), Color(0xFF0E1826)),
    start = Offset(Float.POSITIVE_INFINITY, 0f),
    end = Offset(0f, Float.POSITIVE_INFINITY),
)

fun Modifier.appBackground(): Modifier = this.background(AppBrush)
val Mute2 = Color(0xFF8D867C)
val Chip2 = Color(0xFFD8D1C7)
// Frosted glass panels: a soft light fill and a thin bright edge on the plain charcoal ground
val GlassFill = Color(0xFFF3EFE9).copy(alpha = 0.10f)
val GlassEdge = Color.White.copy(alpha = 0.16f)

/** The one easing every move uses: quick to start, long soft landing. */
val Glide = CubicBezierEasing(0.22f, 0.9f, 0.24f, 1f)

val Jakarta = FontFamily(
    Font(R.font.jakarta_400, FontWeight.Normal),
    Font(R.font.jakarta_500, FontWeight.Medium),
    Font(R.font.jakarta_700, FontWeight.Bold),
    Font(R.font.jakarta_800, FontWeight.ExtraBold),
)

private fun TextStyle.f() = copy(fontFamily = Jakarta)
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
            primary = Accent, onPrimary = OnAccent,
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

/** A frosted glass panel: a soft light fill and a thin bright edge over the blurred photo behind. */
fun Modifier.glass(shape: Shape): Modifier = this.clip(shape).background(GlassFill).border(1.dp, GlassEdge, shape)

/** Tappable with a soft press-in instead of a ripple. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(onLongClick: (() -> Unit)? = null, scaleTo: Float = 0.95f, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scaleTo else 1f, spring(dampingRatio = 0.7f, stiffness = 700f), label = "press")
    this.graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(interactionSource = src, indication = null, onLongClick = onLongClick, onClick = onClick)
}
