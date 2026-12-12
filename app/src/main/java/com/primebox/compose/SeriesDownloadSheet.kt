package com.primebox.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.primebox.data.Downloader
import com.primebox.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Collections

private fun qLabel(q: Int) = if (q > 0) "${q}p" else "Auto"

/**
 * Download a whole series. Step 1 checks every episode for the qualities it really has, step 2 lets the
 * user pick one quality (with "available for X of N episodes" under each), step 3 lists every episode with a
 * tick, and the ones that do not have that quality say where they are available instead. If any are missing
 * when Download is tapped, a pop-up lists them and offers to skip them or use the nearest quality.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesDownloadSheet(
    title: String,
    poster: String?,
    provider: MainAPI?,
    episodes: List<Episode>,
    cached: (String) -> List<ExtractorLink>?,
    store: (String, List<ExtractorLink>) -> Unit,
    onDismiss: () -> Unit,
    onStarted: (Int, Int) -> Unit,
    /** the series' own detail page, so its downloads group together and can be reopened from Downloads */
    seriesUrl: String = "",
    multiSeason: Boolean = false,
) {
    val context = LocalContext.current
    val results = remember { mutableStateMapOf<Int, List<ExtractorLink>>() }
    var step by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var quality by remember { mutableIntStateOf(-1) }
    val picked = remember { mutableStateListOf<Int>() }
    var confirmMissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val api = provider
        val gate = Semaphore(4)
        coroutineScope {
            episodes.forEachIndexed { i, ep ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        val hit = cached(ep.data)
                        if (hit != null) { results[i] = hit; return@withPermit }
                        val out = Collections.synchronizedList(ArrayList<ExtractorLink>())
                        if (api != null) runCatching {
                            withTimeout(12_000) {
                                api.loadLinks(ep.data, false, { _: SubtitleFile -> }, { out.add(it) })
                            }
                        }
                        val good = out.filter {
                            it.type != ExtractorLinkType.MAGNET && it.type != ExtractorLinkType.TORRENT &&
                                !it.name.contains("dash", true) && !it.url.contains(".mpd", true)
                        }.sortedByDescending { it.quality }
                        if (good.isNotEmpty()) store(ep.data, good)
                        results[i] = good
                    }
                }
            }
        }
        scanning = false
    }

    val qualities = results.values.flatten().map { it.quality }.distinct().sortedDescending()
    fun countFor(q: Int) = results.count { (_, l) -> l.any { it.quality == q } }
    fun linkAt(i: Int, q: Int) = results[i]?.firstOrNull { it.quality == q }
    fun epLabel(i: Int): String {
        val ep = episodes[i]
        val se = buildString {
            ep.season?.let { append("S$it") }
            append("E${ep.episode ?: (i + 1)}")
        }
        return se
    }
    fun epTitle(i: Int): String {
        val n = episodes[i].name?.takeIf { it.isNotBlank() }
        return if (n != null) "${epLabel(i)} · $n" else epLabel(i)
    }

    fun goQuality() {
        if (quality == -1 && qualities.isNotEmpty()) {
            // the highest quality every episode has, else the one the most episodes have
            val want = Store.downloadQuality
            // the chain can end up null when a source reports no quality at all
            quality = (if (want > 0) qualities.minByOrNull { kotlin.math.abs(it - want) } else null)
                ?: qualities.firstOrNull { countFor(it) == episodes.size }
                ?: qualities.maxByOrNull { countFor(it) }
                ?: qualities.firstOrNull()
                ?: -1
        }
        step = 1
    }
    /** True when this episode already has a finished or running download for this series. */
    fun alreadyHave(i: Int): Boolean {
        val ep = episodes[i]
        val number = ep.episode ?: (i + 1)
        return seriesUrl.isNotBlank() && Downloader.forContent(seriesUrl).any {
            it.episode == number && (it.season ?: 0) == (ep.season ?: 0) &&
                (it.state == Downloader.State.DONE || it.state == Downloader.State.RUNNING || it.state == Downloader.State.QUEUED)
        }
    }

    fun goEpisodes() {
        picked.clear()
        // episodes already downloaded start unticked, so a second visit only picks up what is new
        episodes.indices.filter { linkAt(it, quality) != null && !alreadyHave(it) }.forEach { picked.add(it) }
        step = 2
    }

    // as soon as the scan is over, move on to the quality list
    LaunchedEffect(scanning) { if (!scanning && step == 0) goQuality() }

    fun nearest(i: Int, q: Int): ExtractorLink? =
        results[i]?.minWithOrNull(compareBy<ExtractorLink>({ kotlin.math.abs(it.quality - q) }, { -it.quality }))

    fun start(useNearest: Boolean) {
        var started = 0
        var skipped = 0
        val indices = if (useNearest) (picked.toList() + episodes.indices.filter { linkAt(it, quality) == null && results[it].orEmpty().isNotEmpty() }).distinct() else picked.toList()
        for (i in indices.sorted()) {
            val link = linkAt(i, quality) ?: (if (useNearest) nearest(i, quality) else null) ?: continue
            if (Downloader.stateOf(link.url).let { it != null && it != Downloader.State.FAILED }) { skipped++; continue }
            val ep = episodes[i]
            val number = ep.episode ?: (i + 1)
            Downloader.start(
                context,
                Downloader.Item(
                    id = Downloader.idFor(link.url),
                    title = "$title · " + com.primebox.data.EpisodeLabels.full(ep.season, number, ep.name, multiSeason),
                    contentUrl = seriesUrl.ifBlank { null },
                    contentTitle = title,
                    season = ep.season,
                    episode = number,
                    poster = poster,
                    url = link.url,
                    referer = link.referer,
                    headers = link.headers,
                    type = if (link.type == ExtractorLinkType.M3U8) "M3U8" else "VIDEO",
                    quality = link.quality,
                    provider = provider?.name.orEmpty()
                )
            )
            started++
        }
        onStarted(started, skipped)
    }

    val missing = episodes.indices.filter { linkAt(it, quality) == null }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        GlassWindowBlur()
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(
                when (step) { 0 -> "Checking episodes"; 1 -> "Choose quality"; else -> "Choose episodes" },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(280)) { it / 4 * dir } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 4 * dir } + fadeOut(tween(160)))
                },
                label = "seriesDlStep"
            ) { s ->
                Column {
                    when (s) {
                        0 -> {
                            val done = results.size
                            LinearProgressIndicator(
                                progress = { if (episodes.isEmpty()) 1f else done / episodes.size.toFloat() },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Looking up the qualities of every episode · $done of ${episodes.size}", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                                if (done > 0) Button(onClick = { goQuality() }) { Text("Use what is found") }
                            }
                        }
                        1 -> {
                            if (qualities.isEmpty()) {
                                Text("No episode returned a downloadable link.", color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(onClick = onDismiss) { Text("Close") }
                            } else {
                                Column(
                                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    qualities.forEach { q ->
                                        val n = countFor(q)
                                        val full = n == episodes.size
                                        Surface(
                                            shape = RoundedCornerShape(22.dp),
                                            color = if (quality == q) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.fillMaxWidth().clickable { quality = q }
                                        ) {
                                            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = quality == q, onClick = { quality = q })
                                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                                    Text(qLabel(q), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        if (full) "All ${episodes.size} episodes available"
                                                        else "$n of ${episodes.size} episodes available · missing in ${episodes.size - n}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (full) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { goEpisodes() }, enabled = quality != -1, modifier = Modifier.fillMaxWidth()) { Text("Next") }
                            }
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${picked.size} of ${episodes.size} selected · ${qLabel(quality)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val avail = episodes.indices.filter { linkAt(it, quality) != null }
                                    if (picked.size == avail.size) picked.clear() else { picked.clear(); picked.addAll(avail) }
                                }) { Text("Select all") }
                            }
                            Column(
                                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                episodes.indices.forEach { i ->
                                    val ok = linkAt(i, quality) != null
                                    val have = results[i].orEmpty().map { it.quality }.distinct().sortedDescending()
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable(enabled = ok) { if (i in picked) picked.remove(i) else picked.add(i) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = i in picked, enabled = ok,
                                            onCheckedChange = { if (it) picked.add(i) else picked.remove(i) }
                                        )
                                        Column(Modifier.padding(start = 6.dp)) {
                                            Text(epTitle(i), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                            Text(
                                                when {
                                                    ok -> "${qLabel(quality)} ready"
                                                    have.isEmpty() -> "No links found"
                                                    else -> "Available in " + have.joinToString(", ") { qLabel(it) }
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick = { step = 1 }) { Text("Back") }
                                Button(
                                    onClick = { if (missing.isNotEmpty()) confirmMissing = true else start(false) },
                                    enabled = picked.isNotEmpty(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Download ${picked.size}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmMissing) {
        val withLinks = missing.filter { results[it].orEmpty().isNotEmpty() }
        AlertDialog(
            onDismissRequest = { confirmMissing = false },
            title = { Text("Not in ${qLabel(quality)}") },
            text = {
                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${missing.size} episode(s) do not have ${qLabel(quality)}:")
                    missing.take(14).forEach { i ->
                        val have = results[i].orEmpty().map { it.quality }.distinct().sortedDescending()
                        Text(
                            "• ${epLabel(i)}  " + if (have.isEmpty()) "no links" else "available in " + have.joinToString(", ") { qLabel(it) },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (missing.size > 14) Text("+ ${missing.size - 14} more", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (withLinks.isNotEmpty()) TextButton(onClick = { confirmMissing = false; start(true) }) {
                        Text("Download all, nearest quality for these")
                    }
                    if (picked.isNotEmpty()) TextButton(onClick = { confirmMissing = false; start(false) }) {
                        Text("Download ${picked.size} available only")
                    }
                }
            },
            dismissButton = { TextButton(onClick = { confirmMissing = false }) { Text("Cancel") } }
        )
    }
}
