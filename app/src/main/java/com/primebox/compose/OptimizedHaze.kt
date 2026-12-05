package com.primebox.compose

import androidx.compose.foundation.background
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

// Adapted from BitChord (GPL-3.0, https://github.com/kushagrasinghx/BitChord): OptimizedHaze.kt

/** The blur source of the player: the film itself. Null where there is nothing to blur. */
val LocalVideoHaze = compositionLocalOf<GlassState?> { null }

/** BitChord's frost: heavy blur under a slab of [fill] at [alpha]; [fill] alone where blur can't draw. */
fun menuFrost(fill: Color, alpha: Float = 0.80f, blur: Dp = 24.dp): HazeStyle = HazeStyle(
    backgroundColor = fill,
    tints = listOf(HazeTint(fill.copy(alpha = alpha))),
    blurRadius = blur,
    noiseFactor = 0f,
    fallbackTint = HazeTint(fill.copy(alpha = alpha)),
)

/** Live blur of a moving source (video): sampled at a tenth of the resolution, as BitChord does. */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.liveFrost(state: HazeState, style: HazeStyle): Modifier =
    hazeEffect(state, style) {
        inputScale = HazeInputScale.Fixed(0.10f)
        canDrawArea = { true }
    }

/**
 * Liquid glass over the video (the vendored Kyant0 backdrop engine: blur, lens refraction, dispersion,
 * highlight rim) when [state] is there; a plain translucent [flat] fill when it is not.
 */
fun Modifier.videoGlass(state: GlassState?, shape: Shape, tint: Color, flat: Color, blur: Dp = 20.dp): Modifier =
    if (state == null) this.clip(shape).background(flat)
    else this.clip(shape).glassSurface(
        state = state, shape = shape, fallback = flat, tint = tint,
        rim = Color.White.copy(alpha = 0.28f), tintAlpha = tint.alpha.coerceAtLeast(0.2f), blur = blur
    )
