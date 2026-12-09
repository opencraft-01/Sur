// SplashLogoFlight.kt
//
// The splash-screen move: your logo sits in the middle of the screen, holds while the app comes
// up, then flies to the logo in your top bar, shrinks into it, and the real logo takes over in
// the same frame — no cross-fade, no double image.
//
// This is a standalone, generic port of Mochy Music's ui/launch/LaunchIntro.kt (the flight part
// of it). The app's own version also draws a custom vector mark that morphs from filled to
// outline; here your logo is whatever composable you pass in, so it works for any app.
//
// Dependencies: Compose Foundation + Animation + UI. Nothing else.
// Requires API 31+ for the motion blur; below that the blur silently drops out.

package com.primebox.compose

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────── the tunables
// These are the app's exact numbers.

/** how long the flight takes, start to land */
const val FlightMillis = 660

/**
 * The move curve. Note the driver runs LINEAR and this curve is applied inside the placement
 * maths — that is how the position and the scale get two different curves on one animation.
 */
val MoveEasing = CubicBezierEasing(0.55f, 0f, 0.1f, 1f)

/**
 * The scale curve. It starts earlier than the move curve (0.45 vs 0.55), so the big logo has
 * already shrunk before it starts crossing the screen. Without that lead, a large logo travels
 * the whole width and reads as a zoom, not a flight.
 */
val ScaleEasing = CubicBezierEasing(0.45f, 0f, 0.1f, 1f)

/** blur through the middle of the flight, as a share of the logo's size */
private const val BlurPeakFraction = 0.085f

/** the splash black is fully gone by this point of the flight (0..1) */
private const val BackdropGoneFrom = 0.18f
private const val BackdropGoneTo = 0.7f

/** how long to wait for the top bar's logo to report its position before giving up */
private const val TargetTimeoutMillis = 2_500L

// ─────────────────────────────────────────────────────────────── state

/** the flight plays once per process: a recreated activity must not replay it */
object SplashGate { var played = false }

/** the state, for the top bar logo that lives deep in the home screen */
val LocalLogoFlight = androidx.compose.runtime.staticCompositionLocalOf<LogoFlightState?> { null }

@Stable
class LogoFlightState internal constructor() {
    internal val flight = Animatable(0f)

    /** the top bar logo's box, in root coordinates: where the mark lands */
    var targetBounds by mutableStateOf<Rect?>(null)

    /** the mark has reached the logo; the real logo shows from this frame on */
    var landed by mutableStateOf(false)

    /** everything has settled; the overlay steps out of the way */
    var done by mutableStateOf(SplashGate.played)
        internal set

}

@Composable
fun rememberLogoFlightState(): LogoFlightState = remember { LogoFlightState() }

/**
 * Put this on the logo in your top bar. It reports where it is and stays invisible until the
 * flying logo gets there, then takes over in the same frame.
 */
@Composable
fun Modifier.logoFlightTarget(state: LogoFlightState?): Modifier {
    if (state == null || state.done) return this
    return this
        .onGloballyPositioned { state.targetBounds = it.boundsInRoot() }
        .graphicsLayer { alpha = if (state.landed) 1f else 0f }
}

// ─────────────────────────────────────────────────────────────── the overlay

/**
 * Draws the splash logo on top of [content] and flies it into the target.
 *
 * @param logo your logo, drawn inside a box of [logoSize]. It gets scaled by the flight, so draw
 *        it at that size and let the animation do the rest.
 * @param content the screen behind it (usually your home screen).
 * @param holdMillis how long the logo stands still before it takes off. The app waits for real
 *        readiness signals instead — see `readyToFly` below.
 * @param readyToFly optional: your own readiness signal (data loaded, first composition done…).
 *        The flight waits for both this and the target bounds.
 */
