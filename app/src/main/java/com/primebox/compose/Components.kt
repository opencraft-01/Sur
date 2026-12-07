@file:OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.primebox.data.Card
import com.primebox.data.MediaCard as MediaCard

// ------------------------------------------------------------ shared elements

/** True while a Detail page floats above this one: the page underneath should stop animating on its own. */
val LocalPageCovered = androidx.compose.runtime.compositionLocalOf { false }

/** Holder so screens can take part in shared element transitions. */
class SharedCtx(
    val st: SharedTransitionScope,
    val av: AnimatedVisibilityScope
)

/**
 * Apple-style card expansion: the artwork grows from the card to the full page and back, its corners
 * relaxing from the card's radius to square as it widens (and tightening again on the way home), on a
 * soft spring with no overshoot. No-op without a scope or a key.
 */
@Composable
fun Modifier.sharedPoster(ctx: SharedCtx?, key: String?): Modifier {
    if (ctx == null || key == null) return this
    val screenWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.toPx()
    }
    val clip = remember(screenWidthPx) {
        object : androidx.compose.animation.SharedTransitionScope.OverlayClip {
            override fun getClipPath(
                sharedContentState: androidx.compose.animation.SharedTransitionScope.SharedContentState,
                bounds: androidx.compose.ui.geometry.Rect,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                density: androidx.compose.ui.unit.Density
            ): androidx.compose.ui.graphics.Path {
                val cardRadius = with(density) { 14.dp.toPx() }
                val cardWidth = with(density) { 112.dp.toPx() }
                val t = ((bounds.width - cardWidth) / (screenWidthPx - cardWidth)).coerceIn(0f, 1f)
                val r = cardRadius * (1f - t)
                return androidx.compose.ui.graphics.Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(bounds, androidx.compose.ui.geometry.CornerRadius(r, r)))
                }
            }
        }
    }
    return with(ctx.st) {
        this@sharedPoster.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = ctx.av,
            boundsTransform = { _, _ ->
                // a fixed-length ease: a spring's long tail keeps the page waiting for a settle that nobody can see,
                // and the home page's own artwork only returns once the flight has truly ended
                androidx.compose.animation.core.tween(
                    durationMillis = 480,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
                )
            },
            clipInOverlayDuringTransition = clip
        )
    }
}

/**
 * What the page does around the travelling artwork: its content fades and rises a beat after the
 * artwork starts moving, and on the way out it steps aside quickly so the artwork has the stage.
 */
@Composable
fun Modifier.pageRise(ctx: SharedCtx?): Modifier =
    if (ctx == null) this else with(ctx.av) {
        this@pageRise.animateEnterExit(
            enter = fadeIn(tween(220, delayMillis = 90, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                slideInVertically(tween(380, delayMillis = 60, easing = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))) { it / 40 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 24 }
        )
    }

// ------------------------------------------------------------------- loading

/** Material 3 expressive wavy progress. `progress == null` means indeterminate. */
@Composable
fun WavyProgress(progress: Float?, modifier: Modifier = Modifier) {
    if (progress == null) {
        LinearWavyProgressIndicator(modifier = modifier.fillMaxWidth())
    } else {
        LinearWavyProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier.fillMaxWidth())
    }
}

// -------------------------------------------------------------------- posters

@Composable
private fun BoxScope.TitleFallback(title: String, show: Boolean) {
    if (!show) return
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.Center).padding(10.dp)
    )
}

/** Poster image with shimmer while loading and the title as fallback when it fails. */
@Composable
fun PosterArt(
    poster: String?,
    title: String,
    modifier: Modifier = Modifier,
    showTitleFallback: Boolean = true,
    /** 0 disables the Coil crossfade, which the hero pager needs to avoid ghosting. */
    crossfadeMillis: Int = 250
) {
    val posterCtx = LocalContext.current
    val saved by com.primebox.data.PosterStore.version.collectAsState()
    // a thumbnail saved with a downloaded film is used before the network is
    val model: Any? = remember(poster, saved) { poster?.let { com.primebox.data.PosterStore.resolve(posterCtx, it) } }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (!poster.isNullOrBlank()) {
            // a new url restarts composition, so every change fades in again
            androidx.compose.runtime.key(poster) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(model)
                    .crossfade(crossfadeMillis)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { Box(Modifier.fillMaxSize().shimmer()) },
                error = { TitleFallback(title, showTitleFallback) }
            )
            }
        } else {
            TitleFallback(title, showTitleFallback)
        }
    }
}

/** Small tonal tag such as "HD" / "CAM". */
@Composable
fun QualityBadge(text: String, modifier: Modifier = Modifier, glass: GlassState? = null) {
    if (glass != null && LocalGlassMode.current != GlassMode.Off) {
        Box(
            modifier.glassSurface(
                state = glass,
                shape = MaterialTheme.shapes.extraSmall,
                fallback = MaterialTheme.colorScheme.tertiaryContainer,
                tint = Color.Black,
                rim = Color.White.copy(alpha = 0.3f),
                tintAlpha = 0.22f,
                blur = 10.dp
            )
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        return
    }
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

/** Slanted-edge label shape: the cut edge faces the poster centre, the outer corner follows the card. */
private fun slantShape(cutOnLeft: Boolean, slant: Float = 0.5f) = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val cut = size.height * slant
    if (cutOnLeft) {
        moveTo(cut, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height)
    } else {
        moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width - cut, size.height); lineTo(0f, size.height)
    }
    close()
}

