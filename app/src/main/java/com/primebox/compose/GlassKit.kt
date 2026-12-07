package com.primebox.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
    androidx.compose.material3.Surface(
        modifier = if (glass) modifier.liquidSheen(shape) else modifier,
        shape = shape,
        color = if (glass) color.copy(alpha = 0.58f) else color,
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
    androidx.compose.material3.Surface(
        onClick = onClick,
        modifier = if (glass) modifier.liquidSheen(shape) else modifier,
        enabled = enabled,
        shape = shape,
        color = if (glass) color.copy(alpha = 0.58f) else color,
        contentColor = onColor,
        tonalElevation = if (glass) 0.dp else tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = interactionSource,
        content = content
    )
}