@Composable
fun SplashLogoFlight(
    state: LogoFlightState,
    logoSize: Dp = 120.dp,
    splashColor: Color = Color.Black,
    holdMillis: Long = 350L,
    flightMillis: Int = FlightMillis,
    readyToFly: Boolean = true,
    modifier: Modifier = Modifier,
    logo: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        content()

        if (!state.done) {
            // the splash's colour, fading off the screen underneath
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // swallow taps while the splash is still up
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    }
                    .drawBehind {
                        val backdrop = 1f - smoothstep(BackdropGoneFrom, BackdropGoneTo, state.flight.value)
                        if (backdrop > 0f) drawRect(splashColor.copy(alpha = backdrop))
                    }
            )

            FlyingLogo(state = state, logoSize = logoSize, flightMillis = flightMillis, logo = logo)
        }
    }

    val view = androidx.compose.ui.platform.LocalView.current
    // the flight itself: wait for the target, hold, fly, land
    LaunchedEffect(state) {
        if (state.done) return@LaunchedEffect
        // on the very first run the Home screen is not on stage yet (the profile setup is), so there is no logo to
        // land on: do not wait for one, just let the splash dissolve into the setup page
        if (com.primebox.data.Store.onboarded) {
            withTimeoutOrNull(TargetTimeoutMillis) {
                snapshotFlow { state.targetBounds != null && readyToFly }.first { it }
            }
        }
        // let the screen behind draw its first (heavy) frames while the logo still stands
        kotlinx.coroutines.delay(holdMillis)
        // ...and only take off once the app is drawing smoothly: eight frames in a row that each came in on time.
        // A flight that starts while Home is still being built stutters, which reads as a broken animation.
        val refresh = runCatching {
            (view.context as? android.app.Activity)?.display?.refreshRate
        }.getOrNull()?.takeIf { it > 30f } ?: 60f
        val budgetNanos = (1_000_000_000f / refresh * 1.6f).toLong()
        val waitStart = System.nanoTime()
        var smooth = 0
        var last = 0L
        while (smooth < 8 && System.nanoTime() - waitStart < 2_500_000_000L) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            if (last != 0L && now - last <= budgetNanos) smooth++ else smooth = 0
            last = now
        }
        com.primebox.data.DevLog.log(
            "SPLASH",
            "flight start after " + ((System.nanoTime() - waitStart) / 1_000_000) + " ms of settling, target=" +
                (state.targetBounds?.let { "${it.left.toInt()},${it.top.toInt()} ${it.width.toInt()}x${it.height.toInt()}" } ?: "none")
        )
        state.flight.animateTo(1f, tween(flightMillis, easing = LinearEasing))
        com.primebox.data.DevLog.log("SPLASH", "flight landed")
        state.landed = true
        state.done = true
        SplashGate.played = true
    }
}

/**
 * The logo itself. It is laid out once at a fixed size and then only moved and scaled by a
 * graphicsLayer, so Skia reuses one layer for the whole flight instead of allocating a scratch
 * render target every frame.
 */
@Composable
private fun FlyingLogo(
    state: LogoFlightState,
    logoSize: Dp,
    flightMillis: Int,
    logo: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val basePx = with(density) { logoSize.toPx() }
    val frame = remember { Frame() }

    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    Constraints.fixed(basePx.roundToInt().coerceAtLeast(1), basePx.roundToInt().coerceAtLeast(1))
                )
                val p = placement(
                    t = state.flight.value,
                    width = constraints.maxWidth,
                    height = constraints.maxHeight,
                    basePx = basePx,
                    target = state.targetBounds,
                )
                frame.topLeft = p.origin
                frame.scale = p.scale
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(0, 0)
                }
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = frame.topLeft.x
                translationY = frame.topLeft.y
                scaleX = frame.scale
                scaleY = frame.scale
                // motion blur through the middle of the flight, sharp at both ends
                val blur = BlurPeakFraction * basePx * bell(state.flight.value)
                if (state.targetBounds == null) {
                    // nowhere to land: the mark simply fades away with the splash colour
                    alpha = 1f - smoothstep(0.25f, 0.9f, state.flight.value)
                }
                renderEffect = if (blur > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BlurEffect(blur, blur, TileMode.Decal)
                } else {
                    null
                }
            },
    ) {
        logo()
    }
}

private class Frame {
    var topLeft = Offset.Zero
    var scale = 1f
}

private class Placement(val origin: Offset, val scale: Float)

/** where the logo is and how big, at flight progress [t] */
private fun placement(t: Float, width: Int, height: Int, basePx: Float, target: Rect?): Placement {
    val pivot = Offset(basePx / 2f, basePx / 2f)

    // start: centred on the screen, big
    val startScale = 1f
    val startOrigin = Offset(width / 2f - basePx / 2f, height / 2f - basePx / 2f)

    val endScale: Float
    val endOrigin: Offset
    if (target != null) {
        // fit the logo inside the top bar's logo box, then centre it in that box
        endScale = min(target.width / basePx, target.height / basePx)
        endOrigin = Offset(
            target.left + (target.width - basePx * endScale) / 2f,
            target.top + (target.height - basePx * endScale) / 2f,
        )
    } else {
        // nowhere to land (the top bar never laid out): settle smaller in place
        endScale = startScale * 0.6f
        endOrigin = startOrigin + pivot * (startScale - endScale)
    }

    // scale leads the move, both on their own curves, off a linear driver
    val scale = startScale * (endScale / startScale).pow(ScaleEasing.transform(t))
    val centre = lerp(
        startOrigin + pivot * startScale,
        endOrigin + pivot * endScale,
        MoveEasing.transform(t),
    )
    return Placement(origin = centre - pivot * scale, scale = scale)
}

// ─────────────────────────────────────────────────────────────── helpers

/** 0 at both ends, 1 in the middle, soft all the way — the blur envelope */
private fun bell(x: Float): Float {
    if (x <= 0f || x >= 1f) return 0f
    val s = sin(PI.toFloat() * x)
    return s * s
}

private fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
