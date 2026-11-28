package com.primebox.compose

import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.primebox.data.Store

// ---------------------------------------------------------------------------
// Frosted glass + Liquid glass.
//
// How it really works (no fake translucency):
//   1. A "source" records everything drawn inside it into a GraphicsLayer.
//   2. A "glass surface" draws that recorded layer again, offset so it lines up with what is
//      behind the surface, through a RenderEffect:
//        Frosted : gaussian blur            (Android 12+ / API 31)
//        Liquid  : blur + AGSL lens shader  (Android 13+ / API 33): the rim of the surface
//                  bends the content behind it, splits colour slightly (dispersion) and
//                  carries a specular highlight, like a drop of liquid glass.
//   3. A Material 3 tint and a hairline rim are drawn on top, then the content.
// Sheets and dialogs live in their own window, so they use the window-level blur-behind.
// Below the needed API level the surface falls back to a mostly opaque Material 3 colour.
// ---------------------------------------------------------------------------

enum class GlassMode {
    Off, Frosted, Liquid;

    companion object {
        fun of(value: Int) = entries.getOrElse(value) { Off }
    }
}

/** The live glass setting; [set] also persists it. */
object GlassPrefs {
    var mode by mutableStateOf(GlassMode.of(Store.glassMode))
        private set

    fun set(value: GlassMode) {
        Store.glassMode = value.ordinal
        mode = value
    }
}

val LocalGlassMode = compositionLocalOf { GlassMode.Off }

/** Bottom space the floating dock covers, so lists can leave room for it. */
val LocalBarInset = compositionLocalOf { 0.dp }

/**
 * Finger state of a glass element: whether it is held, where, and the spring-animated 0..1 press
 * amount that drives the Apple-style swell (scale, deeper lens, zoomed backdrop, light under the finger).
 */
@Stable
class GlassTouch {
    internal var down by mutableStateOf(false)
    internal var pos by mutableStateOf(Offset.Unspecified)
    internal var anim: State<Float>? = null
    val press: Float get() = anim?.value ?: 0f
}

@Composable
fun rememberGlassTouch(): GlassTouch = remember { GlassTouch() }

/**
 * Makes the element swell under a finger and spring back with a little overshoot. It watches
 * touches on the Initial pass without consuming them, so buttons inside keep working.
 * Put it before [glassSurface] in the chain.
 */
fun Modifier.liquidTouch(touch: GlassTouch, pressedScale: Float = 1.10f): Modifier = composed {
    touch.anim = animateFloatAsState(
        targetValue = if (touch.down) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 320f),
        label = "glassPress"
    )
    this
        .graphicsLayer {
            val s = 1f + (pressedScale - 1f) * touch.press
            scaleX = s
            scaleY = 1f + (s - 1f) * 0.85f
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touch.pos = first.position
                touch.down = true
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.firstOrNull { it.id == first.id }?.let { touch.pos = it.position }
                } while (event.changes.any { it.pressed })
                touch.down = false
            }
        }
}

