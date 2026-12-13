/*
 * BitChord transport buttons — standalone port.
 *
 * Original: https://github.com/kushagrasinghx/BitChord  (GPL-3.0)
 * Taken from: sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/
 *             PlayerControls.kt        -> TransportRow + TransportGlyph
 *             ExpandedPlayPauseMotion.kt -> play/pause morph + press disc
 *             PlayerSkipMotion.kt      -> previous/next conveyor + press disc
 *
 * Everything below is the same code with the project's own dependencies swapped
 * for plain Compose ones, so it compiles in any Jetpack Compose (Android) module:
 *
 *   Res.drawable.ic_player_*   -> ImageVectors built from the very same path data
 *                                 as the four XML drawables (see ICONS below)
 *   rememberIsForeground()     -> the `active` parameter
 *   PlayerSettings.reduceAnimation -> the `reduceMotion` parameter
 *   rememberHaptics()/Haptic   -> the `onHaptic` callback
 *   stringResource(...)        -> plain English content descriptions
 *
 * Nothing else in the animation was changed: the numbers in SkipMotion and
 * ExpandedPlayPauseSpec, the path splitting, the spring and the Hermite easing
 * are exactly the originals.
 *
 * Change the package line to match your app.
 */
package com.primebox.compose

import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.isFinished
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.first

// ---------------------------------------------------------------------------
// ICONS — same 960x960 path data as ic_player_play/pause/next/previous.xml
// ---------------------------------------------------------------------------

private const val PLAY_PATH =
    "M406.6,242.0 L699.6,433.1 A56,56 0 0 1 699.6,526.9 L406.6,718.0 A56,56 0 0 1 320.0,671.0 L320.0,289.0 A56,56 0 0 1 406.6,242.0 Z"

private const val PAUSE_PATH =
    "M325,240 L405,240 A40,40 0 0 1 445,280 L445,680 A40,40 0 0 1 405,720 L325,720 A40,40 0 0 1 285,680 L285,280 A40,40 0 0 1 325,240 Z M555,240 L635,240 A40,40 0 0 1 675,280 L675,680 A40,40 0 0 1 635,720 L555,720 A40,40 0 0 1 515,680 L515,280 A40,40 0 0 1 555,240 Z"

private const val NEXT_PATH =
    "M144.5,207.9 L462.0,434.4 A56,56 0 0 1 462.0,525.6 L144.5,752.1 A56,56 0 0 1 55.9,706.5 L55.9,253.5 A56,56 0 0 1 144.5,207.9 Z M563.7,207.9 L881.3,434.4 A56,56 0 0 1 881.3,525.6 L563.7,752.1 A56,56 0 0 1 475.2,706.5 L475.2,253.5 A56,56 0 0 1 563.7,207.9 Z"

private const val PREVIOUS_PATH =
    "M814.2,207.9 L496.7,434.4 A56,56 0 0 0 496.7,525.6 L814.2,752.1 A56,56 0 0 0 902.7,706.5 L902.7,253.5 A56,56 0 0 0 814.2,207.9 Z M398.3,207.9 L80.7,434.4 A56,56 0 0 0 80.7,525.6 L398.3,752.1 A56,56 0 0 0 486.8,706.5 L486.8,253.5 A56,56 0 0 0 398.3,207.9 Z"

private fun glyphVector(widthDp: Float, heightDp: Float, pathData: String): ImageVector =
    ImageVector.Builder(
        defaultWidth = widthDp.dp,
        defaultHeight = heightDp.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
    ).addPath(
        pathData = addPathNodes(pathData) ?: emptyList(),
        fill = SolidColor(Color.White),
    ).build()

/** 24dp viewport glyph, like ic_player_play.xml. */
val IcPlayerPlay: ImageVector by lazy { glyphVector(24f, 24f, PLAY_PATH) }

/** 24dp viewport glyph, like ic_player_pause.xml. */
val IcPlayerPause: ImageVector by lazy { glyphVector(24f, 24f, PAUSE_PATH) }

