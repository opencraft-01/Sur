package com.primebox.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset as GOffset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Glass for every panel in the app, driven by the one Liquid glass setting.
//
// Screens that import THIS package's `Surface` (instead of material3's) get it for free: while glass
// is on, a surface that uses one of the theme's panel colours becomes a see-through tint with a soft
// light sheen and the shared glass rim; with glass off it is the stock Material 3 surface, untouched.
// Coloured badges, buttons and containers (primary, tertiary, error ...) are never touched.
// ---------------------------------------------------------------------------

/** Is [c] one of the theme's neutral panel colours (the ones that should turn to glass)? */
@Composable
private fun isPanelColor(c: Color): Boolean {
    val s = MaterialTheme.colorScheme
    return c == s.surface || c == s.surfaceVariant || c == s.surfaceContainer || c == s.surfaceContainerLow ||
        c == s.surfaceContainerLowest || c == s.surfaceContainerHigh || c == s.surfaceContainerHighest
}

/** A panel colour: itself with glass off, a see-through tint of it with glass on. */
@Composable
fun glassPanelColor(base: Color, alpha: Float = 0.58f): Color =
    if (LocalGlassMode.current == GlassMode.Off) base else base.copy(alpha = alpha)

/** The light a glass panel catches: a diagonal sheen from the top-left corner plus the shared hairline rim. */
fun Modifier.liquidSheen(shape: Shape, strength: Float = 1f): Modifier = composed {
    if (LocalGlassMode.current == GlassMode.Off) {
        this
    } else {
        this
            .drawWithContent {
                drawContent()
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(
                    outline,
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.13f * strength),
                        0.45f to Color.White.copy(alpha = 0.035f * strength),
                        1f to Color.Transparent,
                        start = androidx.compose.ui.geometry.Offset.Zero,
                        end = androidx.compose.ui.geometry.Offset(size.width, size.height)
                    )
                )
            }
            .glassRim(shape, 0.55f * strength)
    }
}


/** The glass a panel should refract: set by [GlassPage] for everything inside it. */
val LocalPanelGlass = compositionLocalOf<GlassState?> { null }

/**
 * What real glass needs to look real: something colourful and structured behind it. Soft pools of the
 * theme's own colours plus a few fine rings, drawn once behind the page; panels blur and bend it.
 */
@Composable
private fun GlassScenery() {
    val s = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        // the page's own colour, untouched: true black stays true black, light stays light. Only a faint
        // neutral light and a few hairline rings give the glass something to bend.
        drawRect(s.surface)
        val dark = s.surface.luminance() < 0.5f
        val light = if (dark) Color.White else Color.Black
        fun pool(cx: Float, cy: Float, r: Float, a: Float) {
            val center = GOffset(size.width * cx, size.height * cy)
            val radius = size.maxDimension * r
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = a), Color.Transparent), center = center, radius = radius), radius, center)
        }
        pool(0.15f, 0.05f, 0.5f, if (dark) 0.06f else 0.035f)
        pool(1.0f, 0.55f, 0.5f, if (dark) 0.05f else 0.03f)
        val ring = light.copy(alpha = if (dark) 0.07f else 0.05f)
        for (i in 1..3) {
            drawCircle(ring, size.minDimension * (0.25f + i * 0.2f), GOffset(size.width * 0.8f, size.height * 0.2f), style = Stroke(1.5f))
            drawCircle(ring, size.minDimension * (0.2f + i * 0.22f), GOffset(size.width * 0.1f, size.height * 0.8f), style = Stroke(1.5f))
        }
    }
}

/** A page whose panels are real glass: [content] sits over a coloured scenery that its Surfaces blur and bend. */
@Composable
fun GlassPage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val mode = LocalGlassMode.current
    if (mode == GlassMode.Off || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
        Box(modifier, content = content)
        return
    }
    val state = rememberGlassState()
    Box(modifier) {
        Box(Modifier.matchParentSize().glassSource(state)) { GlassScenery() }
        CompositionLocalProvider(LocalPanelGlass provides state) { content() }
    }
}

/** Real glass for a panel: blur + lens + highlight over the page scenery, tinted by the panel's own colour. */
@Composable
private fun Modifier.realPanelGlass(state: GlassState, shape: Shape, color: Color): Modifier =
    glassSurface(
        state = state, shape = shape, fallback = color, tint = color,
        rim = Color.White.copy(alpha = 0.20f), tintAlpha = 0.34f, blur = 14.dp
    )

/** Drop-in for material3's non-clickable Surface. */
@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassMode.current != GlassMode.Off && isPanelColor(color)
    val onColor = if (contentColor == Color.Unspecified) contentColorFor(color) else contentColor
    val pg = LocalPanelGlass.current
    val real = glass && pg != null
    androidx.compose.material3.Surface(
        modifier = if (real) modifier.realPanelGlass(pg!!, shape, color) else if (glass) modifier.liquidSheen(shape) else modifier,
        shape = shape,
        color = if (real) Color.Transparent else if (glass) color.copy(alpha = 0.58f) else color,
        contentColor = onColor,
        tonalElevation = if (glass) 0.dp else tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}

/** Drop-in for material3's clickable Surface. */
@Composable
fun Surface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassMode.current != GlassMode.Off && isPanelColor(color)
    val onColor = if (contentColor == Color.Unspecified) contentColorFor(color) else contentColor
    val pg = LocalPanelGlass.current
    val real = glass && pg != null
    // every tappable card gives a little under the finger and springs back
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && enabled) 0.972f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "surfacePress"
    )
    androidx.compose.material3.Surface(
        onClick = onClick,
        modifier = (if (real) modifier.realPanelGlass(pg!!, shape, color) else if (glass) modifier.liquidSheen(shape) else modifier)
            .graphicsLayer { scaleX = press; scaleY = press },
        enabled = enabled,
        shape = shape,
        color = if (real) Color.Transparent else if (glass) color.copy(alpha = 0.58f) else color,
        contentColor = onColor,
        tonalElevation = if (glass) 0.dp else tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = source,
        content = content
    )
}
