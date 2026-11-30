@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)

package com.primebox.compose

import androidx.compose.foundation.shape.CircleShape
import android.content.Intent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.primebox.data.Downloader
import com.primebox.data.Net
import com.primebox.data.Store
import com.primebox.ext.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Collections

/** Small in-memory caches so reopening a title or a source list is instant (bounded LRU). */
private val detailCache = object : LinkedHashMap<String, LoadResponse>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LoadResponse>?): Boolean = size > 30
}
private val linkCache = object : LinkedHashMap<String, List<ExtractorLink>>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ExtractorLink>>?): Boolean = size > 60
}

@Composable
fun DetailScreen(
    url: String,
    title: String,
    poster: String?,
    apiName: String?,
    sharedKey: String,
    ctx: SharedCtx? = null,
    onBack: () -> Unit,
    onPlay: (ExtractorLink, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val provider: MainAPI? = remember(apiName) {
        Providers.all().firstOrNull { it.name == apiName } ?: Providers.active()
    }

    var response by remember { mutableStateOf<LoadResponse?>(detailCache[url]) }
    var loading by remember { mutableStateOf(response == null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var selectedEpisode by remember { mutableStateOf<Episode?>(null) }
    var sourcesFor by remember { mutableStateOf<String?>(null) } // the episode / movie the sheet is about
    var showSources by remember { mutableStateOf(false) }
    var showAllSources by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf<List<ExtractorLink>>(emptyList()) }
    var linksLoading by remember { mutableStateOf(false) }
    var linksError by remember { mutableStateOf<String?>(null) }
    var autoPlay by remember { mutableStateOf(false) }
    var linksJob by remember { mutableStateOf<Job?>(null) }
    var dlLink by remember { mutableStateOf<ExtractorLink?>(null) }

    var expanded by remember { mutableStateOf(false) }
    var dub by remember { mutableStateOf<DubStatus?>(null) }
    var season by remember { mutableStateOf<Int?>(null) }

    val loaded = response
    val displayTitle = loaded?.name ?: title

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun playLink(link: ExtractorLink) {
        Store.addHistory(
            Store.HistoryEntry(
                title = displayTitle,
                poster = poster,
                provider = provider?.name ?: "",
                url = url,
                time = System.currentTimeMillis()
            )
        )
        showSources = false
        onPlay(link, displayTitle)
    }

    fun fetchLinks(data: String, force: Boolean = false) {
        val api = provider ?: return
        linksJob?.cancel() // answers of an older request must never overwrite the newest one
        sourcesFor = data
        linksError = null
        if (!force) {
            linkCache[data]?.let {
                links = it
                linksLoading = false
                return
            }
        }
        links = emptyList()
        linksLoading = true
        linksJob = scope.launch {
            var failure: String? = null
            val collected = withContext(Dispatchers.IO) {
                // extensions report links from several coroutines at once
                val out = Collections.synchronizedList(ArrayList<ExtractorLink>())
                repeat(2) { attempt ->
                    if (out.isEmpty()) {
                        val result = runCatching {
                            withTimeout(25_000) {
                                api.loadLinks(
                                    data = data,
                                    isCasting = false,
                                    subtitleCallback = { _: SubtitleFile -> },
                                    callback = { link -> out.add(link) }
                                )
                            }
                        }
                        result.exceptionOrNull()?.let { error ->
                            failure = error.message?.take(160) ?: error.javaClass.simpleName
                        }
                        ensureActive()
                        if (out.isEmpty() && attempt == 0) delay(150)
                    }
                }
                out.toList().sortedByDescending { it.quality }
            }
            com.primebox.data.DevLog.log(
                "LINKS",
                if (collected.isEmpty()) "no links for ${sourcesFor ?: data} (failure=$failure)"
                else "${collected.size} link(s) for $data: " +
                    collected.joinToString(", ") { "${it.name} ${it.quality}p" }
            )
            com.primebox.data.DevLog.log(
                "LINKS",
                if (collected.isEmpty()) "no links for $data" + (failure?.let { " — $it" } ?: "")
                else "${collected.size} link(s) for $data: " +
                    collected.joinToString(", ") { "${it.name} ${it.quality}p" }
            )
            links = collected
            linksLoading = false
            if (collected.isEmpty()) {
                linksError = failure?.let { "No source returned a link — $it" }
                    ?: "No playable source found — the site returned no links for this title"
                autoPlay = false
            } else {
                linkCache[data] = collected
            }
        }
    }

    LaunchedEffect(url, reloadTick) {
        if (reloadTick == 0) {
            detailCache[url]?.let {
                response = it
                loading = false
                return@LaunchedEffect
            }
        }
        val api = provider ?: run {
            loading = false
            loadError = "No extension is available for this title"
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        val result = withContext(Dispatchers.IO) { runCatching { withTimeout(20_000) { api.load(url) } } }
        loading = false
        val value = result.getOrNull()
        if (value == null) {
            loadError = result.exceptionOrNull()?.message ?: "Could not load this title"
            return@LaunchedEffect
        }
        detailCache[url] = value
        response = value
        // prefetch sources for a movie so Watch now is instant (not on metered data saver)
        val prefetchData = when (value) {
            is MovieLoadResponse -> value.dataUrl
            is TvSeriesLoadResponse -> value.episodes.firstOrNull()?.data
            is AnimeLoadResponse -> value.episodes.values.flatten().firstOrNull()?.data
            else -> null
        }
        if (prefetchData != null) fetchLinks(prefetchData)
    }

    // ---- derived data ----
    val dubOptions: List<DubStatus> = (loaded as? AnimeLoadResponse)?.episodes?.keys?.toList().orEmpty()
    val episodes: List<Episode> = when (loaded) {
        is TvSeriesLoadResponse -> loaded.episodes
        is AnimeLoadResponse -> {
            val key = dub?.takeIf { loaded.episodes.containsKey(it) } ?: loaded.episodes.keys.firstOrNull()
            key?.let { loaded.episodes[it] }.orEmpty()
        }
        else -> emptyList()
    }
    val seasons = episodes.mapNotNull { it.season }.distinct().sorted()
    val activeSeason = if (seasons.size > 1) (season?.takeIf { it in seasons } ?: seasons.first()) else null
    val shownEpisodes = if (activeSeason == null) episodes else episodes.filter { it.season == activeSeason }

    fun primaryData(): String = when {
        loaded is MovieLoadResponse -> loaded.dataUrl
        else -> selectedEpisode?.data ?: episodes.firstOrNull()?.data ?: url
    }

    fun download(link: ExtractorLink) {
        if (link.type == ExtractorLinkType.MAGNET || link.type == ExtractorLinkType.TORRENT) {
            say("Torrent downloads are not supported")
            return
        }
        Downloader.start(
            context,
            Downloader.Item(
                id = Downloader.idFor(link.url),
                title = displayTitle,
                poster = poster,
                url = link.url,
                referer = link.referer,
                headers = link.headers,
                type = if (link.type == ExtractorLinkType.M3U8) "M3U8" else "VIDEO",
                quality = link.quality,
                provider = provider?.name ?: ""
            )
        )
        say("Download started — see Library")
    }

    /** Opens the confirm sheet (thumbnail, name, size) instead of downloading blindly. */
    fun requestDownload(link: ExtractorLink) {
        if (link.type == ExtractorLinkType.MAGNET || link.type == ExtractorLinkType.TORRENT) {
            say("Torrent downloads are not supported")
            return
        }
        showSources = false
        dlLink = link
    }

    /** Opens the quality list; playback only starts when the user taps a quality. */
    fun watchNow() {
        val data = primaryData()
        autoPlay = false
        showSources = true
        fetchLinks(data)
    }

    // ---- UI ----
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp)
        ) {
            // ---- header: artwork, scrim, title ----
            item {
                Box(Modifier.fillMaxWidth().height(400.dp)) {
                    val glassState = rememberGlassState()
                    Box(Modifier.fillMaxSize().glassSource(glassState)) {
                    PosterArt(
                        loaded?.backgroundPosterUrl ?: loaded?.posterUrl ?: poster,
                        displayTitle,
                        Modifier.fillMaxSize().sharedPoster(ctx, sharedKey)
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.45f),
                                0.35f to Color.Transparent,
                                1f to MaterialTheme.colorScheme.surface
                            )
                        )
                    )
                    }
                    val backTouch = rememberGlassTouch()
                    Box(
                        Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(48.dp)
                            .liquidTouch(backTouch, 1.18f).glassSurface(
                            touch = backTouch,
                            state = glassState,
                            shape = CircleShape,
                            fallback = Color.Black.copy(alpha = 0.4f),
                            tint = Color.Black,
                            rim = Color.White.copy(alpha = 0.28f),
                            tintAlpha = 0.18f
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    }

                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp)) {
                        Text(
                            displayTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            loaded?.year?.toString(),
                            loaded?.type?.name,
                            loaded?.duration?.takeIf { it > 0 }?.let { "$it min" }
                        ).joinToString("  •  ")
                        if (meta.isNotBlank()) {
                            Text(meta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (loading) {
                item { WavyProgress(null, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
            }

            if (loadError != null && loaded == null) {
                item {
                    EmptyState(
                        icon = Icons.Filled.CloudOff,
                        title = "Could not load",
                        body = loadError.orEmpty(),
                        actionLabel = "Retry",
                        onAction = { reloadTick++ }
                    )
                }
            }

            if (loaded != null) {
                // ---- actions ----
                item {
                    FlowActionButtonGroup(
                        primary = FlowAction(
                            Icons.Filled.PlayArrow,
                            if (linksLoading) "Finding sources…" else "Watch now"
                        ) { watchNow() },
                        extras = listOf(
                            FlowAction(Icons.Filled.Search, "All sources") { showAllSources = true },
                            FlowAction(Icons.Filled.Download, "Download") {
                                val ready = linkCache[primaryData()]
                                if (!ready.isNullOrEmpty()) requestDownload(ready.first())
                                else {
                                    autoPlay = false
                                    showSources = true
                                    fetchLinks(primaryData())
                                }
                            },
                            FlowAction(Icons.Filled.Share, "Share") {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Watch $displayTitle\n${loaded.url}")
                                }
                                context.startActivity(Intent.createChooser(send, "Share"))
                            }
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                // ---- tags + plot ----
                loaded.tags?.takeIf { it.isNotEmpty() }?.let { tags ->
                    item {
                        Text(
                            tags.take(5).joinToString("  •  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                val plot = loaded.plot
                if (!plot.isNullOrBlank()) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize()) {
                            Text(
                                plot,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show more") }
                        }
                    }
                }


                // ---- cast ----
                val castList = loaded.actors.orEmpty()
                if (castList.isNotEmpty()) {
                    item {
                        Column {
                            SectionHeader("Cast")
                            androidx.compose.foundation.lazy.LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(castList) { castEntry ->
                                    val actor = castEntry.actor
                                    Column(
                                        Modifier.width(92.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (!actor.image.isNullOrBlank()) {
                                            coil.compose.AsyncImage(
                                                model = actor.image,
                                                contentDescription = actor.name,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(80.dp)
                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                            )
                                        } else {
                                            Box(
                                                Modifier
                                                    .size(80.dp)
                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    actor.name.take(1),
                                                    style = MaterialTheme.typography.titleLarge
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            actor.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        val role = castEntry.roleString ?: castEntry.role?.name
                                        if (!role.isNullOrBlank()) {
                                            Text(
                                                role,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- episodes ----
                if (episodes.isNotEmpty()) {
                    item {
                        Column {
                            SectionHeader("Episodes (${shownEpisodes.size})")
                            if (dubOptions.size > 1 || seasons.size > 1) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (dubOptions.size > 1) {
                                        val activeDub = dub?.takeIf { it in dubOptions } ?: dubOptions.first()
                                        items(dubOptions) { option ->
                                            FilterChip(
                                                selected = option == activeDub,
                                                onClick = { dub = option; season = null },
                                                label = { Text(option.name) }
                                            )
                                        }
                                    }
                                    if (seasons.size > 1) {
                                        items(seasons) { s ->
                                            FilterChip(
                                                selected = s == activeSeason,
                                                onClick = { season = s },
                                                label = { Text("Season $s") }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(shownEpisodes) { index, episode ->
                        val label = buildString {
                            episode.episode?.let { append("E$it  ") }
                            append(episode.name?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episode ?: index + 1}")
                        }
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = if (selectedEpisode == episode) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                        ) {
                        ListItem(
                            headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                val sub = episode.description?.takeIf { it.isNotBlank() }
                                    ?: episode.runTime?.let { "$it min" }
                                if (sub != null) Text(sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = if (!episode.posterUrl.isNullOrBlank()) {
                                {
                                    PosterArt(
                                        episode.posterUrl, label,
                                        Modifier.size(width = 96.dp, height = 54.dp).clip(MaterialTheme.shapes.medium),
                                        showTitleFallback = false
                                    )
                                }
                            } else null,
                            trailingContent = { Icon(Icons.Filled.PlayArrow, contentDescription = "Sources") },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable {
                                selectedEpisode = episode
                                autoPlay = false
                                showSources = true
                                fetchLinks(episode.data)
                            }
                        )
                        }
                    }
                }
            }
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    dlLink?.let { link ->
        DownloadSheet(
            title = displayTitle,
            poster = poster,
            link = link,
            onConfirm = {
                download(link)
                dlLink = null
            },
            onDismiss = { dlLink = null }
        )
    }

    if (showAllSources) {
        MultiSourceSheet(
            title = displayTitle,
            currentProvider = apiName,
            onPlay = { link, name ->
                showAllSources = false
                onPlay(link, name)
            },
            onDismiss = { showAllSources = false }
        )
    }

    // ---- sources sheet ----
    if (showSources) {
        ModalBottomSheet(onDismissRequest = {
            showSources = false
            autoPlay = false
        }, containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)) {
            GlassWindowBlur()
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(
                    "Sources",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Text(
                    selectedEpisode?.takeIf { loaded !is MovieLoadResponse }?.let { it.name ?: "Episode ${it.episode ?: ""}" }
                        ?: displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                )
                if (linksLoading) WavyProgress(null, Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                if (linksError != null && !linksLoading) {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Text(linksError.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { sourcesFor?.let { fetchLinks(it, force = true) } }) { Text("Try again") }
                    }
                }
                links.forEach { link ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                    ListItem(
                        headlineContent = { Text(link.name) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    provider?.name,
                                    "${link.quality}p",
                                    link.type.name
                                ).joinToString("  •  ")
                            )
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { requestDownload(link) }) {
                                    Icon(Icons.Filled.Download, contentDescription = "Download")
                                }
                                FilledTonalIconButton(onClick = { playLink(link) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { playLink(link) }
                    )
                    }
                }
            }
        }
    }
}
