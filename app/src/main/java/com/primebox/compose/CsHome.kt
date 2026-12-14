package com.primebox.compose

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.primebox.data.MediaCard

/**
 * CloudStream's Home row, measure for measure (home_result_grid.xml, homepage_parent.xml):
 *  - header: 18sp bold title, 12dp padding, an arrow at the end, the whole line opens the full list;
 *  - card: 114x180dp (148x234dp for the extension's "horizontal" rows), 2dp margin, 10dp corners, black behind the poster,
 *    a 50dp fade to black at the foot with the title centred on it (bold, one line), quality on the top left.
 */
@Composable
fun CsRowHeader(title: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = Color(0xFFE9EAEE), modifier = Modifier.weight(1f)
        )
        if (onClick != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, "More", tint = Color.White)
    }
}

@Composable
fun CsPosterCard(
    card: MediaCard,
    big: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ctx: SharedCtx? = null,
    sharedKey: String? = null,
    fill: Boolean = false
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.padding(2.dp)
            .then(if (fill) Modifier.fillMaxWidth().aspectRatio(114f / 180f) else Modifier.size(width = if (big) 148.dp else 114.dp, height = if (big) 234.dp else 180.dp))
            .clip(shape)
            .background(Color.Black)
            .clickable(onClick = onClick)
    ) {
        PosterArt(card.poster, card.name, Modifier.fillMaxSize().sharedPoster(ctx, sharedKey, 10.dp))
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(50.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        )
        Text(
            card.name, color = Color(0xFFE9EAEE), fontWeight = FontWeight.Bold, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 5.dp, end = 5.dp, bottom = 5.dp)
        )
        if (!card.quality.isNullOrBlank()) {
            Text(
                card.quality, color = Color(0xFFE9EAEE), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 1.dp, top = 1.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.85f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}
