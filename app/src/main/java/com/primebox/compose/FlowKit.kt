@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.Button
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
// Shapes, motion and controls ported from Flow (https://github.com/Flow-Tube/Flow),
// `ui/components/shared/{FlowShapes,FlowShapeMotion,FlowConnectedToggleGroup,
// FlowActionButtonPair,FlowStates}.kt`, trimmed to what PrimeBox actually uses.
// ---------------------------------------------------------------------------

/** Portrait / person shape: the 9-sided Material cookie. */
@Composable
fun flowArtistShape(): Shape = MaterialShapes.Cookie9Sided.toShape()

/** Shape behind an action badge or an empty-state icon: the 12-sided Material cookie. */
@Composable
fun flowActionShape(): Shape = MaterialShapes.Cookie12Sided.toShape()

/** The icon of an empty / error state, sitting on the 12-sided cookie. */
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

/** Shapes of button [index] of [count] in a connected group: rounded outer ends, small inner corners. */
@Composable
fun connectedButtonShapes(index: Int, count: Int): ToggleButtonShapes = when (index) {
    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/**
 * Single-choice row of connected toggle buttons (the Material 3 Expressive segmented control):
 * each button morphs its corners as it is pressed and checked.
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
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option.value == selected,
                onCheckedChange = {
                    if (option.value != selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelected(option.value)
                },
                shapes = connectedButtonShapes(index, options.size),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (option.icon != null) {
                    Icon(option.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    option.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** One action of a [FlowActionButtonGroup]. */
class FlowAction(
    val icon: ImageVector,
    val label: String,
    val loading: Boolean = false,
    val onClick: () -> Unit
)

/**
 * A page's main actions as one connected group: [primary] filled and wide, the [extras]
 * icon-only and tonal at the end (Watch now · Download · Share).
 */
@Composable
fun FlowActionButtonGroup(
    primary: FlowAction,
    extras: List<FlowAction>,
    modifier: Modifier = Modifier
) {
    val height = ButtonDefaults.MediumContainerHeight
    val count = 1 + extras.size
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        val lead = connectedButtonShapes(0, count)
        Button(
            onClick = primary.onClick,
            shapes = ButtonShapes(lead.shape, lead.pressedShape),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height)
        ) {
            // while sources are being found the icon becomes the Material 3 (expressive) loading indicator
            androidx.compose.animation.AnimatedContent(
                targetState = primary.loading,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                        androidx.compose.animation.scaleIn(initialScale = 0.6f)) togetherWith
                        (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                            androidx.compose.animation.scaleOut(targetScale = 0.6f))
                },
                label = "watchIcon"
            ) { busy ->
                if (busy) {
                    LoadingIndicator(
                        modifier = Modifier.size(ButtonDefaults.iconSizeFor(height) + 10.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(primary.icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                }
            }
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Text(primary.label, style = ButtonDefaults.textStyleFor(height), maxLines = 1)
        }
        extras.forEachIndexed { i, action ->
            val s = connectedButtonShapes(i + 1, count)
            FilledTonalButton(
                onClick = action.onClick,
                shapes = ButtonShapes(s.shape, s.pressedShape),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.heightIn(min = height)
            ) {
                Icon(
                    action.icon,
                    contentDescription = action.label,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(height))
                )
            }
        }
    }
}
