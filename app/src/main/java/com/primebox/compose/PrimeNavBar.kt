@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.primebox.compose

import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** One destination of the [PrimeNavBar]. */
data class NavBarItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/** One tile of the quick menu the round button opens. */
class QuickAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

private val BarHeight = 64.dp
private val PanelHeight = 176.dp
private val ContainerShape = RoundedCornerShape(32.dp)

/**
 * PrimeBox's liquid dock.
 *
 * - One glass pane holds the tabs and one selected pill. The pill is solid when settled; when you
 *   touch the bar, drag it, or switch tab it becomes a glass lens that magnifies what is under it,
 *   follows your finger, squashes and stretches with speed, and snaps to the nearest tab on release.
 * - A separate round glass button swells when pressed. Opening it turns "+" into "x" while the pane
 *   blurs away and grows into a 3x2 quick-action panel that sharpens as it grows.
 *
 * Motion is spring based (tab move: damping 0.65 / stiffness 400, press: 0.55 / 500). With glass off
 * the same motion plays on plain Material 3 surfaces; with "remove animations" everything snaps.
 */
@Composable
fun PrimeNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    actions: List<QuickAction>,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    glassState: GlassState? = null
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val gs = glassState ?: rememberGlassState()
    val glassOn = LocalGlassMode.current != GlassMode.Off
    val reduce = LocalReduceMotion.current
    BackHandler(enabled = open) { onOpenChange(false) }

    // 0 = tab pane, 1 = quick panel (a spring, so it overshoots a little)
    val t by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.8f, stiffness = 260f),
        label = "dockMorph"
    )
    val tc = t.coerceIn(0f, 1f)
    val dockAlpha = (1f - tc * 2.4f).coerceIn(0f, 1f)
    val panelAlpha = ((tc - 0.35f) * 2.2f).coerceIn(0f, 1f)

    Row(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- the morphing pane: tab pill <-> quick panel
        Box(
            Modifier
                .weight(1f)
                .height(BarHeight + (PanelHeight - BarHeight) * t.coerceIn(0f, 1.05f))
                .shadow(if (glassOn) 0.dp else 6.dp, ContainerShape)
                .glassSurface(
                    state = gs,
                    shape = ContainerShape,
                    fallback = scheme.surfaceContainerHigh,
                    tint = scheme.surfaceContainerHigh,
                    rim = scheme.onSurface.copy(alpha = 0.22f),
                    tintAlpha = if (glassOn) 0.46f else 0.62f,
                    blur = 18.dp,
                    lensDepth = 16.dp,
                    lensStrength = 30.dp
                )
        ) {
            if (tc < 0.7f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(BarHeight)
                        .graphicsLayer { alpha = dockAlpha }
                        .blurBy(tc * 2.4f * 14f)
                ) {
                    DockTabs(items, selectedIndex, glassOn, reduce) {
                        if (it != selectedIndex) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(it)
                    }
                }
            }
            if (tc > 0.2f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(PanelHeight)
                        .graphicsLayer { alpha = panelAlpha }
                        .blurBy((1f - panelAlpha) * 14f)
                ) {
                    QuickGrid(actions, open) {
                        onOpenChange(false)
                        it.onClick()
                    }
                }
            }
        }

        // ---- the round action button
        RoundButton(open = open, glassState = gs, reduce = reduce) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onOpenChange(!open)
        }
    }
}

/** Blur that only exists while it is > 0, so a settled layer pays nothing. */
private fun Modifier.blurBy(radiusDp: Float): Modifier =
    if (radiusDp > 0.5f) this.blur(radiusDp.dp) else this

