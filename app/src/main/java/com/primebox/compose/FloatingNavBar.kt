@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The floating pill (the original PrimeBox bar): a pill hovering above the content. The selected
 * tab stretches into a tonal pill that pushes its neighbours aside on a spring, its icon sits on a
 * Material cookie that spins a half turn as it lands, and its label slides out of the icon.
 * With glass on, the pill is real frosted / liquid glass and swells under the finger.
 */
@Composable
fun FloatingNavBar(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    glassState: GlassState? = null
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
        if (glassState != null && LocalGlassMode.current != GlassMode.Off) {
            val touch = rememberGlassTouch()
            Box(
                Modifier.fillMaxWidth().widthIn(max = 480.dp).liquidTouch(touch, 1.06f).glassSurface(
                    touch = touch,
                    state = glassState,
                    shape = CircleShape,
                    fallback = scheme.surfaceContainerHigh,
                    tint = scheme.surfaceContainerHigh,
                    rim = scheme.onSurface.copy(alpha = 0.22f),
                    tintAlpha = 0.30f
                )
            ) { dock() }
        } else {
            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
            ) { dock() }
        }
    }
}

@Composable
private fun RowScope.FloatingNavButton(
    item: NavBarItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val reduce = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    // the selected button grows, so its neighbours are pushed aside by the Row's weights
    val weight by animateFloatAsState(
        targetValue = if (selected) 2.25f else 1f,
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
                    imageVector = if (selected) item.selectedIcon else item.icon,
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
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp)
                )
            }
        }
    }
}
