package com.primebox.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** Where the gear button is on screen, so Settings can grow out of it and shrink back into it. */
object SettingsOrigin {
    var bounds: Rect? = null
}

fun Modifier.settingsOriginTarget(): Modifier = onGloballyPositioned { SettingsOrigin.bounds = it.boundsInRoot() }

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Settings opens as the gear button itself: a rounded shape the size of the gear grows to the full screen
 * (spring, so it overshoots a touch), the page inside unfolding with it. Closing runs it backwards until it is
 * the gear again. [progress] is 0 = the gear, 1 = the full page.
 */
fun Modifier.settingsReveal(progress: () -> Float): Modifier = originReveal({ SettingsOrigin.bounds }, progress)

/** Where the tapped "See all" pill is, so the full list grows out of it and shrinks back into it. */
object SeeAllOrigin {
    var bounds: Rect? = null
}

fun Modifier.seeAllReveal(progress: () -> Float): Modifier = originReveal({ SeeAllOrigin.bounds }, progress)

fun Modifier.originReveal(origin: () -> Rect?, progress: () -> Float): Modifier = graphicsLayer {
    val p = progress()
    val g = origin() ?: Rect(size.width - 44f * density - 16f * density, 40f * density, size.width - 16f * density, 84f * density)
    shape = object : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val left = lerp(g.left, 0f, p)
            val top = lerp(g.top, 0f, p)
            val right = lerp(g.right, size.width, p)
            val bottom = lerp(g.bottom, size.height, p)
            val radius = lerp(minOf(g.width, g.height) / 2f, 0f, p.coerceIn(0f, 1f) * 1.15f).coerceAtLeast(0f)
            return Outline.Rounded(RoundRect(Rect(left, top, right, bottom), CornerRadius(radius)))
        }
    }
    clip = true
    // the page stays solid while the shape shrinks, and only vanishes in the last few percent, once it has reached the gear
    val a = ((p - 0.03f) / 0.22f).coerceIn(0f, 1f)
    alpha = a * a * (3f - 2f * a)
    val s = 0.9f + 0.1f * p.coerceIn(0f, 1f)
    scaleX = s; scaleY = s
    transformOrigin = TransformOrigin(
        ((g.center.x) / size.width).coerceIn(0f, 1f), ((g.center.y) / size.height).coerceIn(0f, 1f)
    )
}
