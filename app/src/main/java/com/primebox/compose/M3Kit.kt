@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// Shared Material 3 building blocks for the Settings and Extensions screens:
//   - ShapedIcon / CategoryHeader : an icon sitting on a Material 3 shape (MaterialShapes)
//   - SegmentedGroup              : a list of rows that share one rounded group (big outer corners,
//                                   small inner corners), the M3 expressive "segmented list" look
//   - riseIn                      : staggered fade + rise for the first appearance of a block
// Colours, type and shapes all come from the Material 3 theme.
// ---------------------------------------------------------------------------

/** The Material 3 shapes used for icon badges. */
enum class BadgeShape { Cookie9, Cookie6, Cookie12, Clover4, Sunny, Flower, SoftBurst, Pentagon }

@Composable
fun BadgeShape.asShape(): Shape = when (this) {
    BadgeShape.Cookie9 -> MaterialShapes.Cookie9Sided.toShape()
    BadgeShape.Cookie6 -> MaterialShapes.Cookie6Sided.toShape()
    BadgeShape.Cookie12 -> MaterialShapes.Cookie12Sided.toShape()
    BadgeShape.Clover4 -> MaterialShapes.Clover4Leaf.toShape()
    BadgeShape.Sunny -> MaterialShapes.Sunny.toShape()
    BadgeShape.Flower -> MaterialShapes.Flower.toShape()
    BadgeShape.SoftBurst -> MaterialShapes.SoftBurst.toShape()
    BadgeShape.Pentagon -> MaterialShapes.Pentagon.toShape()
}

/** Which Material 3 colour pair a badge uses. */
enum class Tone { Primary, Secondary, Tertiary, Error }

@Composable
fun Tone.container(): Color = when (this) {
    Tone.Primary -> MaterialTheme.colorScheme.primaryContainer
    Tone.Secondary -> MaterialTheme.colorScheme.secondaryContainer
    Tone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer
    Tone.Error -> MaterialTheme.colorScheme.errorContainer
}

@Composable
fun Tone.onContainer(): Color = when (this) {
    Tone.Primary -> MaterialTheme.colorScheme.onPrimaryContainer
    Tone.Secondary -> MaterialTheme.colorScheme.onSecondaryContainer
    Tone.Tertiary -> MaterialTheme.colorScheme.onTertiaryContainer
    Tone.Error -> MaterialTheme.colorScheme.onErrorContainer
}

/**
 * An icon on a Material 3 shape. With [index] >= 0 the badge also pops in: it grows and turns a
 * little on a spring, one badge after another.
 */
@Composable
fun ShapedIcon(
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 26.dp,
    index: Int = -1
) {
    val reduce = LocalReduceMotion.current
    val pop = remember { Animatable(if (index < 0 || reduce) 1f else 0f) }
    if (index >= 0 && !reduce) {
        LaunchedEffect(Unit) {
            delay(index.coerceAtMost(8) * 60L + 80L)
            pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f))
        }
    }
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                val v = pop.value
                scaleX = v
                scaleY = v
                rotationZ = (1f - v) * -50f
            }
            .background(tone.container(), shape.asShape()),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tone.onContainer(), modifier = Modifier.size(iconSize))
    }
}

/** A category title: a big, bold title with its icon on a Material 3 shape to the left. */
@Composable
fun CategoryHeader(
    title: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    modifier: Modifier = Modifier,
    index: Int = -1,
    titleSize: TextUnit = TextUnit.Unspecified
) {
    Row(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShapedIcon(icon, shape, tone, index = index)
        Spacer(Modifier.width(14.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontSize = titleSize,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Shape of row [index] of [count] in a segmented group: big outer corners, small inner corners. */
fun segmentShape(index: Int, count: Int, outer: Dp = 28.dp, inner: Dp = 6.dp): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(outer, outer, inner, inner)
    index == count - 1 -> RoundedCornerShape(inner, inner, outer, outer)
    else -> RoundedCornerShape(inner)
}

/** Collects the rows of a [SegmentedGroup]. */
class SegmentScope {
    internal val rows = mutableListOf<@Composable () -> Unit>()

    fun row(content: @Composable () -> Unit) {
        rows += content
    }
}

/**
 * Rows that share one group: each is its own Material 3 surface, the first and last carry the
 * group's big rounded ends, the ones between carry small corners, with a thin gap between them.
 * Rows animate their size, so a row can open up (an inline picker) without jumping.
 */
@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    build: SegmentScope.() -> Unit
) {
    val rows = SegmentScope().apply(build).rows
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, row ->
            Surface(
                shape = segmentShape(i, rows.size),
                color = container,
                modifier = Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.85f, stiffness = 500f))
            ) { row() }
        }
    }
}

/** Fades a block in while it rises a little, [index] blocks after the first one. Runs once. */
fun Modifier.riseIn(index: Int, distance: Dp = 28.dp): Modifier = composed {
    val reduce = LocalReduceMotion.current
    val p = remember { Animatable(if (reduce) 1f else 0f) }
    if (!reduce) {
        LaunchedEffect(Unit) {
            delay(index.coerceAtMost(8) * 60L)
            p.animateTo(1f, androidx.compose.animation.core.tween(480, easing = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)))
        }
    }
    val px = with(LocalDensity.current) { distance.toPx() }
    graphicsLayer {
        alpha = p.value.coerceIn(0f, 1f)
        translationY = (1f - p.value) * px
    }
}
