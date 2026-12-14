@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.primebox.compose

import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.primebox.data.Card
import com.primebox.data.HomeCache

/** The row whose "See all" was tapped; the page reads it so it survives the open animation. */
object SeeAllSession {
    var row: HomeCache.Row? = null
}

/**
 * Full list of one Home row, Mochy-style: a big title that folds away on scroll, a glass band, and cards that
 * rise in one after another. The page itself opens by growing out of the "See all" pill (seeAllReveal).
 */
@Composable
fun SeeAllScreen(ctx: SharedCtx, onOpenDetail: (Card, String) -> Unit, onBack: () -> Unit) {
    val row = SeeAllSession.row
    val items = row?.items.orEmpty()
    val name = row?.name.orEmpty()
    val glassState = rememberGlassState()
    val gridState = rememberLazyGridState()
    val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val titleBlock = 62.dp
    val headerH = statusTop + 18.dp + titleBlock + 12.dp
    val collapsed by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 24 }
    }
    val collapse by androidx.compose.animation.core.animateFloatAsState(
        if (collapsed) 1f else 0f,
        androidx.compose.animation.core.tween(
            700, easing = androidx.compose.animation.core.CubicBezierEasing(0.57f, 0.53f, 0f, 1f)
        ),
        label = "seeAllCollapse"
    )
    val reveal = rememberRevealSeenState()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(
                start = 24.dp, end = 24.dp, top = headerH, bottom = 24.dp + LocalBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().glassSource(glassState)
        ) {
            itemsIndexed(items) { _, card ->
                val key = "grid|$name|${card.url}"
                CsPosterCard(
                    card = card, big = false, fill = true, ctx = ctx, sharedKey = key,
                    onClick = { onOpenDetail(card, key) },
                    modifier = Modifier.revealOnAppear("seeall|$key", reveal, cascade = true)
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(headerH)) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = collapse }.glassBar(glassState))
            Row(
                Modifier.padding(top = statusTop + 18.dp).height(titleBlock).fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.width(14.dp))
                Column(
                    Modifier.weight(1f).graphicsLayer {
                        val sc = 1f - collapse * 0.1f
                        scaleX = sc; scaleY = sc
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                ) {
                    Text(
                        com.primebox.data.UiNames.clean(name), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.6).sp
                        )
                    )
                    Text(
                        "${items.size} titles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { alpha = 1f - collapse }
                    )
                }
            }
        }
    }
}
