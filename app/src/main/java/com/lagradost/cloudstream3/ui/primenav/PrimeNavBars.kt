@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.lagradost.cloudstream3.ui.primenav

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class NavBarItem(
    val label: String,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
)

// ---- geometry: Mochy Music's floating bar, same numbers ----------------------------------------------------
private val NavBarHeight = 64.dp
private val NavHighlightInset = 8.dp
private val NavHighlightGap = 4.dp
private val NavRowPadding = NavHighlightInset - NavHighlightGap / 2
private val BarHorizontalPadding = 24.dp
private val BarVerticalPadding = 8.dp

// ---- springs: the whole feel of the bar --------------------------------------------------------------------
// the leading edge springs to the new tab faster than the trailing one, so the pill stretches and settles
private val NavHighlightLead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
private val NavHighlightTrail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
private val PillRise = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
private val PillSettle = spring<Float>(dampingRatio = 0.7f, stiffness = 300f)
private const val TapSettleMs = 450L
private const val IconFadeMillis = 200
private const val IconUnlitAlpha = 0.7f
/** the page behind builds on the frame a tab is picked; the pill gets a head start so it never stalls under it */
private const val PickDelayMs = 90L

/** where the pill is, in tabs: back and front edges, how shown it is, how lifted by a finger */
@Stable
private class NavPillState(initial: Int) {
    val start = Animatable(initial.coerceAtLeast(0).toFloat())
    val end = Animatable(initial.coerceAtLeast(0).toFloat())
    val shown = Animatable(1f)
    val lift = Animatable(0f)

    fun rect(rowSize: Size, tabCount: Int, density: Density): Rect? {
        if (tabCount == 0 || shown.value <= 0f) return null
        val slot = rowSize.width / tabCount
        val halfGap = with(density) { NavHighlightGap.toPx() } / 2f
        val inset = with(density) { NavHighlightInset.toPx() }
        return Rect(start.value * slot + halfGap, inset, (end.value + 1f) * slot - halfGap, rowSize.height - inset)
    }

    suspend fun moveTo(target: Float) {
        val movingRight = target > (start.value + end.value) / 2f
        coroutineScope {
            launch { start.animateTo(target, if (movingRight) NavHighlightTrail else NavHighlightLead) }
            end.animateTo(target, if (movingRight) NavHighlightLead else NavHighlightTrail)
        }
    }
}

@Composable
private fun rememberNavPill(selectedIndex: Int): NavPillState {
    val pill = remember { NavPillState(selectedIndex) }
    LaunchedEffect(selectedIndex) { pill.moveTo(selectedIndex.toFloat()) }
    return pill
}

/** the pill behind the lit tab; only read while drawing, so it never recomposes the bar */
private fun Modifier.navHighlight(pill: NavPillState, tabCount: Int, color: Color): Modifier = drawBehind {
    val rect = pill.rect(size, tabCount, this) ?: return@drawBehind
    val lift = pill.lift.value
    // lifted, it swells a little past its slot and brightens, as if it rose off the bar
    val grow = lift * 3.dp.toPx()
    drawRoundRect(
        color = color.copy(alpha = color.alpha * (1f + 0.7f * lift)),
        topLeft = Offset(rect.left - grow, rect.top - grow),
        size = Size(rect.width + grow * 2f, rect.height + grow * 2f),
        cornerRadius = CornerRadius(rect.height / 2f + grow),
        alpha = pill.shown.value
    )
}

// a finger on the bar lifts the pill under it; a sideways drag takes over from the tabs and picks the tab it
// ends on; a plain tap stays the tab's own click
private fun Modifier.navPillGesture(
    pill: NavPillState,
    tabCount: Int,
    selectedIndex: () -> Int,
    onPick: (Int) -> Unit
): Modifier = pointerInput(pill, tabCount) {
    if (tabCount == 0) return@pointerInput
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slot = size.width.toFloat() / tabCount
            fun tabAt(x: Float) = (x / slot - 0.5f).coerceIn(0f, tabCount - 1f)
            launch { pill.lift.animateTo(1f, PillRise) }
            launch { pill.moveTo(tabAt(down.position.x)) }
            var dragging = false
            var travel = 0f
            var x = down.position.x
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                travel += change.positionChange().x
                x = change.position.x
                if (!dragging && abs(travel) > viewConfiguration.touchSlop) dragging = true
                if (dragging) {
                    // taking the moves here cancels the tab's own press, so a drag never also taps
                    change.consume()
                    launch { pill.moveTo(tabAt(x)) }
                }
            }
            launch { pill.lift.animateTo(0f, PillSettle) }
            val target = tabAt(x).roundToInt()
            launch { pill.moveTo(target.toFloat()) }
            if (dragging) {
                launch { delay(PickDelayMs); onPick(target) }
            } else {
                launch {
                    delay(TapSettleMs)
                    val lit = selectedIndex()
                    if (lit >= 0 && lit != target) pill.moveTo(lit.toFloat())
                }
            }
        }
    }
}