/** 40dp viewport glyph, like ic_player_next.xml. */
val IcPlayerNext: ImageVector by lazy { glyphVector(40f, 40f, NEXT_PATH) }

/** 40dp viewport glyph, like ic_player_previous.xml. */
val IcPlayerPrevious: ImageVector by lazy { glyphVector(40f, 40f, PREVIOUS_PATH) }

/** Which buzz a tap asked for; map it to your own haptics. */
enum class TransportHaptic { Play, Pause, SkipNext, SkipPrevious }

// ---------------------------------------------------------------------------
// TRANSPORT ROW — previous, play/pause, next
// ---------------------------------------------------------------------------

/**
 * Previous, play/pause, next.
 *
 * [compact] is the landscape player on a phone, where the portrait player's
 * 100dp play target is a third of the window's height on its own.
 */
@Composable
fun TransportRow(
    isPlaying: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean = false,
    compact: Boolean = false,
    /** False while the row is off screen or a sheet covers it. */
    animationsActive: Boolean = true,
    /** Accessibility: skips every morph and the press discs. */
    reduceMotion: Boolean = false,
    onHaptic: (TransportHaptic) -> Unit = {},
) {
    val playSize = if (compact) 58.dp else 74.dp
    val playTouch = if (compact) 76.dp else 92.dp
    val skipSize = if (compact) 44.dp else PLAYER_SKIP_ICON_SIZE
    val previousMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceMotion)
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceMotion)
    val playPauseMotion = rememberExpandedPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading,
        reduceMotion = reduceMotion,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        // SpaceAround, not SpaceEvenly: the outer margins take half a gap, so
        // the three buttons spread a little further apart from each other.
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // nothing before / after this episode: the button is not drawn (it keeps its place so play stays centred)
        Box(Modifier.alpha(if (previousEnabled) 1f else 0f)) {
        TransportGlyph(
            icon = IcPlayerPrevious,
            contentDescription = "Previous",
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onPrevious,
            enabled = previousEnabled,
            onHaptic = { onHaptic(TransportHaptic.SkipPrevious) },
            skipMotion = previousMotion,
            skipPrevious = true,
        )
        }
        if (isLoading) {
            // Same footprint as the play/pause target — a smaller box here
            // would shunt everything below it on every load.
            Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(if (compact) 30.dp else 38.dp),
                )
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) IcPlayerPause else IcPlayerPlay,
                contentDescription = if (isPlaying) "Pause" else "Play",
                size = playSize,
                touchSize = playTouch,
                onClick = onPlayPause,
                onHaptic = { onHaptic(if (isPlaying) TransportHaptic.Pause else TransportHaptic.Play) },
                playPauseMotion = playPauseMotion,
            )
        }
        Box(Modifier.alpha(if (nextEnabled) 1f else 0f)) {
        TransportGlyph(
            icon = IcPlayerNext,
            contentDescription = "Next",
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onNext,
            enabled = nextEnabled,
            onHaptic = { onHaptic(TransportHaptic.SkipNext) },
            skipMotion = nextMotion,
        )
        }
    }
}

/** The skip glyphs' width, and their touch box, beside the larger play button. */
private val PLAYER_SKIP_ICON_SIZE = 53.dp
private val PLAYER_SKIP_TOUCH_SIZE = 53.dp

/** Draw-only diameter shared by expanded playback controls; hit targets stay unchanged. */
private val PLAYER_PRESS_CIRCLE_DIAMETER = 60.dp

/**
 * The skip glyphs are drawn a little flatter than they are wide, so the pair
 * reads lower and longer next to the play button without losing any width.
 */
private const val PLAYER_SKIP_HEIGHT_SCALE = 0.85f

/**
 * Transport glyphs. The circular clip belongs on the touch target, never on the
 * [Icon] — clipping the icon itself shaves the corners off wide glyphs.
 */
