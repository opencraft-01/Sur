/*
 * BitChord glass surface (flat variant) — port for PrimeBox.
 *
 * Original: https://github.com/kushagrasinghx/BitChord  (GPL-3.0)
 * Taken from the standalone GlassSurface.kt of the BitChord glass-and-buttons pack:
 * the charcoal slab (MenuFrostDark at 0.72), the hairline rim that is brighter along the top edge,
 * the popping panel and the content colours. The numbers are BitChord's own.
 *
 * Not included: the live Haze blur. Over the player the video is drawn on a SurfaceView, which no
 * blur can sample, so the flat slab (BitChord's own fallback) is what the player uses.
 */
package com.primebox.compose

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** The menu panel's charcoal, dark whatever the theme. */
val MenuFrostDark = Color(0xFF1C1C1E)

/** The slab alone, with no blur under it, thick enough to hold a glyph on any picture. */
const val GLASS_FLAT_ALPHA = 0.72f

/** The charcoal slab. [alpha] is how much of the picture behind shows through. */
fun Modifier.glassSlab(alpha: Float = GLASS_FLAT_ALPHA): Modifier = background(MenuFrostDark.copy(alpha = alpha))

/**
 * Glass's edge: a hairline rim, brighter along the top where the light would catch it. One rim
 * for every glass surface, so they read as the same material.
 */
fun Modifier.glassRim(shape: Shape, strength: Float = 1f): Modifier = border(
    width = 1.dp,
    brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.42f * strength),
        1f to Color.White.copy(alpha = 0.14f * strength),
    ),
    shape = shape,
)

/** A flat glass panel in [shape]: the slab and the rim. */
@Composable
fun GlassPanel(
    shape: Shape,
    modifier: Modifier = Modifier,
    slabAlpha: Float = GLASS_FLAT_ALPHA,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.clip(shape).glassSlab(slabAlpha).glassRim(shape), content = content)
}

/** A panel that pops in: opacity plus a short scale spring, for a menu or popup card. */
@Composable
fun PoppingGlassPanel(
    visible: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    slabAlpha: Float = GLASS_FLAT_ALPHA,
    content: @Composable BoxScope.() -> Unit,
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(150), label = "glassAlpha")
    val scale by animateFloatAsState(
        if (visible) 1f else 0.94f,
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "glassScale",
    )
    if (alpha > 0.001f) {
        GlassPanel(
            shape = shape,
            slabAlpha = slabAlpha,
            modifier = modifier.graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            },
            content = content,
        )
    }
}

/** Icon and label colour for content on glass: black or white off the theme's luminance. */
@Composable
fun glassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White
