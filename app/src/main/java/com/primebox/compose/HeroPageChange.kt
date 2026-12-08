// HeroPageChange.kt
//
// ONLY the home hero card's change animation — the card sliding / wiping from one page to
// the next (the next card comes in from the right). Nothing else: no scrim, no colour glow,
// no video, no gacha. This is the same motion Mochy Music uses, extracted from
// ui/component/PageWipe.kt + the pager wiring in ui/component/HeroCarousel.kt.
//
// Dependencies: Compose Foundation + UI only. You supply the page content.
//
// Change the package to your own.

package com.primebox.compose

import android.graphics.Shader
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

// ─────────────────────────────────────────────────────────────── the tunables
// These are the exact numbers the app ships with.

/** how far the media travels while it crossfades, as a share of the page width */
const val HeroMediaTravel = 0.18f
/** the text travels further than the media, so two titles never sit on top of each other */
const val HeroTextTravel = 0.42f
/** width of the wipe's soft edge, as a share of the page */
private const val WipeFeather = 0.55f
/** how far the outgoing page's fade trails the incoming page's edge */
private const val WipeTrail = 0.25f
/** how far right of the page the wipe's circle sits when a finger is on the card */
private const val WipeCurveReach = 0.6f
/** the floor the curve eases down to, so an auto advance keeps a straight edge */
private const val WipeFlat = 0.04f
/** below / above these distances a page is settled / hidden outright */
private const val WipeSettled = 0.001f
private const val WipeHidden = 0.999f

/** blur a page carries when it is a whole page away from settled */
val HeroSwitchBlur = 18.dp
/** the auto advance: 1.15 s slide, then 5.5 s of hold */
const val HeroSlideMillis = 1150
const val HeroAdvanceMillis = 5500L
val HeroSlideEasing = CubicBezierEasing(0.32f, 0f, 0.15f, 1f)
/** how long the curve takes to bow in / straighten out when a finger lands / lifts */
private const val CurveMillis = 260

// ─────────────────────────────────────────────────────────────── the component

/**
 * The hero card with its change animation.
 *
 * @param pageCount how many cards.
 * @param content your page. Draw the cover and the text; call
 *        `Modifier.heroMediaDrift(pageOffset)` on the cover and
 *        `Modifier.heroTextDrift(pageOffset)` on the text block so they get the parallax.
 */
@Composable
fun HeroPageChange(
    pager: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
    autoAdvance: Boolean = true,
    slideMillis: Int = HeroSlideMillis,
    advanceMillis: Long = HeroAdvanceMillis,
    beyondViewportPageCount: Int = 0,
    key: ((page: Int) -> Any)? = null,
    content: @Composable (page: Int, pageOffset: () -> Float) -> Unit,
) {
    // A finger on the card bows the wipe's edge; an auto advance keeps it straight.
    // This is a state animation, not a raw read, so grabbing a card mid advance eases the
    // curve over 260 ms instead of snapping the geometry in one frame.
    var userSwipe by remember { mutableStateOf(false) }
    LaunchedEffect(pager.isScrollInProgress) {
        if (pager.isScrollInProgress) userSwipe = true else userSwipe = false
    }
    val curve by animateFloatAsState(
        targetValue = if (userSwipe) 1f else 0f,
        animationSpec = tween(CurveMillis),
        label = "heroWipeCurve",
    )

    // The auto advance. It must NOT be keyed on the scroll state: its own animateScrollToPage flips
    // isScrollInProgress, which would cancel the very animation it just started and leave the pager
    // half way (then snapping back). It is keyed on the settled page instead, and skips a turn while
    // a finger is down.
    if (autoAdvance && pageCount > 1) {
        LaunchedEffect(pager.settledPage, pageCount) {
            while (true) {
                delay(advanceMillis)
                if (pager.isScrollInProgress) continue
                pager.animateScrollToPage(
                    page = (pager.settledPage + 1) % pageCount,
                    animationSpec = tween(slideMillis, easing = HeroSlideEasing),
                )
            }
        }
    }

    HorizontalPager(
        state = pager,
        modifier = modifier.fillMaxSize(),
        beyondViewportPageCount = beyondViewportPageCount,
        key = key,
    ) { page ->
        HeroPage(
            pageOffset = { pager.heroOffsetOf(page) },
            curve = { curve },
            content = { content(page, { pager.heroOffsetOf(page) }) },
        )
    }
}

