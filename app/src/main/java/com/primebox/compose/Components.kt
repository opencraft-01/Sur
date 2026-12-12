@file:OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.State
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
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
fun Modifier.sharedPoster(ctx: SharedCtx?, key: String?, cornerRadius: Dp = 14.dp): Modifier =
    detailTransformSource(ctx, key, cornerRadius)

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
    crossfadeMillis: Int = 250,
    /** When true the artwork is upgraded to the largest the meta API can give. */
    metaArtwork: Boolean = true
) {
    val posterCtx = LocalContext.current
    val saved by com.primebox.data.PosterStore.version.collectAsState()

    // the provider poster shows first; the max-quality one fades in over it
    var metaPoster by remember(title) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LaunchedEffect(title, metaArtwork) {
        if (!metaArtwork || title.isBlank()) return@LaunchedEffect
        metaPoster = com.primebox.data.Meta.artwork(title)
    }
    val shown = metaPoster ?: poster

    // a thumbnail saved with a downloaded film is used before the network is
    val model: Any? = remember(shown, saved) { shown?.let { com.primebox.data.PosterStore.resolve(posterCtx, it) } }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (!shown.isNullOrBlank()) {
            // a new url restarts composition, so every change fades in again
            androidx.compose.runtime.key(shown) {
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

/** A small dark chip on the artwork (quality, audio language). No glass: a card is one flat layer. */
@Composable
fun CardChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        color = Color.White,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        maxLines = 1
    )
}

private val CardCorner = 20.dp

/** springs down a little under the finger and back with a bounce, like Mochy's cards */
@Composable
internal fun rememberPressScale(interaction: androidx.compose.foundation.interaction.MutableInteractionSource): State<Float> {
    val pressed by interaction.collectIsPressedAsState()
    return androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "cardPress"
    )
}

/** Portrait poster (2:3) with the title underneath. `width == null` fills the parent (grids). */
@Composable
fun PosterCard(
    card: MediaCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 132.dp,
    ctx: SharedCtx? = null,
    sharedKey: String? = null,
    showTitle: Boolean = true
) {
    // adult mode shows wide 16:9 cards at a larger size, everything else keeps 2:3 posters
    val wide = com.primebox.data.Store.adultMode
    val cardWidth = if (wide) (width?.times(1.6f) ?: 190.dp) else width
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(CardCorner)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    Column(if (cardWidth != null) modifier.width(cardWidth) else modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (wide) 16f / 9f else 2f / 3f)
                .graphicsLayer { scaleX = press.value; scaleY = press.value }
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(0.8.dp, Color.White.copy(alpha = 0.09f), shape)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        ) {
            PosterArt(card.poster, card.name, Modifier.fillMaxSize().sharedPoster(ctx, sharedKey, CardCorner))
            // a whisper of shade at the foot so the chips and the rank numbers always read
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f))))
            )
            if (!card.quality.isNullOrBlank()) {
                CardChip(card.quality, Modifier.align(Alignment.TopStart).padding(7.dp))
            }
            val titleLang = com.primebox.ext.Languages.fromTitle(card.name)
            val audioTag = when (titleLang) {
                null -> if (card.name.contains("hindi", true)) "Hindi" else "Multi"
                "multi" -> "Multi"
                else -> com.primebox.ext.Languages.name(titleLang)
            }
            CardChip(audioTag, Modifier.align(Alignment.TopEnd).padding(7.dp))
        }
        if (showTitle) {
            Text(
                card.name,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 8.dp)
            )
            card.type?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 1.dp)
                )
            }
        }
    }
}

/** Wide 16:9 card with the title and an optional subtitle (continue watching). */
@Composable
fun LandscapeCard(
    card: MediaCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 210.dp,
    subtitle: String? = null,
    ctx: SharedCtx? = null,
    sharedKey: String? = null
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(CardCorner)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    Column(modifier.width(width)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer { scaleX = press.value; scaleY = press.value }
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(0.8.dp, Color.White.copy(alpha = 0.09f), shape)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        ) {
            PosterArt(card.poster, card.name, Modifier.fillMaxSize().sharedPoster(ctx, sharedKey, CardCorner))
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
            )
            Box(
                Modifier.align(Alignment.BottomStart).padding(10.dp).size(30.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            if (!card.quality.isNullOrBlank()) {
                CardChip(card.quality, Modifier.align(Alignment.TopEnd).padding(7.dp))
            }
            val lang = com.primebox.ext.Languages.fromTitle(card.name) ?: card.lang
            if (!lang.isNullOrBlank()) CardChip(com.primebox.ext.Languages.name(lang), Modifier.align(Alignment.TopStart).padding(7.dp))
        }
        Text(
            card.name,
            fontSize = 13.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 8.dp)
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 1.dp)
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            fontSize = 22.sp,
            lineHeight = 26.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onSeeAll != null) {
            val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val press = rememberPressScale(interaction)
            var pillBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            Row(
                Modifier
                    .onGloballyPositioned { pillBounds = it.boundsInRoot() }
                    .graphicsLayer { scaleX = press.value; scaleY = press.value }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(interactionSource = interaction, indication = null, onClick = {
                        SeeAllOrigin.bounds = pillBounds
                        onSeeAll()
                    })
                    .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("See all", fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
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
