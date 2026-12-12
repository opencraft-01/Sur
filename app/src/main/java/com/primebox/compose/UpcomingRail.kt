package com.primebox.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.primebox.data.Meta

/**
 * "Coming soon" rail: the next unreleased films with the day they arrive, taken
 * from the metadata API rather than from any provider.
 */
@Composable
fun UpcomingRail(onOpen: (Meta.Upcoming) -> Unit) {
    var items by remember { mutableStateOf<List<Meta.Upcoming>>(emptyList()) }

    LaunchedEffect(Unit) {
        items = runCatching { Meta.upcoming() }.getOrDefault(emptyList())
    }
    if (items.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Coming soon",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Box(Modifier.width(8.dp))
            Text(
                "${items.size} titles",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { it.imdbId + it.released }) { up ->
                Card(
                    onClick = { onOpen(up) },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.width(210.dp)
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(118.dp)) {
                            PosterArt(
                                poster = up.poster,
                                title = up.title,
                                modifier = Modifier.fillMaxWidth().height(118.dp),
                                crossfadeMillis = 220,
                                metaArtwork = false
                            )
                        }
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                up.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                prettyDate(up.released),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 2026-12-18 -> 18 Dec 2026 */
private fun prettyDate(iso: String): String = runCatching {
    val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(iso)!!
    java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(d)
}.getOrDefault(iso)
