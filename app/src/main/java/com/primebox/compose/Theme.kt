package com.primebox.compose

import androidx.compose.runtime.remember
import androidx.compose.material3.ColorScheme
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// ---------------------------------------------------------------------------
// Brand colour schemes.
//
// Generated as full Material 3 tonal palettes from the PrimeBox blue seed (#1F80E0) with deep-navy neutrals:
// primary / secondary / tertiary / error / neutral / neutral-variant, mapped to the
// standard light (tone 40/90) and dark (tone 80/30) roles, including the surface
// container ladder. Used when dynamic colour is off or unavailable (Android < 12).
// ---------------------------------------------------------------------------

private val LightScheme = lightColorScheme(
    primary = Color(0xFF025FAC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E2FF),
    onPrimaryContainer = Color(0xFF001C3A),
    secondary = Color(0xFF535E78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8E2FF),
    onSecondaryContainer = Color(0xFF0E1C31),
    tertiary = Color(0xFF7E506F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD7F0),
    onTertiaryContainer = Color(0xFF340B29),
    error = Color(0xFFB22A22),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDBD3),
    onErrorContainer = Color(0xFF390C00),
    background = Color(0xFFF6FAFF),
    onBackground = Color(0xFF171C22),
    surface = Color(0xFFF6FAFF),
    onSurface = Color(0xFF171C22),
    surfaceVariant = Color(0xFFDAE3F1),
    onSurfaceVariant = Color(0xFF3F4753),
    outline = Color(0xFF6F7884),
    outlineVariant = Color(0xFFBEC7D5),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFF2C3138),
    inverseOnSurface = Color(0xFFECF1FA),
    inversePrimary = Color(0xFFAEC6FE),
    surfaceDim = Color(0xFFD5DAE3),
    surfaceBright = Color(0xFFF6FAFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF4FD),
    surfaceContainer = Color(0xFFE9EEF7),
    surfaceContainerHigh = Color(0xFFE3E9F2),
    surfaceContainerHighest = Color(0xFFDDE3EC)
)
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4D8DFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1D3F8F),
    onPrimaryContainer = Color(0xFFDBE6FF),
    secondary = Color(0xFFBBC6E4),
    onSecondary = Color(0xFF253047),
    secondaryContainer = Color(0xFF3B475F),
    onSecondaryContainer = Color(0xFFD8E2FF),
    tertiary = Color(0xFFEBB7D9),
    onTertiary = Color(0xFF4B223F),
    tertiaryContainer = Color(0xFF643856),
    onTertiaryContainer = Color(0xFFFFD7F0),
    error = Color(0xFFFEB4A6),
    onError = Color(0xFF690001),
    errorContainer = Color(0xFF93010C),
    onErrorContainer = Color(0xFFFFDBD3),
    background = Color(0xFF15151D),
    onBackground = Color(0xFFE6E9F2),
    surface = Color(0xFF15151D),
    onSurface = Color(0xFFE6E9F2),
    surfaceVariant = Color(0xFF32323F),
    onSurfaceVariant = Color(0xFFA9B0C3),
    outline = Color(0xFF6B7390),
    outlineVariant = Color(0xFF3A3A47),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFDDE3EC),
    inverseOnSurface = Color(0xFF2C3138),
    inversePrimary = Color(0xFF1F6FE0),
    surfaceDim = Color(0xFF15151D),
    surfaceBright = Color(0xFF353544),
    surfaceContainerLowest = Color(0xFF101016),
    surfaceContainerLow = Color(0xFF1A1A22),
    surfaceContainer = Color(0xFF1F1F29),
    surfaceContainerHigh = Color(0xFF282833),
    surfaceContainerHighest = Color(0xFF32323F)
)

/**
 * App theme: stock Material 3 (colour scheme, typography, shapes).
 *
 * On Android 12+ the scheme follows the wallpaper (Material You) unless the user
 * turned "Dynamic colour" off in Settings.
 *
 * Switching light <-> dark (or dynamic colour on/off) cross-fades every colour of the scheme
 * instead of snapping, so surfaces, text, icons and bars all move together.
 */
@Composable
fun PrimeBoxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    // remembered, so the target is a stable instance and the animation only runs on a real change
    val target = remember(darkTheme, dynamicColor, context) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            darkTheme -> DarkScheme
            else -> LightScheme
        }
    }
    val reduce = rememberReduceMotion()
    val spec: AnimationSpec<Color> = if (reduce) snap() else tween(durationMillis = 560, easing = FastOutSlowInEasing)
    // dark is true AMOLED black behind every screen (CloudStream's Amoled theme); cards and sheets keep their own raised tones
    val trueBlack = remember(target, darkTheme) {
        if (darkTheme) target.copy(
            background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A), surfaceContainer = Color(0xFF111111)
        ) else target
    }
    val colorScheme = trueBlack.animated(spec)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(32.dp)
        ),
        content = content
    )
}

/** This scheme with every colour animated towards its target value. */
@Composable
private fun ColorScheme.animated(spec: AnimationSpec<Color>): ColorScheme {
    @Composable
    fun a(color: Color): Color = animateColorAsState(color, spec, label = "scheme").value

    return copy(
        primary = a(primary),
        onPrimary = a(onPrimary),
        primaryContainer = a(primaryContainer),
        onPrimaryContainer = a(onPrimaryContainer),
        inversePrimary = a(inversePrimary),
        secondary = a(secondary),
        onSecondary = a(onSecondary),
        secondaryContainer = a(secondaryContainer),
        onSecondaryContainer = a(onSecondaryContainer),
        tertiary = a(tertiary),
        onTertiary = a(onTertiary),
        tertiaryContainer = a(tertiaryContainer),
        onTertiaryContainer = a(onTertiaryContainer),
        background = a(background),
        onBackground = a(onBackground),
        surface = a(surface),
        onSurface = a(onSurface),
        surfaceVariant = a(surfaceVariant),
        onSurfaceVariant = a(onSurfaceVariant),
        surfaceTint = a(surfaceTint),
        inverseSurface = a(inverseSurface),
        inverseOnSurface = a(inverseOnSurface),
        error = a(error),
        onError = a(onError),
        errorContainer = a(errorContainer),
        onErrorContainer = a(onErrorContainer),
        outline = a(outline),
        outlineVariant = a(outlineVariant),
        scrim = a(scrim),
        surfaceBright = a(surfaceBright),
        surfaceDim = a(surfaceDim),
        surfaceContainer = a(surfaceContainer),
        surfaceContainerHigh = a(surfaceContainerHigh),
        surfaceContainerHighest = a(surfaceContainerHighest),
        surfaceContainerLow = a(surfaceContainerLow),
        surfaceContainerLowest = a(surfaceContainerLowest)
    )
}
