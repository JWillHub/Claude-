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

// Glass look in the Moments colors: warm charcoal ground, frosted panels, one seafoam accent
val Bg = Color(0xFF161412)
val CardC = Color(0xFF211E1B)
val Card2 = Color(0xFF2A2622)
val Ink = Color(0xFFF3EFE9)
val Mute = Color(0xFFB9B2A8)
val Accent = Color(0xFF7DE0C3)
val OnAccent = Color(0xFF0C2A22)
val Line = Color(0xFF2E2A26)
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

/** A blurred, darkened copy of a photo behind everything, fading softly when the photo changes. */
@Composable
fun GlassBackdrop(uri: Uri?, modifier: Modifier = Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    val canBlur = Build.VERSION.SDK_INT >= 31
    Box(modifier.background(Bg)) {
        Crossfade(uri, animationSpec = tween(700, easing = Glide), label = "backdrop") { u ->
            if (u != null) {
                AsyncImage(
                    model = remember(u) { Thumb(u, 256) }, contentDescription = null, imageLoader = Thumbs.get(ctx),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                        .then(if (canBlur) Modifier.blur(60.dp, BlurredEdgeTreatment.Rectangle) else Modifier),
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    if (canBlur) listOf(Bg.copy(alpha = 0.50f), Bg.copy(alpha = 0.70f))
                    else listOf(Bg.copy(alpha = 0.86f), Bg.copy(alpha = 0.92f)),
                ),
            ),
        )
    }
}
