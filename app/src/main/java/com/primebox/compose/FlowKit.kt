package com.primebox.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// Shapes, motion and connected controls in the Flow style, implemented on plain
// Material 3 so the app does not depend on the expressive API (which needs a
// newer compileSdk than this project targets).
// ---------------------------------------------------------------------------

/** Portrait / person shape: a soft, many-sided blob. */
@Composable
fun flowArtistShape(): Shape = RoundedCornerShape(percent = 38)

/** Shape behind an action badge or an empty-state icon. */
@Composable
fun flowActionShape(): Shape = RoundedCornerShape(percent = 44)

/** The icon of an empty / error state, sitting on a rounded blob. */
@Composable
fun FlowStateIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(
        shape = flowActionShape(),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.size(96.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(44.dp), tint = tint)
        }
    }
}

/** Content that springs in after [index] siblings, so a list lands one item at a time. */
@Composable
fun FlowPopIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(8) * 70L)
        pop.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f))
    }
    Box(
        modifier.graphicsLayer {
            val v = pop.value
            scaleX = v
            scaleY = v
            alpha = v.coerceIn(0f, 1f)
        }
    ) { content() }
}

/** One option of a [FlowConnectedToggleGroup]. */
data class FlowToggleOption<T>(val value: T, val label: String, val icon: ImageVector? = null)

/** Rounded outer ends, tighter inner corners: the connected-group look. */
@Composable
fun connectedShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(percent = 50)
    index == 0 -> RoundedCornerShape(
        topStartPercent = 50,
        bottomStartPercent = 50,
        topEndPercent = 22,
        bottomEndPercent = 22
    )
    index == count - 1 -> RoundedCornerShape(
        topStartPercent = 22,
        bottomStartPercent = 22,
        topEndPercent = 50,
        bottomEndPercent = 50
    )
    else -> RoundedCornerShape(percent = 22)
}

/**
 * Single-choice row of connected toggle buttons: the selected option lifts into a
 * tinted pill while the row keeps one continuous shape.
 */
@Composable
fun <T> FlowConnectedToggleGroup(
    options: List<FlowToggleOption<T>>,
    selected: T,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { index, option ->
            val checked = option.value == selected
            val bg by animateColorAsState(
                targetValue = if (checked) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = tween(180),
                label = "flowToggleBg"
            )
            val fg by animateColorAsState(
                targetValue = if (checked) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(180),
                label = "flowToggleFg"
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(connectedShape(index, options.size))
                    .background(bg)
                    .clickable {
                        if (!checked) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelected(option.value)
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (option.icon != null) {
                    Icon(option.icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    option.label,
                    color = fg,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** One action of a [FlowActionButtonGroup]. */
class FlowAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * A page's main actions as one connected group: [primary] filled and wide, the
 * [extras] icon-only and tonal at the end (Watch now · Download · Share).
 */
@Composable
fun FlowActionButtonGroup(
    primary: FlowAction,
    extras: List<FlowAction>,
    modifier: Modifier = Modifier
) {
    val count = 1 + extras.size
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Button(
            onClick = primary.onClick,
            shape = connectedShape(0, count),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
        ) {
            Icon(primary.icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(primary.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        extras.forEachIndexed { i, action ->
            FilledTonalButton(
                onClick = action.onClick,
                shape = connectedShape(i + 1, count),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier.heightIn(min = 52.dp)
            ) {
                Icon(action.icon, contentDescription = action.label, modifier = Modifier.size(18.dp))
            }
        }
    }
}
