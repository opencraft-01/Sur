@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.primebox.compose

import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.primebox.data.MediaCard
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.media3.common.Player
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the sheet needs to know about the player living inside it. */
object PlayerUi {
    /** landscape / portrait fullscreen: the sheet leaves its gestures alone */
    var immersive by mutableStateOf(false)
    var player: Player? by mutableStateOf(null)
    var playing by mutableStateOf(false)
}

// ---- the springs and thresholds of Flow's fullscreen <-> mini transition ----
// (ported from Flow-Tube/Flow, DraggablePlayerMotionSpecs / PlayerGestureThresholds)
/** Open and expand: bouncy, about 300 ms. */
private val openSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
/** Collapse: critically damped, a glide of about 580 ms into the corner. */
private val collapseSpring = spring<Float>(dampingRatio = 0.92f, stiffness = 330f)
private val miniSnapSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 500f)
private val miniDismissSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 340f)
private val dragReleaseSpring = spring<Float>(dampingRatio = 0.55f, stiffness = 500f)

private const val TUNED_DENSITY = 3f
private const val COLLAPSE_FLING = 1000f
private const val CORNER_FLING = 400f
private const val CLOSE_FLING = 1200f

/** The page behind the player clears between these fractions (Flow: collapsingGroundAlpha). */
private fun collapsingGroundAlpha(f: Float): Float {
    val t = ((f - 0.3f) / (0.95f - 0.3f)).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

private class ClipRect(private val r: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(r, CornerRadius(radius)))
}

/**
 * The player as ONE box, laid out once at its expanded size. The mini player is that same box scaled
 * and moved into a corner by a graphicsLayer, so nothing is re-laid-out mid-animation and the video
 * never re-attaches. Every animated value is read in the draw phase.
 *
 *  - drag the video down: it follows the finger and folds into the corner (fling or > 35 % commits)
 *  - mini player: tap = grow back, drag = move and snap to the nearest corner, fling down = close
 */
