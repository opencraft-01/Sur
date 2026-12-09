package com.primebox.compose

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.primebox.compose.backdrop.drawBackdrop
import com.primebox.compose.backdrop.backdrops.layerBackdrop
import com.primebox.compose.backdrop.effects.blur
import com.primebox.compose.backdrop.effects.colorControls
import com.primebox.compose.backdrop.effects.lens
import com.primebox.compose.backdrop.highlight.Highlight
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.primebox.data.Store
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Frosted glass + Liquid glass.
//
//   1. A "source" records everything drawn inside it into ONE GraphicsLayer per frame.
//   2. A "glass surface" re-draws a slice of that layer, translated to line up with what is
//      really behind it, through a RenderEffect:
//        Frosted : gaussian blur            (Android 12+ / API 31)
//        Liquid  : blur + AGSL lens shader  (Android 13+ / API 33): rim bends the backdrop inward,
//                  the centre magnifies slightly, and the rim splits colour (3 texture samples;
//                  1 on low-RAM devices).
//   3. A Material 3 tint, a gradient rim and the content are drawn on top.
// Geometry (path, brush, stroke, blur effect) is cached; only the press-dependent shader effect is
// rebuilt, and only when the press value actually changed.
// Sheets and dialogs live in their own window and use the window-level blur-behind.
// Capability tiers: API 33 Liquid -> API 31 Frosted -> tint-only. Glass off, or a high-contrast
// text setting, gives plain solid surfaces.
// ---------------------------------------------------------------------------

enum class GlassMode {
    Off, Frosted, Liquid;

    companion object {
        fun of(value: Int) = entries.getOrElse(value) { Off }
    }
}

/** The live glass setting; [set] also persists it. */
object GlassPrefs {
    /** The glass blur needs RenderEffect, which only exists from Android 12 (API 31). */
    val supported: Boolean get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

    var mode by mutableStateOf(if (supported) GlassMode.of(Store.glassMode) else GlassMode.Off)
        private set

    fun set(value: GlassMode) {
        if (!supported && value != GlassMode.Off) return
        Store.glassMode = value.ordinal
        mode = value
    }

    /** "Android 11 (Red Velvet Cake)" for the not-eligible message. */
    fun deviceAndroidName(): String {
        val v = android.os.Build.VERSION.RELEASE
        val name = when (android.os.Build.VERSION.SDK_INT) {
            21, 22 -> "Lollipop"
            23 -> "Marshmallow"
            24, 25 -> "Nougat"
            26, 27 -> "Oreo"
            28 -> "Pie"
            29 -> "Quince Tart"
            30 -> "Red Velvet Cake"
            else -> null
        }
        return if (name != null) "Android $name ($v)" else "Android $v"
    }
}

val LocalGlassMode = compositionLocalOf { GlassMode.Off }

/** True when the system asked for no animations: springs snap, nothing stretches. */
val LocalReduceMotion = compositionLocalOf { false }

/** Bottom space the floating dock covers, so lists can leave room for it. */
val LocalBarInset = compositionLocalOf { 0.dp }

/** High-contrast text is the closest Android has to "reduce transparency": go solid. */
@Composable
fun rememberAccessibleGlassMode(requested: GlassMode): GlassMode {
    val context = LocalContext.current
    val highContrast = remember(context) {
        runCatching {
            Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
        }.getOrDefault(false)
    }
    return if (highContrast) GlassMode.Off else requested
}

/** "Remove animations" (animator duration scale 0) means reduce motion. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

private object GlassEnv {
    private var lowEnd: Boolean? = null
    fun isLowEnd(context: Context): Boolean = lowEnd ?: runCatching {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    }.getOrDefault(false).also { lowEnd = it }
}

/**
 * Finger state of a glass element: whether it is held, where, and the spring-animated 0..1 press
 * amount that drives the swell (scale, deeper lens, zoomed backdrop, light under the finger).
 * [pressOverride] lets another value (like "the pill is moving") drive the same visuals and
 * [follow] borrows the finger position of another element.
 */
@Stable
class GlassTouch {
    internal var down by mutableStateOf(false)
    internal var pos by mutableStateOf(Offset.Unspecified)
    internal var anim: State<Float>? = null
    internal var pressOverride: State<Float>? = null
    internal var follow: GlassTouch? = null

    val press: Float get() = pressOverride?.value ?: anim?.value ?: 0f
    val finger: Offset get() = follow?.pos ?: pos
}

@Composable
fun rememberGlassTouch(): GlassTouch = remember { GlassTouch() }

/**
 * Makes the element swell under a finger and spring back with a little overshoot (damping 0.55,
 * stiffness 500). It watches touches on the Initial pass without consuming them, so buttons and
 * drag handlers inside keep working. Put it before [glassSurface] in the chain.
 */