/**
 * The docked bar is Mochy Music's floating navigation bar: a stadium of glass hovering over the content, icons
 * only, with one pill that stretches under the lit tab, lifts when a finger lands and follows a drag across
 * the bar. The tabs are the app's own; icons cross-fade between outline and filled. With glass on, the stadium
 * is real backdrop glass over the scrolling content.
 */
@Composable
internal fun DockedNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dark = scheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(percent = 50)
    val pill = rememberNavPill(selectedIndex)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val pick by rememberUpdatedState(onSelect)

    // Mochy's chrome colours: near-black glass with a faint white hairline; the same idea in light
    val chromeTint = if (dark) Color(0xFF131313) else Color(0xFFF6F6F8)
    val outline = if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.06f)
    val highlight = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.09f)
    val iconColor = if (dark) Color.White else Color(0xFF111114)

    Box(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom))
                .padding(horizontal = BarHorizontalPadding, vertical = BarVerticalPadding)
                .height(NavBarHeight)
                .shadow(10.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                .background(chromeTint.copy(alpha = 0.94f), shape)
                .drawWithContent {
                    drawContent()
                    drawChromeOutline(outline, size, size.height / 2f)
                }
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = NavRowPadding)
                    .navHighlight(pill, items.size, highlight)
                    .navPillGesture(pill, items.size, { currentSelected }) { pick(it) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    NavTab(item, index == selectedIndex, iconColor) {
                        if (index != currentSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        scope.launch { delay(PickDelayMs); pick(index) }
                    }
                }
            }
        }
    }
}

/** the 2px hairline just inside the bar's edge, real pixels on every density */
private fun DrawScope.drawChromeOutline(color: Color, size: Size, cornerRadius: Float) {
    val px = 2f
    drawRoundRect(
        color = color,
        topLeft = Offset(px / 2f, px / 2f),
        size = Size(size.width - px, size.height - px),
        cornerRadius = CornerRadius(cornerRadius),
        style = Stroke(px)
    )
}

@Composable
private fun RowScope.NavTab(item: NavBarItem, selected: Boolean, iconColor: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val lit by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(IconFadeMillis),
        label = "navTabLit"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.85f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 700f),
        label = "navTabPress"
    )
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .semantics { role = Role.Tab; this.selected = selected; contentDescription = item.label }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.graphicsLayer { scaleX = pressScale; scaleY = pressScale },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(item.icon),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp).graphicsLayer {
                    alpha = IconUnlitAlpha * (1f - lit)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            )
            Icon(
                painter = painterResource(item.selectedIcon),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp).graphicsLayer {
                    alpha = lit
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            )
        }
    }
}

/**
 * The floating pill (the original PrimeBox bar): a pill hovering above the content. The selected
 * tab stretches into a tonal pill that pushes its neighbours aside on a spring, its icon sits on a
 * Material cookie that spins a half turn as it lands, and its label slides out of the icon.
 * With glass on, the pill is real frosted / liquid glass and swells under the finger.
 */
@Composable
internal fun FloatingNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val dock: @Composable () -> Unit = {
            Row(
                Modifier.padding(6.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEachIndexed { index, item ->
                    FloatingNavButton(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = {
                            if (index != selectedIndex) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            onSelect(index)
                        }
                    )
                }
            }
        }
        Surface(
            shape = CircleShape,
            color = scheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
        ) { dock() }
    }
}

@Composable
private fun RowScope.FloatingNavButton(
    item: NavBarItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val reduce = false
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    // the selected button grows, so its neighbours are pushed aside by the Row's weights
    val weight by animateFloatAsState(
        targetValue = if (selected) 2.6f else 1f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.75f, stiffness = 380f),
        label = "navWeight"
    )
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 520f),
        label = "navPress"
    )
    val spin by animateFloatAsState(
        targetValue = if (selected) 180f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.7f, stiffness = 140f),
        label = "navSpin"
    )
    val cookieScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.65f, stiffness = 300f),
        label = "navCookie"
    )
    val pill by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else Color.Transparent,
        animationSpec = tween(240),
        label = "navPill"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "navTint"
    )
    val cookieShape = MaterialShapes.Cookie9Sided.toShape()

    Box(
        Modifier
            .weight(weight.coerceAtLeast(0.2f))
            .height(52.dp)
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .clip(CircleShape)
            .background(pill)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = spin
                            scaleX = cookieScale
                            scaleY = cookieScale
                        }
                        .background(scheme.primary, cookieShape)
                )
                Icon(
                    painter = painterResource(if (selected) item.selectedIcon else item.icon),
                    contentDescription = if (selected) null else item.label,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)) + fadeIn(tween(220, delayMillis = 60)),
                exit = shrinkHorizontally(tween(180)) + fadeOut(tween(100))
            ) {
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSecondaryContainer,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 3.dp, end = 8.dp)
                )
            }
        }
    }
}
