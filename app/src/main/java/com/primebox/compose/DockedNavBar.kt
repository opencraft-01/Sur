package com.primebox.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.primebox.data.Store
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which navigation bar the app uses. Docked is the default. */
enum class NavStyle {
    Docked, Floating, Liquid;

    companion object {
        fun of(value: Int) = entries.getOrElse(value) { Docked }
    }
}

/** The live navigation-style setting; [set] also persists it. */
object NavPrefs {
    var style by mutableStateOf(NavStyle.of(Store.navStyle))
        private set

    fun set(value: NavStyle) {
        Store.navStyle = value.ordinal
        style = value
    }
}

/** Height of the docked bar's tab row (the system gesture area is added below it). */
val DockedBarHeight = 56.dp

/**
 * The docked bar: one thin sheet fixed to the bottom edge, full width, no floating and no gap
 * (the sheet runs under the gesture area, so there is no band below it).
 *
 * Its signature is a lamp that hangs from the top edge: a small notch that slides to the selected
 * tab on a spring and stretches with speed, pouring a soft cone of light down onto the tab. The
 * selected icon lifts and bumps; every tab squeezes under the finger.
 * With glass on, the sheet is real frosted / liquid glass over the scrolling content.
 */
@Composable
fun DockedNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    glassState: GlassState? = null
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    val gs = glassState ?: rememberGlassState()
    val glassOn = LocalGlassMode.current != GlassMode.Off
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    Column(
        modifier
            .fillMaxWidth()
            .shadow(if (glassOn) 0.dp else 10.dp, shape)
            .glassSurface(
                state = gs,
                shape = shape,
                fallback = scheme.surfaceContainer,
                tint = scheme.surfaceContainer,
                rim = scheme.onSurface.copy(alpha = 0.22f),
                tintAlpha = 0.42f,
                blur = 20.dp,
                rimWidth = 1.dp
            )
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(DockedBarHeight)) {
            val itemW = maxWidth / items.size
            val itemWpx = with(LocalDensity.current) { itemW.toPx() }
            val lampPx = with(LocalDensity.current) { 32.dp.toPx() }

            // x of the selected tab's left edge, in px
            val x = remember { Animatable(selectedIndex * itemWpx) }
            LaunchedEffect(selectedIndex, itemWpx) {
                val target = selectedIndex * itemWpx
                if (reduce) x.snapTo(target) else x.animateTo(target, spring(dampingRatio = 0.7f, stiffness = 380f))
            }

            // soft cone of light under the lamp
            val glow = scheme.primary.copy(alpha = 0.20f)
            Box(
                Modifier
                    .offset { IntOffset(x.value.roundToInt(), 0) }
                    .width(itemW)
                    .fillMaxHeight()
                    .drawWithCache {
                        val brush = Brush.radialGradient(
                            colors = listOf(glow, Color.Transparent),
                            center = Offset(size.width / 2f, 0f),
                            radius = size.width * 0.85f
                        )
                        onDrawBehind { drawRect(brush) }
                    }
            )

            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    DockedTab(
                        item = item,
                        selected = index == selectedIndex,
                        reduce = reduce
                    ) {
                        if (index != selectedIndex) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(index)
                    }
                }
            }

            // the lamp: hangs from the top edge, stretches while it travels
            Box(
                Modifier
                    .offset { IntOffset((x.value + (itemWpx - lampPx) / 2f).roundToInt(), 0) }
                    .width(32.dp)
                    .height(4.dp)
                    .graphicsLayer {
                        val s = if (reduce) 0f else minOf(abs(x.velocity) / 4500f, 1.2f)
                        scaleX = 1f + s
                        scaleY = 1f - 0.3f * s
                    }
                    .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .background(scheme.primary)
            )
        }
    }
}

@Composable
private fun RowScope.DockedTab(
    item: NavBarItem,
    selected: Boolean,
    reduce: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "dockedPress"
    )
    val lift by animateFloatAsState(
        targetValue = if (selected) -2f else 0f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.5f, stiffness = 420f),
        label = "dockedLift"
    )
    val bump by animateFloatAsState(
        targetValue = if (selected) 1.14f else 1f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.4f, stiffness = 450f),
        label = "dockedBump"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(if (reduce) 0 else 220),
        label = "dockedTint"
    )

    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp).graphicsLayer {
                scaleX = bump
                scaleY = bump
                translationY = lift * density
            }
        )
        Text(
            item.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
