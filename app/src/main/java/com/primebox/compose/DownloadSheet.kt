@file:OptIn(ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.primebox.data.Downloader

/**
 * Bottom sheet shown before a download starts: poster, title, source, quality and the
 * file size (read from the server, or estimated for HLS), then Download / Cancel.
 */
@Composable
fun DownloadSheet(
    title: String,
    poster: String?,
    link: ExtractorLink,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val hls = link.type == ExtractorLinkType.M3U8
    var size by remember(link.url) { mutableStateOf<Long?>(null) }
    var probing by remember(link.url) { mutableStateOf(true) }
    val items by Downloader.items.collectAsStateWithLifecycle()
    val existing = items.firstOrNull { it.id == Downloader.idFor(link.url) }
    val alreadyThere = existing != null && existing.state != Downloader.State.FAILED

    LaunchedEffect(link.url) {
        size = Downloader.probeSize(link.url, link.referer, link.headers, hls)
        probing = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        GlassWindowBlur()
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Download", style = MaterialTheme.typography.titleLarge)

            Row(
                Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PosterArt(
                    poster, title,
                    Modifier.size(width = 104.dp, height = 156.dp).clip(MaterialTheme.shapes.large)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        link.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (link.quality > 0) QualityBadge("${link.quality}p")
                        QualityBadge(if (hls) "HLS" else "MP4")
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                            when {
                                probing -> {
                                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text("Checking size…", style = MaterialTheme.typography.labelLarge)
                                }
                                size != null -> Text(
                                    (if (hls) "≈ " else "") + fileSizeLabel(size ?: 0L),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                else -> Text("Size unknown", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onConfirm,
                enabled = !alreadyThere,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    when {
                        existing?.state == Downloader.State.DONE -> "Already downloaded"
                        alreadyThere -> "Already in Library"
                        existing?.state == Downloader.State.FAILED -> "Retry download"
                        else -> "Download"
                    }
                )
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}