@Composable
fun PlayerSheetHost(
    pr: Route.Player,
    wantMini: Boolean,
    onWantMini: (Boolean) -> Unit,
    bottomPad: Dp,
    onClose: () -> Unit,
    onOpenDetail: (MediaCard) -> Unit,
    onEpisodeStep: ((Int) -> Unit)? = null
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inPip = Pip.inPip
    val statusTop = WindowInsets.statusBarsIgnoringVisibility.getTop(density).toFloat()
    val th = density.density / TUNED_DENSITY

    val f = remember { Animatable(0f) }              // 0 = expanded, 1 = mini
    val mx = remember { Animatable(0f) }
    val my = remember { Animatable(0f) }
    var isRight by remember { mutableStateOf(true) }
    var isBottom by remember { mutableStateOf(true) }
    var releaseTick by remember { mutableIntStateOf(0) }
    var releaseVel by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val margin = with(density) { 12.dp.toPx() }
        val bottomPx = with(density) { bottomPad.toPx() }
        val miniW = minOf(w, h) * 0.56f
        val miniH = miniW * 9f / 16f
        val miniScale = miniW / w
        val videoH = w * 9f / 16f
        val cornerPx = with(density) { 14.dp.toPx() }

        fun targetX(right: Boolean) = if (right) w - miniW - margin else margin
        fun targetY(bottom: Boolean) = if (bottom) h - miniH - bottomPx - margin else statusTop + margin

        // keep the resting corner correct when the bar / window changes
        LaunchedEffect(isRight, isBottom, w, h, bottomPx) {
            val tx = targetX(isRight)
            val ty = targetY(isBottom)
            if (f.value < 0.5f) {
                mx.snapTo(tx); my.snapTo(ty)
            } else {
                launch { mx.animateTo(tx, miniSnapSpring) }
                launch { my.animateTo(ty, miniSnapSpring) }
            }
        }

        // expand <-> collapse, from wherever the finger left it
        LaunchedEffect(wantMini, inPip, releaseTick) {
            if (inPip) {
                f.snapTo(0f)
                return@LaunchedEffect
            }
            val v = releaseVel
            releaseVel = 0f
            if (wantMini) f.animateTo(1f, collapseSpring, v) else f.animateTo(0f, if (v == 0f) openSpring else dragReleaseSpring, v)
        }

        // the system popup grows out of exactly the box the film is in
        LaunchedEffect(wantMini, isRight, isBottom, w, h, bottomPx) {
            kotlinx.coroutines.delay(650)
            val r = if (wantMini) {
                val x = targetX(isRight); val y = targetY(isBottom)
                android.graphics.Rect(x.toInt(), y.toInt(), (x + miniW).toInt(), (y + miniH).toInt())
            } else {
                android.graphics.Rect(0, statusTop.toInt(), w.toInt(), (statusTop + videoH).toInt())
            }
            Pip.hint(context as? android.app.Activity, r)
        }

        val miniUi by remember { derivedStateOf { wantMini || f.value > 0.02f } }

        fun dismiss() {
            scope.launch {
                my.animateTo(h + miniH, miniDismissSpring)
                onClose()
            }
        }

        // ---- the one box ----
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val fr = f.value
                    val s = lerp(1f, miniScale, fr)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                    translationX = lerp(0f, mx.value, fr)
                    translationY = lerp(statusTop, my.value, fr) - statusTop * s
                    val k = (fr * 4f).coerceIn(0f, 1f)
                    if (fr > 0.0005f) {
                        val rect = Rect(0f, lerp(0f, statusTop, k), w, lerp(h, statusTop + videoH, k))
                        shape = ClipRect(rect, lerp(0f, cornerPx / s, k))
                        clip = true
                        shadowElevation = 14.dp.toPx() * k
                    } else {
                        shape = androidx.compose.ui.graphics.RectangleShape
                        clip = false
                        shadowElevation = 0f
                    }
                }
                // expanded: drag the film down and it folds into the corner
                .pointerInput(wantMini, PlayerUi.immersive, inPip) {
                    if (wantMini || PlayerUi.immersive || inPip) return@pointerInput
                    val travel = size.height * 0.5f
                    val tracker = VelocityTracker()
                    var cur = 0f
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking(); cur = f.value },
                        onVerticalDrag = { change, dy ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (dy > 0f || cur > 0f) {
                                change.consume()
                                cur = (cur + dy / travel).coerceIn(0f, 1f)
                                val c = cur
                                scope.launch { f.snapTo(c) }
                            }
                        },
                        onDragEnd = {
                            val vy = tracker.calculateVelocity().y
                            val collapse = (cur > 0.35f || vy > COLLAPSE_FLING * th) && vy > -COLLAPSE_FLING * th
                            releaseVel = vy / travel
                            onWantMini(collapse)
                            releaseTick++
                        },
                        onDragCancel = { onWantMini(false); releaseTick++ }
                    )
                }
        ) {
            PlayerScreen(
                url = pr.url,
                referer = pr.referer,
                title = pr.title,
                source = pr.source,
                headers = pr.headers,
                type = pr.type,
                minimized = miniUi,
                bodyAlpha = { collapsingGroundAlpha(f.value) },
                onMinimize = { onWantMini(true) },
                onOpenDetail = onOpenDetail,
                onEpisodeStep = onEpisodeStep,
                onBack = onClose
            )
        }

        // ---- mini player: gestures + its own little controls (screen coordinates, not scaled) ----
        if (wantMini && !inPip) {
            val miniWdp = with(density) { miniW.toDp() }
            val miniHdp = with(density) { miniH.toDp() }
            Box(
                Modifier
                    .offset { IntOffset(mx.value.roundToInt(), my.value.roundToInt()) }
                    .size(miniWdp, miniHdp)
                    .pointerInput(Unit) { detectTapGestures(onTap = { onWantMini(false); releaseTick++ }) }
                    .pointerInput(w, h, bottomPx) {
                        val tracker = VelocityTracker()
                        var cx = 0f
                        var cy = 0f
                        detectDragGestures(
                            onDragStart = { tracker.resetTracking(); cx = mx.value; cy = my.value },
                            onDrag = { change, d ->
                                tracker.addPosition(change.uptimeMillis, change.position + androidx.compose.ui.geometry.Offset(cx, cy))
                                change.consume()
                                cx += d.x; cy += d.y
                                val a = cx; val b = cy
                                scope.launch { mx.snapTo(a); my.snapTo(b) }
                            },
                            onDragEnd = {
                                val v = tracker.calculateVelocity()
                                val closeFling = v.y > CLOSE_FLING * th && (isBottom || cy > targetY(true) - miniH * 0.2f)
                                val offBottom = cy + miniH * 0.55f > h - bottomPx * 0.3f && cy > targetY(true) + miniH * 0.35f
                                if (closeFling || offBottom) {
                                    dismiss()
                                } else {
                                    val fling = CORNER_FLING * th
                                    val right = if (abs(v.x) > fling) v.x > 0f else (cx + miniW / 2f) > w / 2f
                                    val bottom = if (abs(v.y) > fling) v.y > 0f else (cy + miniH / 2f) > h / 2f
                                    isRight = right; isBottom = bottom
                                    val tx = targetX(right); val ty = targetY(bottom)
                                    scope.launch { mx.animateTo(tx, miniSnapSpring, v.x) }
                                    scope.launch { my.animateTo(ty, miniSnapSpring, v.y) }
                                }
                            },
                            onDragCancel = {
                                val tx = targetX(isRight); val ty = targetY(isBottom)
                                scope.launch { mx.animateTo(tx, miniSnapSpring) }
                                scope.launch { my.animateTo(ty, miniSnapSpring) }
                            }
                        )
                    }
                    .graphicsLayer { alpha = ((f.value - 0.6f) / 0.25f).coerceIn(0f, 1f) }
            ) {
                // soft scrim so the white glyphs read on any frame
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                // three small glass discs: back 10s, play / pause, forward 10s
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniDisc(Icons.Filled.SkipPrevious, 30.dp, 18.dp, "Back 10 seconds") {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        PlayerUi.player?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) }
                    }
                    MiniDisc(if (PlayerUi.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, 38.dp, 24.dp, "Play or pause") {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        PlayerUi.player?.let { p -> if (p.isPlaying || p.playWhenReady) p.pause() else p.play() }
                    }
                    MiniDisc(Icons.Filled.SkipNext, 30.dp, 18.dp, "Forward 10 seconds") {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        PlayerUi.player?.let {
                            val end = if (it.duration > 0) it.duration else Long.MAX_VALUE
                            it.seekTo((it.currentPosition + 10_000L).coerceAtMost(end))
                        }
                    }
                }
                // close: a small glass disc tucked inside the top-right corner
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .liquidSheen(CircleShape, 1.6f)
                        .pointerInput(Unit) { detectTapGestures(onTap = { dismiss() }) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close player", tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun MiniDisc(icon: androidx.compose.ui.graphics.vector.ImageVector, size: Dp, glyph: Dp, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.38f))
            .border(0.8.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            .liquidSheen(CircleShape, 1.6f)
            .pointerInput(Unit) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(glyph))
    }
}