/** What a [glassSource] recorded, and where it sits on screen. */
@Stable
class GlassState {
    internal var layer: GraphicsLayer? = null
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassState(): GlassState = remember { GlassState() }

/** Marks the content glass surfaces should see through. Glass must not sit inside its own source. */
fun Modifier.glassSource(state: GlassState): Modifier = composed {
    val mode = LocalGlassMode.current
    if (mode == GlassMode.Off || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@composed this
    val layer = rememberGraphicsLayer()
    state.layer = layer
    this
        .onGloballyPositioned { state.origin = it.positionInRoot() }
        .drawWithContent {
            layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                this@drawWithContent.drawContent()
            }
            drawLayer(layer)
        }
}

private const val LIQUID_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bend;
uniform float press;

half4 main(float2 p) {
    float2 h = size * 0.5;
    float2 c = p - h;
    float r = min(radius, min(h.x, h.y));
    float2 q = abs(c) - (h - float2(r));
    float outside = length(max(q, float2(0.0)));
    float sd = outside + min(max(q.x, q.y), 0.0) - r;
    float depth = -sd;
    float t = clamp(1.0 - depth / bend, 0.0, 1.0);
    float lens = t * t;

    float2 g;
    if (q.x > 0.0 || q.y > 0.0) {
        g = max(q, float2(0.0)) / max(outside, 0.001);
    } else if (q.x > q.y) {
        g = float2(1.0, 0.0);
    } else {
        g = float2(0.0, 1.0);
    }
    float2 n = g * sign(c);

    float2 off = -n * lens * bend * (0.55 + 0.25 * press);
    float2 lo = size - float2(1.0);
    half4 mid = content.eval(clamp(p + off, float2(0.0), lo));
    half red = content.eval(clamp(p + off * (1.06 + 0.06 * press), float2(0.0), lo)).r;
    half blue = content.eval(clamp(p + off * (0.94 - 0.03 * press), float2(0.0), lo)).b;
    half3 col = half3(red, mid.g, blue);

    float light = 0.5 + 0.5 * dot(n, normalize(float2(-0.6, -0.8)));
    float spec = pow(t, 3.0) * light;
    col = col * half(1.0 + 0.10 * lens) + half3(half(spec * 0.22));
    return half4(clamp(col, half3(0.0), half3(1.0)), mid.a);
}
"""

/**
 * Turns this element into a glass pane over [state]'s source.
 *
 * [tint] is the Material 3 colour laid over the blur ([tintAlpha] controls how milky it is) and
 * [rim] the hairline edge. With glass off it is simply [fallback] filling [shape].
 */
fun Modifier.glassSurface(
    state: GlassState,
    shape: Shape,
    fallback: Color,
    tint: Color,
    rim: Color,
    tintAlpha: Float = 0.38f,
    blur: Dp = 22.dp,
    touch: GlassTouch? = null
): Modifier = composed {
    val mode = LocalGlassMode.current
    val api = Build.VERSION.SDK_INT
    if (mode == GlassMode.Off) return@composed this.background(fallback, shape)
    if (api < Build.VERSION_CODES.S) return@composed this.background(fallback.copy(alpha = 0.9f), shape)

    val density = LocalDensity.current
    val glassLayer = rememberGraphicsLayer()
    var pos by remember { mutableStateOf(Offset.Zero) }
    val liquid = mode == GlassMode.Liquid && api >= Build.VERSION_CODES.TIRAMISU
    val shader = remember(liquid) { if (liquid) RuntimeShader(LIQUID_AGSL) else null }
    val blurPx = with(density) { blur.toPx() }

    this
        .onGloballyPositioned { pos = it.positionInRoot() }
        .drawWithContent {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = outline.toPath()
            val press = touch?.press ?: 0f
            val source = state.layer
            if (source != null && size.width > 0f && size.height > 0f) {
                glassLayer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                    // pressing zooms the backdrop under the glass, like a magnifying drop
                    val zoom = 1f + 0.12f * press
                    withTransform({ scale(zoom, zoom, pivot = Offset(size.width / 2f, size.height / 2f)) }) {
                        translate(state.origin.x - pos.x, state.origin.y - pos.y) { drawLayer(source) }
                    }
                }
                val blurEffect = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                glassLayer.renderEffect = if (shader != null) {
                    val minSide = minOf(size.width, size.height)
                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("radius", minSide / 2f)
                    shader.setFloatUniform("bend", minOf(minSide * 0.34f, 18.dp.toPx()) * (1f + 0.5f * press))
                    shader.setFloatUniform("press", press)
                    AndroidRenderEffect.createChainEffect(
                        AndroidRenderEffect.createRuntimeShaderEffect(shader, "content"),
                        blurEffect
                    ).asComposeRenderEffect()
                } else {
                    blurEffect.asComposeRenderEffect()
                }
                clipPath(path) { drawLayer(glassLayer) }
            }
            drawPath(path, tint.copy(alpha = tintAlpha * (1f - 0.45f * press)))
            val finger = touch?.pos ?: Offset.Unspecified
            if (press > 0.01f && finger.isSpecified) {
                // soft light that follows the finger across the glass
                clipPath(path) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.30f * press), Color.Transparent),
                            center = finger,
                            radius = minOf(size.width, size.height) * 0.9f
                        ),
                        radius = minOf(size.width, size.height) * 0.9f,
                        center = finger
                    )
                }
            }
            drawPath(path, rim.copy(alpha = (rim.alpha * (1f + 0.8f * press)).coerceAtMost(1f)), style = Stroke(width = 1.dp.toPx()))
            drawContent()
        }
}

private fun Outline.toPath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}

/**
 * Blurs whatever is behind the current dialog / bottom-sheet window (Android 12+, when the
 * device allows cross-window blur). Call it from inside the sheet's content.
 */
@Composable
fun GlassWindowBlur(radius: Dp = 28.dp) {
    val mode = LocalGlassMode.current
    val view = LocalView.current
    val px = with(LocalDensity.current) { radius.roundToPx() }
    DisposableEffect(mode, view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (mode != GlassMode.Off && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = px }
            window.setBackgroundBlurRadius(px)
        }
        onDispose { }
    }
}

/** Container colour for sheets: opaque normally, see-through in glass mode so the blur shows. */
@Composable
fun glassSheetColor(base: Color): Color =
    if (LocalGlassMode.current == GlassMode.Off) base else base.copy(alpha = 0.72f)

/** Top-bar colours: see-through in glass mode so the pane behind shows, stock otherwise. */
@Composable
fun glassBarColors(): androidx.compose.material3.TopAppBarColors =
    if (LocalGlassMode.current != GlassMode.Off) {
        androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent
        )
    } else {
        androidx.compose.material3.TopAppBarDefaults.topAppBarColors()
    }

/** A full-width bar surface: glass over [state]'s source, plain `surface` when glass is off. */
fun Modifier.glassBar(state: GlassState): Modifier = composed {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    glassSurface(
        state = state,
        shape = androidx.compose.ui.graphics.RectangleShape,
        fallback = scheme.surface,
        tint = scheme.surface,
        rim = Color.Transparent,
        tintAlpha = 0.45f,
        blur = 20.dp
    )
}