/** Language of the title's source in the poster's top corner: "HINDI", "TAMIL", "MULTILINGUAL"… */
@Composable
fun LanguageBadge(lang: String?, modifier: Modifier = Modifier, cutOnLeft: Boolean = true) {
    if (lang.isNullOrBlank()) return
    val key = lang.trim().lowercase().substringBefore('-')
    val text = if (key == "multi" || key == "all") "MULTILINGUAL" else com.primebox.ext.Languages.name(lang).uppercase()
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        modifier = modifier
            .clip(slantShape(cutOnLeft))
            .background(MaterialTheme.colorScheme.primary)
            .padding(start = if (cutOnLeft) 14.dp else 6.dp, end = if (cutOnLeft) 6.dp else 14.dp, top = 3.dp, bottom = 3.dp)
    )
}

/** Portrait poster (2:3) with the title underneath. `width == null` fills the parent (grids). */
@Composable
fun PosterCard(
    card: MediaCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 120.dp,
    ctx: SharedCtx? = null,
    sharedKey: String? = null,
    showTitle: Boolean = true
) {
    // adult mode shows wide 16:9 cards at a larger size, everything else keeps 2:3 posters
    val wide = com.primebox.data.Store.adultMode
    val cardWidth = if (wide) (width?.times(1.6f) ?: 190.dp) else width
    Column(if (cardWidth != null) modifier.width(cardWidth) else modifier) {
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 2f / 3f)
        ) {
            Box(Modifier.fillMaxSize()) {
                val gs = rememberGlassState()
                Box(Modifier.fillMaxSize().glassSource(gs)) {
                    PosterArt(card.poster, card.name, Modifier.fillMaxSize().sharedPoster(ctx, sharedKey))
                }
                if (!card.quality.isNullOrBlank()) {
                    QualityBadge(card.quality, Modifier.align(Alignment.TopStart).padding(6.dp), gs)
                }
                val titleLang = com.primebox.ext.Languages.fromTitle(card.name)
                val audioTag = when (titleLang) {
                    null -> if (card.name.contains("hindi", true)) "Hindi" else "Multi"
                    "multi" -> "Multi"
                    else -> com.primebox.ext.Languages.name(titleLang)
                }
                QualityBadge(
                    audioTag,
                    Modifier.align(Alignment.TopEnd).padding(6.dp),
                    gs
                )
            }
        }
        if (showTitle) {
            Text(
                card.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp)
            )
        }
    }
}

/** Wide 16:9 card with the title and an optional subtitle (continue watching). */
@Composable
fun LandscapeCard(
    card: MediaCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 196.dp,
    subtitle: String? = null,
    ctx: SharedCtx? = null,
    sharedKey: String? = null
) {
    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        ) {
            Box(Modifier.fillMaxSize()) {
                val gs = rememberGlassState()
                Box(Modifier.fillMaxSize().glassSource(gs)) {
                    PosterArt(card.poster, card.name, Modifier.fillMaxSize().sharedPoster(ctx, sharedKey))
                }
                Box(
                    Modifier.align(Alignment.BottomStart).padding(8.dp).size(28.dp).glassSurface(
                        state = gs,
                        shape = CircleShape,
                        fallback = Color.Black.copy(alpha = 0.45f),
                        tint = Color.Black,
                        rim = Color.White.copy(alpha = 0.3f),
                        tintAlpha = 0.2f,
                        blur = 10.dp
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.padding(4.dp))
                }
                if (!card.quality.isNullOrBlank()) {
                    QualityBadge(card.quality, Modifier.align(Alignment.TopEnd).padding(6.dp), gs)
                }
                LanguageBadge(com.primebox.ext.Languages.fromTitle(card.name) ?: card.lang, Modifier.align(Alignment.TopStart), cutOnLeft = false)
            }
        }
        Text(
            card.name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, top = 6.dp)
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
    }
}

@Composable
fun PosterSkeleton(width: Dp = 120.dp) {
    Box(Modifier.width(width).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).shimmer())
}

// ------------------------------------------------------------------- layout

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onSeeAll != null) {
            TextButton(onClick = onSeeAll) {
                Text("See all")
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Empty / error state with an optional action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.riseIn(0)) { FlowStateIcon(icon) }
        Spacer(Modifier.padding(4.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.riseIn(1)
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.riseIn(2)
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.padding(6.dp))
            androidx.compose.material3.Button(onClick = onAction, modifier = Modifier.riseIn(3)) { Text(actionLabel) }
        }
    }
}

/** Human file size: KB / MB / GB. */
fun fileSizeLabel(value: Long): String = when {
    value <= 0 -> "—"
    value < 1024L * 1024L -> String.format(java.util.Locale.US, "%.0f KB", value / 1024.0)
    value < 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", value / (1024.0 * 1024.0))
    else -> String.format(java.util.Locale.US, "%.2f GB", value / (1024.0 * 1024.0 * 1024.0))
}

/** Formatting helper shared by download / update screens. */
fun bytesLabel(value: Long): String = when {
    value <= 0 -> "0 MB"
    value < 1024 * 1024 -> String.format(java.util.Locale.US, "%.0f KB", value / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", value / (1024.0 * 1024.0))
}
