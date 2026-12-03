package com.primebox.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Source loading UI (Material 3): used by the per-title sources sheet and by the
// "all sources" sheet.
//   SpinningBadge    : an icon on a Material 3 shape that slowly turns and breathes while loading
//   SourceHeader     : title, status line and a wavy progress bar
//   SourceSkeletonRows : placeholder link rows that share the app-wide skeleton light band
//   SourceRow        : one link as a segmented M3 row, quality on its own shape
// ---------------------------------------------------------------------------

@Composable
fun SpinningBadge(
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    spin: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp
) {
    val reduce = LocalReduceMotion.current
    val transition = rememberInfiniteTransition(label = "spinBadge")
    val angle by transition.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(7000, easing = LinearEasing)),
        label = "angle"
    )
    val breath by transition.animateFloat(
        0.93f, 1.05f,
        infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (spin && !reduce) {
                        rotationZ = angle
                        scaleX = breath
                        scaleY = breath
                    }
                }
                .background(tone.container(), shape.asShape())
        )
        Icon(icon, contentDescription = null, tint = tone.onContainer(), modifier = Modifier.size(iconSize))
    }
}

/** Sheet header: a living shape, a bold title, a status line and (while loading) wavy progress. */
@Composable
fun SourceHeader(
    title: String,
    subtitle: String,
    status: String,
    loading: Boolean,
    progress: Float? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SpinningBadge(Icons.Filled.PlayArrow, BadgeShape.Cookie9, Tone.Primary, spin = loading)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                status,
                style = MaterialTheme.typography.labelLarge,
                color = if (loading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(tween(200)) + expandVertically(),
            exit = fadeOut(tween(200)) + shrinkVertically()
        ) {
            WavyProgress(progress, Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun SkeletonBar(width: Dp, height: Dp) {
    Box(Modifier.width(width).height(height).skeleton(CircleShape))
}

/** Placeholder rows with the same footprint as [SourceRow]. */
@Composable
fun SourceSkeletonRows(count: Int = 3, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(count) { i ->
            Surface(
                shape = segmentShape(i, count, outer = 24.dp, inner = 6.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).skeleton(BadgeShape.Cookie6.asShape()))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        SkeletonBar(150.dp, 14.dp)
                        Spacer(Modifier.height(8.dp))
                        SkeletonBar(96.dp, 10.dp)
                    }
                    Box(Modifier.size(40.dp).skeleton(CircleShape))
                }
            }
        }
    }
}

/** The quality of a link on its own Material 3 shape; the shape and colour follow the resolution. */
@Composable
fun QualityShape(quality: Int, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val (shape, tone) = when {
        quality >= 2160 -> BadgeShape.Sunny to Tone.Primary
        quality >= 1080 -> BadgeShape.Cookie9 to Tone.Primary
        quality >= 720 -> BadgeShape.Clover4 to Tone.Tertiary
        quality > 0 -> BadgeShape.Cookie6 to Tone.Secondary
        else -> BadgeShape.Pentagon to Tone.Secondary
    }
    Box(
        modifier
            .size(size)
            .background(tone.container(), shape.asShape()),
        contentAlignment = Alignment.Center
    ) {
        Text(
            when {
                quality >= 2160 -> "4K"
                quality > 0 -> "${quality}p"
                else -> "Auto"
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tone.onContainer(),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/** One playable link as a row of a segmented group. */
@Composable
fun SourceRow(
    title: String,
    supporting: String,
    quality: Int,
    index: Int,
    count: Int,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    onDownload: (() -> Unit)? = null,
    compact: Boolean = false,
    /** The title's language (from "[Hindi]" in the title). Every row shows this, not a guess from the link name. */
    language: String? = null
) {
    Surface(
        shape = segmentShape(index, count, outer = 24.dp, inner = 6.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .clip(segmentShape(index, count, outer = 24.dp, inner = 6.dp))
            .clickable(onClick = onPlay)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QualityShape(quality, size = if (compact) 42.dp else 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (language != null) {
                        LanguageFlag(language)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    listOfNotNull(language, supporting).joinToString("  \u2022  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onDownload != null) {
                IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, contentDescription = "Download") }
            }
            FilledTonalIconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play") }
        }
    }
}

/** Reads the audio language out of a source name, e.g. "MovieBox Hindi Audio 1080p". */
fun languageOf(title: String): String? {
    val t = title.lowercase()
    return when {
        t.contains("hindi") -> "Hindi"
        t.contains("tamil") -> "Tamil"
        t.contains("telugu") -> "Telugu"
        t.contains("kannada") -> "Kannada"
        t.contains("malayalam") -> "Malayalam"
        t.contains("bengali") || t.contains("bangla") -> "Bengali"
        t.contains("english") || t.contains("original") -> "English"
        else -> null
    }
}

/** A tiny flag drawn in code: India for Hindi, England for English, neutral otherwise. */
@Composable
fun LanguageFlag(language: String?, modifier: Modifier = Modifier) {
    val neutral = MaterialTheme.colorScheme.surfaceContainerHighest
    val dot = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.size(22.dp, 15.dp).clip(RoundedCornerShape(3.dp))) {
        when (language) {
            "Hindi" -> {
                val h = size.height / 3f
                drawRect(Color(0xFFFF9933), size = Size(size.width, h))
                drawRect(Color.White, topLeft = Offset(0f, h), size = Size(size.width, h))
                drawRect(Color(0xFF138808), topLeft = Offset(0f, h * 2), size = Size(size.width, h))
                drawCircle(Color(0xFF000080), radius = h * 0.30f, center = center)
            }
            "English" -> {
                drawRect(Color(0xFF012169))
                drawRect(Color.White, topLeft = Offset(0f, size.height * 0.38f), size = Size(size.width, size.height / 4f))
                drawRect(Color.White, topLeft = Offset(size.width * 0.38f, 0f), size = Size(size.width / 4f, size.height))
                drawRect(Color(0xFFC8102E), topLeft = Offset(0f, size.height * 0.44f), size = Size(size.width, size.height / 9f))
                drawRect(Color(0xFFC8102E), topLeft = Offset(size.width * 0.44f, 0f), size = Size(size.width / 9f, size.height))
            }
            else -> {
                drawRect(neutral)
                drawCircle(dot, radius = size.minDimension * 0.22f, center = center)
            }
        }
    }
}


/** "4K", "8K", "1080p"... the label a download source shows on its thumbnail. */
fun qualityLabel(quality: Int): String = when {
    quality >= 4320 -> "8K"
    quality >= 2160 -> "4K"
    quality > 0 -> "${quality}p"
    else -> "Auto"
}

/**
 * One source in the Download list: a small thumbnail with the language in its top corner and the
 * quality (4K / 8K / 1080p...) at its bottom, then the title and which source it comes from.
 * Tapping it starts the download flow.
 */
@Composable
fun DownloadSourceRow(
    poster: String?,
    title: String,
    detail: String,
    lang: String?,
    quality: Int,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowShape = segmentShape(index, count, outer = 24.dp, inner = 6.dp)
    Surface(
        shape = rowShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().clip(rowShape).clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 64.dp, height = 96.dp).clip(MaterialTheme.shapes.medium)) {
                PosterArt(poster, title, Modifier.fillMaxSize())
                LanguageBadge(lang, Modifier.align(Alignment.TopEnd))
                Text(
                    qualityLabel(quality),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Icon(
                Icons.Filled.Download,
                contentDescription = "Download",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}