fun Modifier.liquidTouch(touch: GlassTouch, pressedScale: Float = 1.12f): Modifier = composed {
    val reduce = LocalReduceMotion.current
    touch.anim = animateFloatAsState(
        targetValue = if (touch.down) 1f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 500f),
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

/**
 * What a [glassSource] records. The glass itself is the real liquid-glass engine: Kyant0/backdrop
 * (Apache-2.0, vendored in [com.primebox.compose.backdrop] as BitChord ships it): the source is recorded
 * into one layer, and every surface re-draws its slice through blur + vibrancy + an AGSL lens
 * (refraction with depth and chromatic dispersion) and a directional highlight rim.
 */
@Stable
class GlassState internal constructor(internal val backdrop: com.primebox.compose.backdrop.backdrops.LayerBackdrop)

@Composable
fun rememberGlassState(): GlassState {
    val layer = rememberGraphicsLayer()
    val backdrop = com.primebox.compose.backdrop.backdrops.rememberLayerBackdrop(layer)
    return remember(backdrop) { GlassState(backdrop) }
}

/** Marks the content glass surfaces should see through. Glass must not sit inside its own source. */
fun Modifier.glassSource(state: GlassState): Modifier = composed {
    val mode = LocalGlassMode.current
    if (mode == GlassMode.Off || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) this
    else this.layerBackdrop(state.backdrop)
}

/** Resolution the backdrop is processed at: well under half the pixels is invisible under the blur. */
private const val BACKDROP_SCALE = 0.4f

/**
 * Turns this element into a glass pane over [state]'s source.
 *
 * Liquid (Android 13+): colour vibrancy, blur, lens refraction with depth and dispersion, tint,
 * highlight rim. Frosted (Android 12+): vibrancy, blur, tint, hairline rim. Off: [fallback].
 * [tint]/[tintAlpha] is the milky layer, [touch] lights the pane under a finger.
 */
fun Modifier.glassSurface(
    state: GlassState,
    shape: Shape,
    fallback: Color,
    tint: Color,
    rim: Color,
    tintAlpha: Float = 0.38f,
    blur: Dp = 20.dp,
    touch: GlassTouch? = null,
    zoom: Float = 0.12f,
    lensCenter: Float = 1f,
    rimWidth: Dp = 1.2.dp,
    diagonalRim: Boolean = false,
    lensDepth: Dp = 24.dp,
    lensStrength: Dp = 24.dp
): Modifier = composed {
    val mode = LocalGlassMode.current
    val api = Build.VERSION.SDK_INT
    if (mode == GlassMode.Off) return@composed this.background(fallback, shape)
    if (api < Build.VERSION_CODES.S) return@composed this.background(fallback.copy(alpha = 0.9f), shape)

    val density = LocalDensity.current
    val context = LocalContext.current
    val lowEnd = remember { GlassEnv.isLowEnd(context) }
    val liquid = mode == GlassMode.Liquid && api >= Build.VERSION_CODES.TIRAMISU &&
        shape is androidx.compose.foundation.shape.CornerBasedShape
    val scale = if (lowEnd) 0.3f else BACKDROP_SCALE
    // liquid glass keeps the blur light so the lens has something to bend; frosted blurs more
    val blurPx = with(density) { (if (liquid) minOf(blur.value, 18f) else blur.value).dp.toPx() } * scale
    val lensHeight = with(density) { lensDepth.toPx() } * scale
    val lensAmount = with(density) { lensStrength.toPx() } * scale

    this.drawBackdrop(
        backdrop = state.backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1.5f)
            blur(blurPx)
            if (liquid) {
                lens(
                    refractionHeight = lensHeight,
                    refractionAmount = lensAmount,
                    depthEffect = true,
                    chromaticAberration = !lowEnd
                )
            }
        },
        highlight = if (liquid) ({ Highlight.Default }) else null,
        shadow = null,
        onDrawSurface = {
            val press = touch?.press ?: 0f
            drawRect(color = tint.copy(alpha = tintAlpha * (1f - 0.45f * press)), size = size)
            val finger = touch?.finger ?: Offset.Unspecified
            if (press > 0.01f && finger.isSpecified) {
                val r = minOf(size.width, size.height) * 0.9f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.30f * press), Color.Transparent),
                        center = finger, radius = r
                    ),
                    radius = r, center = finger
                )
            }
        },
        backdropScale = scale
    ).then(if (rim.alpha > 0.01f) Modifier.border(0.8.dp, rim, shape) else Modifier)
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
fun glassSheetColor(base: Color): Color {
    if (LocalGlassMode.current == GlassMode.Off) return base
    val context = LocalContext.current
    // A sheet lives in its own window. It may be see-through only when the system really blurs what is
    // behind that window; without cross-window blur a clear sheet just shows the page's text through it.
    val blurs = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching {
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).isCrossWindowBlurEnabled
        }.getOrDefault(false)
    }
    return base.copy(alpha = if (blurs) 0.80f else 0.97f)
}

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

/** Raised when someone tries to switch the glass effect on from a phone older than Android 12. */
object GlassNotice {
    var show by mutableStateOf(false)
}

@Composable
fun GlassNotEligibleDialog() {
    if (!GlassNotice.show) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { GlassNotice.show = false },
        title = { androidx.compose.material3.Text("You are not eligible for this") },
        text = {
            androidx.compose.material3.Text(
                "You are running on ${GlassPrefs.deviceAndroidName()}. The glass effect needs Android 12 or newer. Please update your software."
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { GlassNotice.show = false }) {
                androidx.compose.material3.Text("OK")
            }
        }
    )
}