@Composable
private fun RoundButton(open: Boolean, glassState: GlassState, reduce: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val touch = rememberGlassTouch()
    val glassOn = LocalGlassMode.current != GlassMode.Off
    val rotation by animateFloatAsState(
        targetValue = if (open) 45f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 240f),
        label = "plusSpin"
    )
    Box(
        Modifier
            .size(BarHeight)
            .liquidTouch(touch, 1.16f)
            .shadow(if (glassOn) 0.dp else 6.dp, CircleShape)
            .glassSurface(
                state = glassState,
                shape = CircleShape,
                fallback = scheme.surfaceContainerHigh,
                tint = scheme.surfaceContainerHigh,
                rim = scheme.onSurface.copy(alpha = 0.22f),
                tintAlpha = if (glassOn) 0.46f else 0.62f,
                blur = 18.dp,
                lensDepth = 16.dp,
                lensStrength = 30.dp,
                touch = touch,
                zoom = 0.2f
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = if (open) "Close menu" else "Open menu",
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = if (open) "Close menu" else "Open menu",
            tint = scheme.onSurface,
            modifier = Modifier.size(26.dp).rotate(rotation)
        )
    }
}

@Composable
private fun DockTabs(
    items: List<NavBarItem>,
    selectedIndex: Int,
    glassOn: Boolean,
    reduce: Boolean,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val iconState = rememberGlassState()
    val touch = rememberGlassTouch()
    val scope = rememberCoroutineScope()
    val curSel by androidx.compose.runtime.rememberUpdatedState(selectedIndex)
    val curSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    // the selected tab's pill has to stand out from the glass around it, in light and in dark
    val pillColor = if (glassOn) {
        if (scheme.surface.luminance() > 0.5f) Color.White else Color.White.copy(alpha = 0.20f)
    } else scheme.surfaceBright

    BoxWithConstraints(
        Modifier.fillMaxSize().padding(6.dp).liquidTouch(touch, pressedScale = 1f)
    ) {
        val count = items.size
        val itemW = maxWidth / count
        val itemWpx = with(LocalDensity.current) { itemW.toPx() }
        val maxX = (count - 1) * itemWpx

        // x of the pill in px (animated) / while dragging (finger driven)
        val x = remember { Animatable(selectedIndex * itemWpx) }
        val settle = remember { Animatable(1f) }       // 1 = solid pill, 0 = glass lens
        var dragging by remember { mutableStateOf(false) }
        var dragX by remember { mutableFloatStateOf(0f) }
        var dragV by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(selectedIndex, itemWpx) {
            val target = selectedIndex * itemWpx
            if (reduce || abs(x.value - target) < 0.5f) {
                x.snapTo(target)
                settle.snapTo(1f)
                return@LaunchedEffect
            }
            coroutineScope {
                launch { settle.animateTo(0f, tween(110)) }
                x.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 420f))
            }
            settle.animateTo(1f, tween(260))
        }

        fun lens(): Float = maxOf(1f - settle.value, touch.press).coerceIn(0f, 1f)
        // squash and stretch with speed: width grows by v/9000 (max 0.16), height shrinks by 45% of that
        fun stretch(): Float {
            if (reduce) return 0f
            val v = if (dragging) dragV else x.velocity
            return minOf(abs(v) / 9000f, 0.16f)
        }
        fun pillScaleX(): Float = 1f + stretch() + 0.06f * lens()
        // The pill never leaves the bar: the spring may overshoot and the stretch grows the pill about its
        // centre, so the position is held where the pill's visible edges still sit inside the track.
        fun pillX(): Float {
            val raw = if (dragging) dragX else x.value
            val half = itemWpx * (pillScaleX() - 1f) / 2f
            return raw.coerceIn(half, (maxX - half).coerceAtLeast(half))
        }

        // the lens is driven by "moving or touched", not only by touch
        val lensState = remember { derivedStateOf { lens() } }
        val pillTouch = remember {
            GlassTouch().also {
                it.pressOverride = lensState
                it.follow = touch
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(count, itemWpx, reduce) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragX = x.value
                            dragV = 0f
                            dragging = true
                            scope.launch { settle.animateTo(0f, tween(90)) }
                        },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            val dt = (change.uptimeMillis - change.previousUptimeMillis).coerceAtLeast(1L)
                            dragV = dragV * 0.6f + (dx / dt * 1000f) * 0.4f
                            dragX = (dragX + dx).coerceIn(0f, maxX)
                        },
                        onDragEnd = {
                            val idx = (dragX / itemWpx).roundToInt().coerceIn(0, count - 1)
                            scope.launch {
                                x.snapTo(dragX)
                                dragging = false
                                dragV = 0f
                                if (idx != curSel) {
                                    // the pill glides into the new tab first; the page switch follows a beat later,
                                    // so the heavy recomposition never freezes the pill mid-air
                                    launch {
                                        x.animateTo(idx * itemWpx, spring(dampingRatio = 0.78f, stiffness = 420f))
                                        settle.animateTo(1f, tween(260))
                                    }
                                    delay(90)
                                    curSelect(idx)
                                } else {
                                    x.animateTo(idx * itemWpx, spring(dampingRatio = 0.78f, stiffness = 420f))
                                    settle.animateTo(1f, tween(260))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                x.snapTo(dragX)
                                dragging = false
                                dragV = 0f
                                x.animateTo(curSel * itemWpx, spring(dampingRatio = 0.78f, stiffness = 420f))
                                settle.animateTo(1f, tween(260))
                            }
                        }
                    )
                }
        ) {
            // everything the lens can see: the solid pill and the icons
            Box(Modifier.fillMaxSize().glassSource(iconState)) {
                Box(
                    Modifier
                        .offset { IntOffset(pillX().roundToInt(), 0) }
                        .width(itemW)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val l = lens()
                            alpha = if (glassOn) (1f - l) * 0.94f + 0.0f else 1f
                            val s = stretch()
                            scaleX = pillScaleX()
                            scaleY = 1f - 0.45f * s + 0.06f * l
                        }
                        .clip(CircleShape)
                        .background(pillColor)
                )
                Row(Modifier.fillMaxSize()) {
                    items.forEachIndexed { index, item ->
                        val selected = index == selectedIndex
                        val tint by animateColorAsState(
                            targetValue = if (selected) scheme.onSurface else scheme.onSurface.copy(alpha = 0.62f),
                            animationSpec = tween(if (reduce) 0 else 200),
                            label = "tabTint"
                        )
                        val bump by animateFloatAsState(
                            targetValue = if (selected) 1.1f else 1f,
                            animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.5f, stiffness = 420f),
                            label = "tabBump"
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .selectable(
                                    selected = selected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelect(index) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(24.dp).graphicsLayer {
                                    scaleX = bump
                                    scaleY = bump
                                }
                            )
                        }
                    }
                }
            }

            // the glass lens: magnifies the icon under it, swells under the finger, stretches with speed
            if (glassOn) {
                Box(
                    Modifier
                        .offset { IntOffset(pillX().roundToInt(), 0) }
                        .width(itemW)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val l = lens()
                            alpha = l
                            val s = stretch()
                            scaleX = pillScaleX()
                            scaleY = 1f - 0.45f * s + 0.06f * l
                        }
                        .glassSurface(
                            state = iconState,
                            shape = CircleShape,
                            fallback = Color.Transparent,
                            tint = pillColor,
                            rim = scheme.onSurface.copy(alpha = 0.40f),
                            tintAlpha = 0.30f,
                            blur = 4.dp,
                            touch = pillTouch,
                            zoom = 0.2f,
                            lensCenter = 0.9f,
                            rimWidth = 1.4.dp,
                            diagonalRim = true,
                            lensDepth = 20.dp,
                            lensStrength = 40.dp
                        )
                )
            }
        }
    }
}

@Composable
private fun QuickGrid(actions: List<QuickAction>, open: Boolean, onPick: (QuickAction) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.chunked(3).forEachIndexed { r, row ->
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEachIndexed { c, action ->
                    QuickTile(action, r * 3 + c, open, Modifier.weight(1f).fillMaxHeight(), onPick)
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    action: QuickAction,
    index: Int,
    open: Boolean,
    modifier: Modifier,
    onPick: (QuickAction) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val reduce = LocalReduceMotion.current
    val pop = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) {
            if (reduce) {
                pop.snapTo(1f)
            } else {
                delay(90L + index * 45L)
                pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 320f))
            }
        } else {
            pop.snapTo(0f)
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "tilePress"
    )
    Column(
        modifier
            .graphicsLayer {
                val s = pop.value * press
                scaleX = s
                scaleY = s
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.onSurface.copy(alpha = 0.07f))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onPick(action) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(action.icon, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(24.dp))
        Text(
            action.label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