/** signed distance of [page] from the settled position: 0 on screen, +1 one page to the right */
private fun PagerState.heroOffsetOf(page: Int): Float =
    (page - currentPage) - currentPageOffsetFraction

@Composable
private fun HeroPage(
    pageOffset: () -> Float,
    curve: () -> Float,
    content: @Composable BoxScope.() -> Unit,
) {
    val blurPx = with(LocalDensity.current) { HeroSwitchBlur.toPx() }
    val pageLayer = rememberGraphicsLayer()
    val edge = remember { WipeEdge() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val d = pageOffset()
                // the pager slides every page by d * width; this cancels it exactly, so the cards stay put and the
                // wipe alone does the changing (Mochy's PageWipe.kt: translationX = -d * size.width). Without it the
                // incoming card slides in from the side and leaves a black gap behind the fading one.
                translationX = -d * size.width
                // a whole page away it is entirely behind its neighbour: draw nothing
                alpha = if (abs(d) >= WipeHidden) 0f else 1f
            },
    ) {
        // The page itself. While the wipe is active its drawing is captured into a layer so
        // it can be redrawn masked and blurred by the sibling below.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .drawWithContent {
                    if (edge.update(pageOffset(), size, curve(), blurPx)) {
                        pageLayer.record { this@drawWithContent.drawContent() }
                    } else {
                        drawContent()   // settled page: plain draw, no layer, no cost
                    }
                },
            content = content,
        )

        // A sibling of the recorded page, never inside it, so the recording can't contain itself.
        WipeCopy(pageLayer = pageLayer, pageOffset = pageOffset, curve = curve, blurPx = blurPx)
    }
}

// ─────────────────────────────────────────────────────────────── the wipe geometry

/**
 * Where the wipe's edge sits on one page, recomputed every frame it moves.
 *
 * The edge is a circle whose centre is off to the right of the page. [inner] is opaque and
 * [outer] is gone; the ring between them is the feather, drawn as a radial gradient.
 */
private class WipeEdge {
    var incoming = false
    var centerX = 0f
    var centerY = 0f
    var inner = 0f
    var outer = 0f

    /**
     * @return true while the wipe changes anything about this page, so the caller knows to
     *         record a layer. False when the page looks the same as a plain draw.
     */
    fun update(d: Float, size: Size, curve: Float, blurPx: Float): Boolean {
        val a = abs(d)
        if (a < WipeSettled || a >= WipeHidden) return false

        val w = size.width
        val feather = w * WipeFeather

        // Both pages of the pair agree on where the edge is. Progress runs 0 → 1 as the
        // right hand page takes over, whichever way the swipe goes.
        val progress = if (d > 0f) 1f - d else -d

        // The curve pushes the circle's centre further right, flattening the arc.
        val off = w * WipeCurveReach / curve.coerceIn(WipeFlat, 1f)
        centerX = w + off
        centerY = size.height / 2f

        // From "the incoming page's feather just touches the right edge" to "it is opaque
        // over the far corner".
        val from = off - feather
        val to = hypot(centerX, centerY)
        val r = from + (to - from) * progress

        incoming = d > 0f
        if (incoming) {
            inner = r
            outer = r + feather
        } else {
            // the outgoing page's fade trails the incoming edge by a quarter feather
            inner = r - feather * WipeTrail
            outer = inner + feather
        }

        // the farthest point from the centre is the left corners, the nearest the right edge
        val erases = if (incoming) inner < to else outer > off
        return erases || a * blurPx > 0.5f
    }
}

