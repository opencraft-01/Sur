package com.primebox.compose

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Skeleton loading.
//
// Every placeholder in the app reads ONE shared clock, and draws its slice of ONE screen-wide
// light band (positions are taken in window coordinates). So the highlight flows across the whole
// page as a single soft wave instead of every box running its own out-of-step shimmer. The wave
// eases in and out, then rests for a beat before the next pass.
//
// The clock only runs while at least one placeholder is on screen, so there is no idle cost.
// SkeletonClockHost() must be placed once near the root of the app.
// ---------------------------------------------------------------------------

private object SkeletonClock {
    /** 0..1 over one full cycle (sweep + rest). */
    val phase = mutableFloatStateOf(0f)

    /** How many placeholders are currently composed. */
    val users = mutableIntStateOf(0)
}

private const val CYCLE_MS = 1900f
private const val SWEEP_SHARE = 0.78f
private val SweepEasing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)

/** Drives the shared skeleton clock while any placeholder is visible. Place once, at the root. */
@Composable
fun SkeletonClockHost() {
    val active = SkeletonClock.users.intValue > 0
    if (active) {
        LaunchedEffect(Unit) {
            var start = -1L
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (start < 0) start = now
                    val ms = (now - start) / 1_000_000f
                    SkeletonClock.phase.floatValue = (ms % CYCLE_MS) / CYCLE_MS
                }
            }
        }
    }
}

/**
 * Turns a box into a skeleton placeholder: a calm base tone with the shared light band passing
 * through it. Pass the [shape] the real content will have so the placeholder matches it.
 */
fun Modifier.skeleton(shape: Shape = RoundedCornerShape(12.dp)): Modifier = composed {
    val scheme = MaterialTheme.colorScheme
    val base = scheme.surfaceContainerHigh
    val light = scheme.surfaceBright
    val soft = lerp(base, light, 0.45f)

    DisposableEffect(Unit) {
        SkeletonClock.users.intValue++
        onDispose { SkeletonClock.users.intValue-- }
    }

    val density = LocalDensity.current
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val origin = remember { floatArrayOf(0f, 0f) }
    val colors = remember(base, light) { listOf(base, soft, light, soft, base) }

    this
        .clip(shape)
        .onGloballyPositioned {
            val p = it.positionInRoot()
            origin[0] = p.x
            origin[1] = p.y
        }
        .drawBehind {
            drawRect(base)
            val sweep = (SkeletonClock.phase.floatValue / SWEEP_SHARE).coerceIn(0f, 1f)
            if (sweep > 0f && sweep < 1f) {
                val eased = SweepEasing.transform(sweep)
                val band = screenW * 0.95f
                val centre = -band / 2f + (screenW + band) * eased
                // one tilted gradient in window space, shifted into this box's own coordinates
                val startX = centre - band / 2f - origin[0]
                val startY = -origin[1]
                drawRect(
                    Brush.linearGradient(
                        colors = colors,
                        start = Offset(startX, startY),
                        end = Offset(startX + band, startY + band * 0.22f)
                    )
                )
            }
        }
}

/** Kept so existing call sites keep working: the old shimmer is now the shared skeleton. */
fun Modifier.shimmer(): Modifier = skeleton(RoundedCornerShape(0.dp))

// ------------------------------------------------------------------ pieces

@Composable
private fun Bar(width: Dp, height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.width(width).height(height).skeleton(RoundedCornerShape(height / 2)))
}

/** Same footprint as the real hero: full-bleed, title, meta line, two buttons and the dots. */
@Composable
private fun HeroSkeleton() {
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT).skeleton(RoundedCornerShape(0.dp)))
        // same fade into the page as the real hero
        Box(
            Modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT)
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.8f to surface.copy(alpha = 0.82f),
                            1f to surface
                        )
                    )
                }
        )
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Bar(230.dp, 30.dp)
            Spacer(Modifier.height(12.dp))
            Bar(110.dp, 14.dp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(160.dp).height(48.dp).skeleton(CircleShape))
                Box(Modifier.width(48.dp).height(48.dp).skeleton(CircleShape))
            }
        }
    }
}

@Composable
private fun SectionSkeleton(titleWidth: Dp) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Bar(titleWidth, 16.dp)
        Bar(54.dp, 12.dp)
    }
}

@Composable
private fun PosterRowSkeleton() {
    Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) {
            Box(
                Modifier
                    .width(132.dp)
                    .aspectRatio(2f / 3f)
                    .skeleton(RoundedCornerShape(20.dp))
            )
        }
    }
}

@Composable
private fun LandscapeRowSkeleton() {
    Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Column {
                Box(
                    Modifier
                        .width(210.dp)
                        .aspectRatio(16f / 9f)
                        .skeleton(RoundedCornerShape(20.dp))
                )
                Spacer(Modifier.height(8.dp))
                Bar(120.dp, 12.dp, Modifier.padding(start = 2.dp))
                Spacer(Modifier.height(6.dp))
                Bar(64.dp, 10.dp, Modifier.padding(start = 2.dp))
            }
        }
    }
}

/**
 * The whole home screen while it loads: hero, then three section rows, laid out with the same
 * insets, radii and sizes as the real content so nothing jumps when the real rows fade in.
 */
@Composable
fun HomeSkeleton(modifier: Modifier = Modifier) {
    // the bones breathe with Mochy's one soft wave running down the whole page
    BonesHost(modifier.fillMaxWidth()) {
        HeroSkeleton()
        SectionSkeleton(190.dp)
        PosterRowSkeleton()
        SectionSkeleton(140.dp)
        LandscapeRowSkeleton()
        SectionSkeleton(170.dp)
        PosterRowSkeleton()
    }
}