@Composable
private fun TransportGlyph(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    touchSize: Dp = size,
    onClick: () -> Unit,
    enabled: Boolean = true,
    onHaptic: () -> Unit = {},
    /** Vertical squash of the glyph alone; its width and touch box are untouched. */
    heightScale: Float = 1f,
    skipMotion: PlayerSkipMotion? = null,
    skipPrevious: Boolean = false,
    playPauseMotion: ExpandedPlayPauseMotion? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    // Faded rather than hidden: the row keeps its shape at the ends of a queue.
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.3f,
        label = "transportAlpha",
    )
    Box(
        modifier = Modifier
            .size(touchSize)
            .then(
                if (skipMotion != null) Modifier.playerSkipPressCircle(
                    motion = skipMotion,
                    interactionSource = interactionSource,
                    enabled = enabled,
                    tint = Color.White.copy(alpha = alpha),
                    glyphSize = size,
                    diameter = PLAYER_PRESS_CIRCLE_DIAMETER,
                ) else if (playPauseMotion != null) Modifier.expandedPlayPausePressCircle(
                    motion = playPauseMotion,
                    interactionSource = interactionSource,
                    tint = Color.White.copy(alpha = alpha),
                    glyphSize = size,
                    diameter = PLAYER_PRESS_CIRCLE_DIAMETER,
                ) else Modifier,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) {
                onHaptic()
                skipMotion?.onTap()
                playPauseMotion?.onTap()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (skipMotion != null) {
            PlayerSkipGlyph(
                motion = skipMotion,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier
                    .size(size)
                    .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier),
                previous = skipPrevious,
            )
        } else if (playPauseMotion != null) {
            ExpandedPlayPauseGlyph(
                motion = playPauseMotion,
                interactionSource = interactionSource,
                playPainter = rememberVectorPainter(IcPlayerPlay),
                pausePainter = rememberVectorPainter(IcPlayerPause),
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier.size(size),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = alpha),
                modifier = Modifier
                    .size(size)
                    .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// PLAY / PAUSE — expanded player morph (ExpandedPlayPauseMotion.kt)
// ---------------------------------------------------------------------------

/**
 * Fits to consecutive frames of 60fps.design's Apple Music Play Pause Interaction,
 * not published Apple constants. The visible handoff shrinks and blurs the two
 * silhouettes; it does not expose a triangle split into two sharp polygons.
 */
private object ExpandedPlayPauseSpec {
    const val Damping = 0.68f
    const val Stiffness = 170f
    const val Threshold = 0.0001f
    const val MinimumScale = 0.35f
    const val MaximumScale = 1.08f
    const val BlurFraction = 0.16f
    const val PressScale = 0.90f
    const val PressMs = 100
    const val CircleHoldMs = 85
    const val CircleRemaining = 0.20f
}

private fun expandedSymbolScale(weight: Float): Float =
    weight.coerceIn(ExpandedPlayPauseSpec.MinimumScale, ExpandedPlayPauseSpec.MaximumScale)

private fun expandedSymbolAlpha(weight: Float): Float {
    val w = weight.coerceIn(0f, 1f)
    return w * w * (3f - 2f * w)
}

/** Fraction of the unchanged icon slot, before the symbol's inner scale transform. */
private fun expandedSymbolBlur(weight: Float): Float =
    ExpandedPlayPauseSpec.BlurFraction * (1f - weight.coerceIn(0f, 1f))

class ExpandedPlayPauseMotion(
    private val playing: State<Boolean>,
    internal val visible: State<Boolean>,
    internal val reduceMotion: State<Boolean>,
) {
    internal val phase = Animatable(
        if (playing.value) 1f else 0f,
        visibilityThreshold = ExpandedPlayPauseSpec.Threshold,
    )
    internal var previousPlaying = playing.value
    internal var wasVisible = visible.value
    // Animatable resets its velocity when a keyed effect is cancelled. Retain
    // the last frame's velocity so rapid reversals continue instead of restarting.
    internal var carriedVelocity = 0f
    internal var taps by mutableIntStateOf(0)

    internal fun target(): Float = if (playing.value) 1f else 0f

    internal fun animates(): Boolean = visible.value && wasVisible && !reduceMotion.value

    internal fun shownPhase(): Float = if (animates()) phase.value else target()

    fun onTap() { taps++ }
}

@Composable
fun rememberExpandedPlayPauseMotion(
    isPlaying: Boolean,
    active: Boolean,
    reduceMotion: Boolean,
): ExpandedPlayPauseMotion {
    val playingState = rememberUpdatedState(isPlaying)
    val visibleState = rememberUpdatedState(active)
    val reduceState = rememberUpdatedState(reduceMotion)
    val motion = remember { ExpandedPlayPauseMotion(playingState, visibleState, reduceState) }
    LaunchedEffect(isPlaying, active, reduceMotion) {
        val animate = isPlaying != motion.previousPlaying && motion.wasVisible &&
            active && !reduceMotion
        motion.previousPlaying = isPlaying
        motion.wasVisible = active
        if (animate) {
            motion.phase.animateTo(
                targetValue = motion.target(),
                animationSpec = spring(
                    dampingRatio = ExpandedPlayPauseSpec.Damping,
                    stiffness = ExpandedPlayPauseSpec.Stiffness,
                    visibilityThreshold = ExpandedPlayPauseSpec.Threshold,
                ),
                initialVelocity = motion.carriedVelocity,
            ) {
                motion.carriedVelocity = velocity
            }
        } else {
            // Initial/reopened/hidden/loading/reduced-motion states never replay
            // missed transitions. shownPhase also guards the pre-effect frame.
            motion.phase.snapTo(motion.target())
        }
        motion.carriedVelocity = 0f
    }
    return motion
}

/**
 * Original painters at every frame, including exact endpoints. Coordinated
 * scale/blur/opacity conceals replacement at reduced size, never two crisp
 * full-size icons. One spring phase makes a reversal continuous in both layers.
 * Native RenderEffect blur is ignored before Android 12; scale/opacity remain.
 */
@Composable
fun ExpandedPlayPauseGlyph(
    motion: ExpandedPlayPauseMotion,
    interactionSource: MutableInteractionSource,
    playPainter: Painter,
    pausePainter: Painter,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale = animateFloatAsState(
        targetValue = if (pressed && motion.animates()) ExpandedPlayPauseSpec.PressScale else 1f,
        animationSpec = tween(ExpandedPlayPauseSpec.PressMs, easing = LinearOutSlowInEasing),
        label = "expandedPlayPausePress",
    )
    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .graphicsLayer {
                val scale = if (motion.animates()) pressScale.value else 1f
                scaleX = scale
                scaleY = scale
            },
    ) {
        for (pause in listOf(false, true)) {
            Icon(
                painter = if (pause) pausePainter else playPainter,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val p = motion.shownPhase()
                        val weight = if (pause) p else 1f - p
                        alpha = expandedSymbolAlpha(weight)
                        val radius = size.width * expandedSymbolBlur(weight)
                        // Blur the scaled silhouette, not the whole player or
                        // its backdrop. Decal prevents edge-colour smearing.
                        renderEffect = if (alpha > 0f && radius > 0f) {
                            BlurEffect(radius, radius, TileMode.Decal)
                        } else null
                    }
                    .graphicsLayer {
                        val p = motion.shownPhase()
                        val weight = if (pause) p else 1f - p
                        val scale = expandedSymbolScale(weight)
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

@Composable
fun Modifier.expandedPlayPausePressCircle(
    motion: ExpandedPlayPauseMotion,
    interactionSource: MutableInteractionSource,
    tint: Color,
    glyphSize: Dp,
    diameter: Dp,
): Modifier = playerPressCircle(
    interactionSource = interactionSource,
    trigger = motion.taps,
    enabled = motion.visible.value,
    reduceMotion = motion.reduceMotion.value,
    tint = tint,
    glyphSize = glyphSize,
    diameter = diameter,
    minimumHoldMs = ExpandedPlayPauseSpec.CircleHoldMs,
    hasMotion = { false }, // External playback changes do not manufacture touch feedback.
    settled = { abs(motion.phase.value - motion.target()) <= ExpandedPlayPauseSpec.CircleRemaining },
)

// ---------------------------------------------------------------------------
// PREVIOUS / NEXT — conveyor morph (PlayerSkipMotion.kt)
// ---------------------------------------------------------------------------

/**
 * Tuned to the requested conveyor choreography, not published Apple constants.
 * Progress is elapsed time / 600ms on an isolated tap; only a retarget changes
 * its speed. All geometry comes from the existing drawable, never a new triangle.
 */
private object SkipMotion {
    const val DurationMs = 600
    // Give FRONT 210ms: gentler initial acceleration and smaller adjacent-frame
    // changes at every refresh rate, without retiming SURVIVOR or NEW.
    const val FrontGone = 0.35f
    const val Settled = 0.90f
    const val NewOnset = 0.28f
    const val CircleDiameter = 1.7f
    const val CircleAlpha = 0.08f
    // A broad, uniform translucent disc; soften only the outer 8% of its radius.
    const val CircleFeatherStart = 0.92f
    const val CircleInMs = 45
    const val CircleOutMs = 100
    const val CircleHoldMs = 125
    // A cubic Hermite easing with start slope <= 2 and end slope 1 is monotone.
    const val MaxStartSlope = 2f
    const val MillisPerSecond = 1000f
}

/** Visual intent only. The owner still calls its original playback action on click. */
class PlayerSkipMotion(
    internal val active: State<Boolean>,
    internal val reduceMotion: State<Boolean>,
) {
    // AnimationState retains the last frame time as well as value/velocity on
    // cancellation. Retargets can continue without another zero-time frame.
    internal var cycles by mutableStateOf(AnimationState(0f))
    internal var requestedCycles by mutableIntStateOf(0)
    internal var targetCycles by mutableStateOf(0f)

    fun onTap() {
        targetCycles = playerSkipTarget(cycles.value, targetCycles)
        requestedCycles++
    }
}

/** Keep the interrupted cycle and at most one pending cycle, never a tap backlog. */
private fun playerSkipTarget(cycles: Float, target: Float): Float {
    val boundary = cycles - cycles % 1f + 1f
    return if (cycles < target) boundary + 1f else boundary
}

@Composable
fun rememberPlayerSkipMotion(active: Boolean, reduceMotion: Boolean): PlayerSkipMotion {
    val activeState = rememberUpdatedState(active)
    val reduceMotionState = rememberUpdatedState(reduceMotion)
    val motion = remember { PlayerSkipMotion(activeState, reduceMotionState) }
    LaunchedEffect(motion.requestedCycles, active, reduceMotion) {
        val cycles = motion.cycles
        val target = motion.targetCycles
        val distance = target - cycles.value
        if (!active || reduceMotion) {
            // Consume hidden/reduced-motion taps with no old clock to replay.
            motion.cycles = AnimationState(target)
        } else if (distance > 0f) {
            val continuing = !cycles.isFinished
            val velocity = if (continuing && cycles.velocity > 0f) cycles.velocity else {
                distance * SkipMotion.MillisPerSecond / SkipMotion.DurationMs
            }
            // Finish within one tap window, even when several taps coalesce into
            // one frame. Shorten it if needed to retain velocity without overshoot.
            val duration = minOf(
                SkipMotion.DurationMs,
                (SkipMotion.MaxStartSlope * distance * SkipMotion.MillisPerSecond / velocity)
                    .toInt(),
            ).coerceAtLeast(1)
            val slope = (velocity * duration / (distance * SkipMotion.MillisPerSecond))
                .coerceIn(0f, SkipMotion.MaxStartSlope)
            cycles.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = duration,
                    easing = Easing { t ->
                        // Hermite(0, 1, slope, 1). At slope=1 this is exactly linear.
                        (slope - 1f) * t * t * t + 2f * (1f - slope) * t * t + slope * t
                    },
                ),
                // Use the interrupted frame's timestamp, not a fresh frame at
                // play time zero. The Hermite slope above carries its speed.
                sequentialAnimation = continuing,
            )
        }
    }
    return motion
}

internal data class SkipPose(
    val frontScale: Float,
    val frontAlpha: Float,
    val survivorTravel: Float,
    val newScale: Float,
    val newAlpha: Float,
)

/** Pure, non-overshooting conveyor pose; endpoint contours are the original slots. */
private fun playerSkipPose(progress: Float): SkipPose {
    val p = progress.coerceIn(0f, 1f)
    val contraction = (p / SkipMotion.FrontGone).coerceIn(0f, 1f)
    val frontScale = 1f - skipSmoothStep(contraction)
    // Scale already reduces visible area quadratically. Fade later so FRONT
    // remains a recognizable triangle through the middle of its contraction.
    val frontAlpha = 1f - skipSmoothStep(contraction * contraction)
    val travel = skipTravel(p / SkipMotion.Settled)
    val growth = skipSmoothStep(
        (p - SkipMotion.NewOnset) / (SkipMotion.Settled - SkipMotion.NewOnset),
    )
    return SkipPose(frontScale, frontAlpha, travel, growth, growth)
}

private fun skipSmoothStep(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun skipTravel(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    // One cubic Hermite trip (start slope 1, end slope 0): less front-loaded
    // than the old quadratic, without a midpoint stop or endpoint overshoot.
    return t + t * t * (1f - t)
}

/**
 * Use the original painter at rest, including the final 10% of each cycle.
 * During motion, split its actual contours, not clipped halves of the painter:
 * the current rounded arrowheads' bounding boxes overlap slightly.
 */
@Composable
fun PlayerSkipGlyph(
    motion: PlayerSkipMotion,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    previous: Boolean = false,
) {
    val vector = if (previous) IcPlayerPrevious else IcPlayerNext
    // A programmatic ImageVector always has one path; the guard keeps a bad
    // drawable from crashing the transport row.
    val root = vector.root.firstOrNull() as? VectorPath
    if (root == null) {
        Icon(
            imageVector = vector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier,
        )
        return
    }
    val nodes = root.pathData
    // Built once per drawable and kept across recompositions. A drawWithCache
    // block would be rebuilt every time this recomposes (its lambda is new).
    val arrows = remember(nodes) { SkipArrows(nodes) }
    Icon(
        imageVector = vector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.drawWithContent {
            val p = motion.cycles.value % 1f
            if (!motion.active.value || motion.reduceMotion.value || p == 0f || p >= SkipMotion.Settled) {
                drawContent()
            } else {
                val pose = playerSkipPose(p)
                // Nothing here allocates or rebuilds a Path: every frame is three
                // draws of two cached paths under canvas transforms.
                scale(size.width / vector.viewportWidth, size.height / vector.viewportHeight,
                    pivot = Offset.Zero) {
                    if (pose.frontAlpha > 0f && pose.frontScale > 0f) {
                        scale(pose.frontScale, pivot = arrows.frontCenter) {
                            drawPath(arrows.front, tint, alpha = pose.frontAlpha)
                        }
                    }
                    // The two arrowheads are the same contour 419.25 (next) /
                    // -415.95 (previous) viewport units apart, within 0.1 of
                    // 960 units: far below a pixel, so the trailing one is
                    // translated rather than re-interpolated node by node.
                    translate(arrows.shiftX * pose.survivorTravel, arrows.shiftY * pose.survivorTravel) {
                        drawPath(arrows.back, tint)
                    }
                    if (pose.newAlpha > 0f && pose.newScale > 0f) {
                        scale(pose.newScale, pivot = arrows.backCenter) {
                            drawPath(arrows.back, tint, alpha = pose.newAlpha)
                        }
                    }
                }
            }
        },
    )
}

/** The drawable's two arrowhead contours, split once at its last MoveTo. */
private class SkipArrows(nodes: List<PathNode>) {
    val back: Path
    val front: Path
    val backCenter: Offset
    val frontCenter: Offset
    val shiftX: Float
    val shiftY: Float

    init {
        val split = nodes.indexOfLast { it is PathNode.MoveTo }
        back = nodes.subList(0, split).toPath()
        front = nodes.subList(split, nodes.size).toPath()
        backCenter = back.getBounds().center
        frontCenter = front.getBounds().center
        shiftX = frontCenter.x - backCenter.x
        shiftY = frontCenter.y - backCenter.y
    }
}

/** Expanded player only. No pointer handler, touch target, or semantics changes. */
@Composable
fun Modifier.playerSkipPressCircle(
    motion: PlayerSkipMotion,
    interactionSource: MutableInteractionSource,
    enabled: Boolean,
    tint: Color,
    glyphSize: Dp,
    diameter: Dp,
): Modifier {
    val target = motion.targetCycles
    return playerPressCircle(
        interactionSource = interactionSource,
        trigger = motion.requestedCycles,
        enabled = enabled && motion.active.value,
        reduceMotion = motion.reduceMotion.value,
        tint = tint,
        glyphSize = glyphSize,
        diameter = diameter,
        // Keep the short press response (~270ms), not a 600ms pressed disc.
        minimumHoldMs = SkipMotion.CircleHoldMs,
        hasMotion = { motion.cycles.value < target },
        settled = { true },
    )
}

// ---------------------------------------------------------------------------
// PRESS DISC — shared by all three buttons
// ---------------------------------------------------------------------------

/** Draw-only feedback shared by expanded transport controls, never mini buttons. */
@Composable
fun Modifier.playerPressCircle(
    interactionSource: MutableInteractionSource,
    trigger: Int,
    enabled: Boolean,
    reduceMotion: Boolean,
    tint: Color,
    glyphSize: Dp,
    diameter: Dp,
    hasMotion: () -> Boolean,
    settled: () -> Boolean,
    minimumHoldMs: Int = 0,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val opacity = remember { Animatable(0f) }
    val hold = remember { Animatable(0f) }
    var consumedTrigger by remember { mutableIntStateOf(trigger) }
    // Updated lambdas let playback change while the same press response awaits
    // the morph's first rise, without restarting the circle or its minimum hold.
    val currentSettled by rememberUpdatedState(settled)
    LaunchedEffect(pressed, trigger, enabled, reduceMotion) {
        val clicked = trigger != consumedTrigger
        consumedTrigger = trigger
        if (!enabled || reduceMotion) {
            opacity.snapTo(0f)
        } else if (pressed || clicked || hasMotion()) {
            opacity.animateTo(1f, tween(SkipMotion.CircleInMs, easing = LinearOutSlowInEasing))
            if (!pressed) {
                if (minimumHoldMs > 0) {
                    // An animation-clock hold, not wall-clock delay: duration
                    // scale zero must collapse the whole response immediately.
                    hold.snapTo(0f)
                    hold.animateTo(1f, tween(minimumHoldMs))
                }
                snapshotFlow { currentSettled() }.first { it }
                opacity.animateTo(0f, tween(SkipMotion.CircleOutMs))
            }
        } else {
            // Cancelled presses never request a conveyor cycle or playback.
            opacity.animateTo(0f, tween(SkipMotion.CircleOutMs))
        }
    }
    return drawWithCache {
        // The transport row leaves room for a disc just outside the skip touch
        // box. Enlarge drawing only, never the glyph, layout, or hit target.
        val circleSize = minOf(diameter.toPx(), glyphSize.toPx() * SkipMotion.CircleDiameter)
        val radius = circleSize / 2f
        val fill = tint.copy(alpha = tint.alpha * SkipMotion.CircleAlpha)
        val brush = Brush.radialGradient(
            0f to fill,
            SkipMotion.CircleFeatherStart to fill,
            1f to tint.copy(alpha = 0f),
            center = Offset(size.width / 2f, size.height / 2f),
            radius = radius,
        )
        onDrawBehind {
            if (enabled && !reduceMotion) {
                drawCircle(brush, radius = radius, alpha = opacity.value)
            }
        }
    }
}
