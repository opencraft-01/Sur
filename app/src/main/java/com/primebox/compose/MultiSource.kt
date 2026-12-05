@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.primebox.ext.ExtensionManager
import com.primebox.ext.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Finds one title across every installed extension: searches each provider, loads the
 * closest match and collects its links. Results stream in one provider at a time.
 */
object MultiSource {

    data class Hit(
        val provider: MainAPI,
        val status: Int, // 0 queued, 1 searching, 2 ready, 3 failed
        val links: List<ExtractorLink> = emptyList(),
        val note: String = ""
    )

    val hits = mutableStateListOf<Hit>()

    var running by mutableStateOf(false)
        private set

    fun reset() {
        hits.clear()
        running = false
    }

    private fun score(query: String, candidate: String): Int {
        val q = query.lowercase().trim()
        val c = candidate.lowercase().trim()
        if (c == q) return 100
        if (c.startsWith(q)) return 80
        if (c.contains(q)) return 60
        val words = q.split(" ").filter { it.length > 2 }
        return words.count { c.contains(it) } * 15
    }

    suspend fun resolve(title: String, currentProvider: String?) {
        if (running) return
        running = true
        val apis = Providers.enabled()
        hits.clear()
        hits.addAll(apis.map { Hit(it, 0) })

        val gate = Semaphore(4)
        withContext(Dispatchers.IO) {
            val jobs = apis.mapIndexed { index, api ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        update(index) { it.copy(status = 1) }
                        val result = runCatching {
                            val found = withTimeout(15_000) { api.search(title) }.orEmpty()
                            val best = found.maxByOrNull { score(title, it.name) }
                            if (best == null || score(title, best.name) < 15) {
                                return@runCatching null
                            }
                            val loaded = withTimeout(15_000) { api.load(best.url) }
                                ?: return@runCatching null
                            val data = when (loaded) {
                                is MovieLoadResponse -> loaded.dataUrl
                                is TvSeriesLoadResponse -> loaded.episodes.firstOrNull()?.data
                                is AnimeLoadResponse -> loaded.episodes.values.flatten().firstOrNull()?.data
                                else -> null
                            } ?: return@runCatching null

                            val collected = ArrayList<ExtractorLink>()
                            runCatching {
                                withTimeout(20_000) {
                                    api.loadLinks(
                                        data = data,
                                        isCasting = false,
                                        subtitleCallback = { _ -> },
                                        callback = { link -> collected.add(link) }
                                    )
                                }
                            }
                            collected.sortedByDescending { it.quality }
                        }
                        result.fold(
                            onSuccess = { links ->
                                if (links.isNullOrEmpty()) {
                                    update(index) { it.copy(status = 3, note = "No playable links") }
                                } else {
                                    update(index) { it.copy(status = 2, links = links) }
                                }
                            },
                            onFailure = { error ->
                                update(index) { it.copy(status = 3, note = human(error)) }
                            }
                        )
                    }
                }
            }
            jobs.awaitAll()
        }
        running = false
    }

    private fun update(index: Int, block: (Hit) -> Hit) {
        val current = hits.getOrNull(index) ?: return
        hits[index] = block(current)
    }

    private fun human(t: Throwable): String {
        val message = t.message.orEmpty()
        return when {
            t is kotlinx.coroutines.TimeoutCancellationException -> "Timed out"
            message.contains("403") -> "Blocked (403)"
            message.contains("404") -> "Not listed"
            message.isNotBlank() -> message.take(70)
            else -> "Failed"
        }
    }
}

/** Sheet listing every extension that carries this title, best results first. */
@Composable
fun MultiSourceSheet(
    title: String,
    currentProvider: String?,
    onPlay: (ExtractorLink, String) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(title) {
        MultiSource.reset()
        MultiSource.resolve(title, currentProvider)
    }

    val total = MultiSource.hits.size
    val done = MultiSource.hits.count { it.status >= 2 }
    val found = MultiSource.hits.count { it.status == 2 }
    val running = MultiSource.running

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        GlassWindowBlur()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SourceHeader(
                title = "All sources",
                subtitle = title,
                status = when {
                    total == 0 && running -> "Preparing\u2026"
                    running -> "Checked $done of $total extensions  \u2022  $found with links"
                    found == 0 -> "No extension had this title"
                    else -> "$found of $total extensions have it"
                },
                loading = running,
                progress = if (total > 0) done.toFloat() / total else null
            )
            Spacer(Modifier.height(14.dp))

            val sorted = MultiSource.hits.sortedWith(
                compareByDescending<MultiSource.Hit> { it.status == 2 }
                    .thenByDescending { it.links.size }
                    .thenBy { it.status == 3 }
            )

            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (total == 0 && running) {
                    item(key = "skeleton") { SourceSkeletonRows(3) }
                }
                items(sorted, key = { it.provider.name }) { hit ->
                    val icon = remember(hit.provider) { ExtensionManager.iconFor(hit.provider) }
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().animateItem()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!icon.isNullOrBlank()) {
                                    coil.compose.AsyncImage(
                                        model = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            hit.provider.name.take(1).uppercase(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        hit.provider.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    when (hit.status) {
                                        0 -> Text("Waiting", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        1 -> Text("Searching\u2026", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                        3 -> Text(
                                            hit.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        else -> Text(
                                            "${hit.links.size} links",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                when (hit.status) {
                                    0, 1 -> SpinningBadge(
                                        Icons.Filled.PlayArrow, BadgeShape.Cookie6,
                                        if (hit.status == 1) Tone.Primary else Tone.Secondary,
                                        spin = hit.status == 1, size = 32.dp, iconSize = 16.dp
                                    )
                                    2 -> ShapedIcon(Icons.Filled.Check, BadgeShape.Cookie9, Tone.Primary, size = 32.dp, iconSize = 18.dp)
                                    else -> ShapedIcon(Icons.Filled.Close, BadgeShape.Pentagon, Tone.Error, size = 32.dp, iconSize = 18.dp)
                                }
                            }
                            if (hit.links.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    hit.links.forEachIndexed { i, link ->
                                        SourceRow(
                                            title = hit.provider.name,
                                            supporting = link.type.name,
                                            quality = link.quality,
                                            index = i,
                                            count = hit.links.size,
                                            onPlay = { onPlay(link, title) },
                                            compact = true,
                                            language = com.primebox.ext.Languages.fromTitle(title)?.let { com.primebox.ext.Languages.name(it) }
                                        )
                                    }
                                }
                            } else if (hit.status < 2) {
                                Spacer(Modifier.height(10.dp))
                                Box(Modifier.fillMaxWidth().height(10.dp).skeleton(RoundedCornerShape(5.dp)))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