// Smoothstep across the feather instead of a straight ramp: a linear ramp leaves a visible
// crease where the soft edge meets the solid part.
private val FeatherEase = floatArrayOf(0f, 0.104f, 0.352f, 0.648f, 0.896f, 1f)

@Composable
private fun WipeCopy(
    pageLayer: GraphicsLayer,
    pageOffset: () -> Float,
    curve: () -> Float,
    blurPx: Float,
) {
    val edge = remember { WipeEdge() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val a = abs(pageOffset())
                val r = if (a < WipeSettled || a >= WipeHidden) 0f else a * blurPx
                renderEffect = if (r > 0.5f && android.os.Build.VERSION.SDK_INT >= 31) {
                    android.graphics.RenderEffect
                        .createBlurEffect(r, r, Shader.TileMode.CLAMP)
                        .asComposeRenderEffect()
                } else {
                    null
                }
                // needed because the mask erases with a blend mode
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                if (!edge.update(pageOffset(), size, curve(), blurPx)) return@drawWithContent

                val w = size.width
                val h = size.height
                val halfH = h / 2f

                // the first column a circle of this radius covers from top to bottom
                fun fullyInside(radius: Float): Float =
                    if (radius > halfH) min(w, edge.centerX - sqrt(radius * radius - halfH * halfH))
                    else w

                val left: Float
                val right: Float
                val maskLeft: Float
                val maskRight: Float
                if (edge.incoming) {
                    // nothing of it left of the outer circle; solid where the inner one spans the height
                    left = (edge.centerX - edge.outer).coerceAtLeast(0f)
                    right = w
                    maskLeft = left
                    maskRight = fullyInside(edge.inner)
                } else {
                    // gone where the inner circle spans the height; untouched left of the outer one
                    left = 0f
                    right = fullyInside(edge.inner)
                    maskLeft = (edge.centerX - edge.outer).coerceAtLeast(0f)
                    maskRight = right
                }
                if (right <= left) return@drawWithContent

                clipRect(left, 0f, right, h) { drawLayer(pageLayer) }

                // only the feather band needs the gradient
                if (maskRight > maskLeft) {
                    val s = (edge.inner / edge.outer).coerceIn(0f, 0.999f)
                    val stops = Array(FeatherEase.size) { i ->
                        val t = i / (FeatherEase.size - 1f)
                        (s + (1f - s) * t) to lerp(
                            if (edge.incoming) Color.Transparent else Color.Black,
                            if (edge.incoming) Color.Black else Color.Transparent,
                            FeatherEase[i],
                        )
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            *stops,
                            center = Offset(edge.centerX, edge.centerY),
                            radius = edge.outer,
                        ),
                        topLeft = Offset(maskLeft, 0f),
                        size = Size(maskRight - maskLeft, h),
                        blendMode = BlendMode.DstOut,
                    )
                }
            }
    )
}

// ─────────────────────────────────────────────────────────────── the parallax

/**
 * Put this on the cover. It slides a little and scales up, so it settles out of a small
 * push-in instead of sliding flat with the page.
 */
fun Modifier.heroMediaDrift(pageOffset: () -> Float): Modifier = graphicsLayer {
    val d = pageOffset().coerceIn(-1f, 1f)
    val scale = 1f + 2f * HeroMediaTravel * abs(d)
    scaleX = scale
    scaleY = scale
    translationX = d * size.width * HeroMediaTravel
}

/**
 * Put this on the title block. It travels further than the cover and is gone by about half
 * a page, so the outgoing and incoming titles are never on screen together.
 */
fun Modifier.heroTextDrift(pageOffset: () -> Float): Modifier = graphicsLayer {
    val d = pageOffset()
    translationX = d * size.width * (HeroTextTravel + HeroMediaTravel)
    alpha = (1f - abs(d) * 1.9f).coerceIn(0f, 1f)
}
