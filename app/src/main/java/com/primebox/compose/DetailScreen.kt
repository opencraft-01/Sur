@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)

package com.primebox.compose

import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.DownloadDone
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import android.content.Intent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import dev.chrisbanes.haze.hazeSource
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
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Notifications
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.primebox.ext.ExtensionManager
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
    onPlay: (ExtractorLink, String) -> Unit,
    onPlayLocal: (java.io.File, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val provider: MainAPI? = remember(apiName) {
        // link extraction must never depend on the home screen's display filter:
        // with adult mode on, Providers.all() only holds adult sources, so a title
        // opened from another source would resolve to the wrong provider and find
        // no links at all. Look through every installed provider first.
        ExtensionManager.providers().firstOrNull { it.name == apiName }
            ?: Providers.all().firstOrNull { it.name == apiName }
            ?: Providers.active()
    }

    var response by remember { mutableStateOf<LoadResponse?>(detailCache[url]) }
    var loading by remember { mutableStateOf(response == null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var selectedEpisode by remember { mutableStateOf<Episode?>(null) }
    var sourcesFor by remember { mutableStateOf<String?>(null) } // the episode / movie the sheet is about
    var settled by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // after the artwork has (nearly) landed: building the rest of the page mid-flight froze the animation
        kotlinx.coroutines.delay(200)
        settled = true
    }
    var showSources by remember { mutableStateOf(false) }
    var showAllSources by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf<List<ExtractorLink>>(emptyList()) }
    var linksLoading by remember { mutableStateOf(false) }
    var linksError by remember { mutableStateOf<String?>(null) }
    var autoPlay by remember { mutableStateOf(false) }
    // true when the sheet was opened from the Download button: rows then show a thumbnail and are tapped to download
    var downloadMode by remember { mutableStateOf(false) }
    var linksJob by remember { mutableStateOf<Job?>(null) }
    var dlLink by remember { mutableStateOf<ExtractorLink?>(null) }
    var showSeriesDl by remember { mutableStateOf(false) }

    var expanded by remember { mutableStateOf(false) }
    var dub by remember { mutableStateOf<DubStatus?>(null) }
    var season by remember { mutableStateOf<Int?>(null) }
    /** episodes gathered from the sibling season entries of the same series */
    var mergedEpisodes by remember { mutableStateOf<List<com.lagradost.cloudstream3.Episode>>(emptyList()) }

    val loaded = response
    val displayTitle = loaded?.name ?: title
    // a title that has not opened yet: Notify instead of Download, a live timer, nothing to play
    val releaseMillis = com.primebox.data.Upcoming.releaseOf(url)
    val upcomingMode = com.primebox.data.Upcoming.isUpcomingTitle(url)
    var notifyOn by remember(url) { mutableStateOf(com.primebox.data.Upcoming.isNotifying(url)) }
    // the language the TITLE says ("[Hindi]"); sources and thumbnails show this, never a guess from a link name
    val titleLangCode = com.primebox.ext.Languages.fromTitle(displayTitle) ?: com.primebox.ext.Languages.fromTitle(title)

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    // the episodes shown right now, kept for the player's Previous / Next buttons (filled once the list is known)
    val queueRef = remember { arrayOfNulls<List<Episode>>(1) }
    val queueMulti = remember { booleanArrayOf(false) }

    fun playLink(link: ExtractorLink) {
        com.primebox.data.DevLog.log("DETAIL", "play \"$displayTitle\" ${link.quality}p type=${link.type.name} host=${runCatching { android.net.Uri.parse(link.url).host }.getOrNull()}")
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
        val list = queueRef[0].orEmpty()
        val at = list.indexOfFirst { it.data == sourcesFor }
        if (at >= 0 && list.size > 1) {
            val multi = queueMulti[0]
            val entries = list.mapIndexed { i, e ->
                PlayQueue.Entry(
                    "$displayTitle · " + com.primebox.data.EpisodeLabels.full(e.season, e.episode ?: (i + 1), e.name, multi),
                    e.data
                )
            }
            PlayQueue.set(provider, entries, at, link.quality)
            onPlay(link, entries[at].title)
        } else {
            PlayQueue.clear()
            onPlay(link, displayTitle)
        }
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
                repeat(1) { attempt ->
                    if (out.isEmpty()) {
                        val result = runCatching {
                            withTimeout(15_000) {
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
                out.filterNot { it.name.contains("dash", true) || it.url.contains(".mpd", true) }
                    .sortedByDescending { it.quality }
            }
            com.primebox.data.DevLog.log(
                "LINKS",
                if (collected.isEmpty()) "no links for ${sourcesFor ?: data} (failure=$failure)"
                else "${collected.size} link(s) for $data: " +
                    collected.joinToString(", ") { "${it.name} ${it.quality}p" }
            )
            // MovieBox answers with one playable stream: start it without a quality list.
            // In adult mode the highest resolution always wins, like a browser does.
            val adult = com.primebox.data.Store.adultMode
            val directPlay = provider?.name?.contains("MovieBox", true) == true || adult
            if (directPlay && collected.isNotEmpty() && !linksLoading) {
                val best = if (adult) {
                    collected.maxByOrNull { it.quality } ?: collected.first()
                } else collected.first()
                com.primebox.data.DevLog.log(
                    "LINKS",
                    (if (adult) "adult best quality: " else "direct play: ") +
                        "${best.name} ${best.quality}p"
                )
                playLink(best)
            }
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
        // no network: the copy kept with the downloaded episodes shows the whole page, no waiting
        if (!com.primebox.data.Net.isOnline(context)) {
            val offline = withContext(Dispatchers.IO) { com.primebox.data.DetailSnapshots.restore(context, api, url) }
            if (offline != null) {
                com.primebox.data.DevLog.log("DETAIL", "offline: page rebuilt from the saved copy")
                response = offline
                loading = false
                return@LaunchedEffect
            }
        }
        val result = withContext(Dispatchers.IO) { runCatching { withTimeout(20_000) { api.load(url) } } }
        loading = false
        val value = result.getOrNull()
        if (value == null) {
            val saved = withContext(Dispatchers.IO) { com.primebox.data.DetailSnapshots.restore(context, api, url) }
            if (saved != null) {
                com.primebox.data.DevLog.log("DETAIL", "load failed: page rebuilt from the saved copy")
                response = saved
                return@LaunchedEffect
            }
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
        if (prefetchData != null && !com.primebox.data.Upcoming.isUpcomingTitle(url)) {
            if (com.primebox.data.Net.shouldSaveData(context)) {
                com.primebox.data.DevLog.log("DATA", "data saver: source prefetch skipped on mobile data")
            } else {
                fetchLinks(prefetchData)
            }
        }
    }

    // MovieBox and friends publish one entry per season with no season numbers on the
    // episodes: pull the siblings in so the page can offer a season selector.
    // (CloudStream shows the extension's own episode list as it is; the season merge through search is switched off)
    LaunchedEffect(loaded, url) { mergedEpisodes = emptyList() }

    // ---- derived data ----
    val dubOptions: List<DubStatus> = (loaded as? AnimeLoadResponse)?.episodes?.keys?.toList().orEmpty()
    val episodes: List<Episode> = com.primebox.data.EpisodeOrder.csList(when {
        else -> when (loaded) {
        is TvSeriesLoadResponse -> loaded.episodes
        is AnimeLoadResponse -> {
            val key = dub?.takeIf { loaded.episodes.containsKey(it) } ?: loaded.episodes.keys.firstOrNull()
            key?.let { loaded.episodes[it] }.orEmpty()
        }
        else -> emptyList()
        }
    })
    val seasons = episodes.mapNotNull { it.season }.distinct().sorted()
    val activeSeason = if (seasons.size > 1) (season?.takeIf { it in seasons } ?: seasons.first()) else null
    val ascEpisodes = (if (activeSeason == null) episodes else episodes.filter { it.season == activeSeason })
    // CloudStream: more than 30 episodes are split in ranges of 20, the sort works inside the range shown
    val episodeRanges = com.primebox.data.EpisodeOrder.ranges(ascEpisodes)
    var rangeIndex by rememberSaveable(activeSeason) { mutableIntStateOf(0) }
    val activeRange = rangeIndex.coerceIn(0, episodeRanges.lastIndex.coerceAtLeast(0))
    val sortOptions = com.primebox.data.EpisodeOrder.sortOptions(episodeRanges.getOrElse(activeRange) { emptyList() })
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    val activeSort = com.primebox.data.EpisodeOrder.Sort.entries.getOrNull(sortIndex)?.takeIf { it in sortOptions }
        ?: com.primebox.data.EpisodeOrder.Sort.NumberAsc
    val shownEpisodes = com.primebox.data.EpisodeOrder.sorted(episodeRanges.getOrElse(activeRange) { emptyList() }, activeSort)
    var pickSheet by remember { mutableStateOf<String?>(null) }
    queueRef[0] = ascEpisodes // next / previous always follow the episode numbers
    queueMulti[0] = seasons.size > 1

    // ---- what of this title is already on the phone ----
    val myDownloads by Downloader.items.collectAsStateWithLifecycle()
    val titleDownloads = myDownloads.filter { it.contentUrl == url }
    // keep a copy of this page with the downloads, so it opens offline
    LaunchedEffect(loaded, episodes.size, titleDownloads.size) {
        val r = loaded ?: return@LaunchedEffect
        if (titleDownloads.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) { com.primebox.data.DetailSnapshots.save(context, url, r, episodes) }
    }
    /** The best download of one episode: a finished one first, else whichever is furthest along. */
    fun downloadOf(ep: Episode, index: Int): Downloader.Item? {
        val number = ep.episode ?: (index + 1)
        return titleDownloads
            .filter { it.episode == number && (it.season ?: 0) == (ep.season ?: 0) }
            .maxByOrNull { (if (it.state == Downloader.State.DONE) 1000 else 0) + it.progress }
    }
    val isSeries = loaded != null && loaded !is MovieLoadResponse && shownEpisodes.isNotEmpty()
    val anyEpisodeDownloaded = isSeries && shownEpisodes.withIndex().any { (i, e) ->
        downloadOf(e, i)?.let { it.state != Downloader.State.FAILED } == true
    }
    val everythingDownloaded = if (isSeries) {
        shownEpisodes.withIndex().all { (i, e) -> downloadOf(e, i)?.state == Downloader.State.DONE }
    } else titleDownloads.any { it.state == Downloader.State.DONE }

    fun primaryData(): String = when {
        loaded is MovieLoadResponse -> loaded.dataUrl
        else -> selectedEpisode?.data ?: episodes.firstOrNull()?.data ?: url
    }

    fun download(link: ExtractorLink) {
        com.primebox.data.DevLog.log("DETAIL", "download confirmed: ${link.quality}p type=${link.type.name}")
        if (link.type == ExtractorLinkType.MAGNET || link.type == ExtractorLinkType.TORRENT) {
            say("Torrent downloads are not supported")
            return
        }
        // one episode of a series gets its own name ("Title · Episode 3") and remembers which series it belongs to
        val ep: Episode? = if (loaded is MovieLoadResponse) null else (selectedEpisode ?: shownEpisodes.firstOrNull())
        val epNumber: Int? = ep?.let { it.episode ?: (shownEpisodes.indexOf(it).takeIf { i -> i >= 0 }?.plus(1) ?: 1) }
        Downloader.start(
            context,
            Downloader.Item(
                id = Downloader.idFor(link.url),
                title = if (ep != null && epNumber != null)
                    "$displayTitle · " + com.primebox.data.EpisodeLabels.full(ep.season, epNumber, ep.name, seasons.size > 1)
                else displayTitle,
                contentUrl = url,
                contentTitle = displayTitle,
                season = ep?.season,
                episode = epNumber,
                poster = poster,
                url = link.url,
                referer = link.referer,
                headers = link.headers,
                type = if (link.type == ExtractorLinkType.M3U8) "M3U8" else "VIDEO",
                quality = link.quality,
                provider = provider?.name ?: ""
            )
        )
    }

    /** Opens the confirm sheet (thumbnail, name, size) instead of downloading blindly. */
    fun requestDownload(link: ExtractorLink) {
        com.primebox.data.DevLog.log("DETAIL", "download tapped: ${link.quality}p")
        if (link.type == ExtractorLinkType.MAGNET || link.type == ExtractorLinkType.TORRENT) {
            say("Torrent downloads are not supported")
            return
        }
        showSources = false
        dlLink = link
    }

    /** Download button: a series gets the quality-and-episodes flow, a film the plain quality list. */
    fun openDownload() {
        if (shownEpisodes.size > 1) {
            com.primebox.data.DevLog.log("DETAIL", "series download: ${episodes.size} episodes")
            showSeriesDl = true
        } else {
            autoPlay = false
            downloadMode = true
            showSources = true
            fetchLinks(primaryData())
        }
    }

    /** Opens the quality list; playback only starts when the user taps a quality. */
    fun watchNow() {
        com.primebox.data.DevLog.log("DETAIL", "Watch now tapped for \"$displayTitle\"")
        val data = primaryData()
        autoPlay = false
        downloadMode = false
        showSources = true
        fetchLinks(data)
    }

    // ---- UI ----
    Box(Modifier.fillMaxSize().detailTransformTarget(ctx, sharedKey).background(MaterialTheme.colorScheme.surface)) {
        // The colour behind the title, the chips and Watch now lives here, BEHIND the list, and follows the scroll.
        // (Inside the header item it vanished as soon as the header scrolled off, even though Watch now was
        // still on screen, and came back late when scrolling up again.)
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val echoLeaving = ctx?.av?.transition?.targetState == androidx.compose.animation.EnterExitState.PostExit
        var echoOn by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(if (sharedKey.startsWith("hero|")) 40L else 260L); echoOn = true
        }
        var blurReadyOuter by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(260); blurReadyOuter = true }
        val echoAlpha by androidx.compose.animation.core.animateFloatAsState(
            if (echoOn && !echoLeaving) 1f else 0f,
            androidx.compose.animation.core.tween(if (echoOn && !echoLeaving) 320 else 80),
            label = "detailEchoA"
        )
        Box(
            Modifier.fillMaxWidth()
                .requiredHeight(520.dp)
                .offset {
                    val info = listState.layoutInfo.visibleItemsInfo
                    val first = info.firstOrNull { it.index == 0 }
                    val second = info.firstOrNull { it.index == 1 }
                    val y = when {
                        first != null -> first.offset + 270.dp.roundToPx()
                        second != null -> second.offset + (270.dp - 460.dp).roundToPx()
                        else -> -10000
                    }
                    androidx.compose.ui.unit.IntOffset(0, y)
                }
                .graphicsLayer {
                    alpha = echoAlpha
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent, 0.22f to Color.Black, 0.72f to Color.Black, 1f to Color.Transparent
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
        ) {
            // the picture's LOWER part, stretched and blurred: the colour the artwork itself ends in, so the two read as one
            PosterArt(
                loaded?.backgroundPosterUrl ?: loaded?.posterUrl ?: poster, displayTitle,
                Modifier.fillMaxSize()
                    .blur(56.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer {
                        scaleY = 1.5f
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    },
                crossfadeMillis = 0
            )
            // keeps the text on it readable
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        }
GlassPage(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding() + 24.dp)
        ) {
            // ---- header: artwork, scrim, title ----
            item {
                // Opened from the hero, the artwork box starts exactly as tall as the hero (so the picture,
                // its crop and the title near its bottom edge line up with the card it grew from), then eases
                // down to the normal height once landed, and back up as the page leaves.
                val fromHero = sharedKey.startsWith("hero|")
                var heroLanded by remember { mutableStateOf(!fromHero) }
                androidx.compose.runtime.LaunchedEffect(Unit) { if (fromHero) { kotlinx.coroutines.delay(420); heroLanded = true } }
                val leavingNow = ctx?.av?.transition?.targetState == androidx.compose.animation.EnterExitState.PostExit
                val headerH by androidx.compose.animation.core.animateDpAsState(
                    if (fromHero && (!heroLanded || leavingNow)) HERO_HEIGHT + 60.dp else 460.dp,
                    androidx.compose.animation.core.tween(
                        if (fromHero && (!heroLanded || leavingNow)) 180 else 460,
                        easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
                    ),
                    label = "detailHeaderH"
                )
                Box(Modifier.fillMaxWidth().height(headerH)) {
                    val glassState = rememberGlassState()
                    val topBlurH = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 60.dp
                    val surfaceC = MaterialTheme.colorScheme.surface
                    // The travelling artwork is drawn without any of the page's own decoration (gradient, sharp
                    // backdrop, blur). So that nothing snaps when the flight ends or begins, that decoration
                    // fades in after the landing and out the instant the page starts to leave.
                    val leaving = ctx?.av?.transition?.targetState == androidx.compose.animation.EnterExitState.PostExit
                    // (kept outside this list item: scrolling the header away and back must not replay the fade-in)
                    val chromeOn = echoOn
                    val chrome by androidx.compose.animation.core.animateFloatAsState(
                        if (chromeOn && !leaving) 1f else 0f,
                        androidx.compose.animation.core.tween(if (chromeOn && !leaving) 320 else 80),
                        label = "detailChrome"
                    )
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                // The artwork's lower part fades to nothing, so the colour behind the list shows through
                                // and there is no edge at all where the picture ends. While it flies (chrome = 0) it stays whole.
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Black,
                                        0.50f to Color.Black,
                                        1f to Color.Black.copy(alpha = 1f - chrome)
                                    ),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                )
                            }
                            .glassSource(glassState)
                    ) {
                    // The shared element is always the SAME image the card showed, so it flies out and
                    // lands back without swapping pictures mid-flight. The sharper backdrop fades in
                    // over it once the screen has settled, and goes again as the screen leaves.
                    PosterArt(
                        poster ?: loaded?.posterUrl ?: loaded?.backgroundPosterUrl,
                        displayTitle,
                        Modifier.fillMaxSize()
                    )
                    val sharp = loaded?.backgroundPosterUrl ?: loaded?.posterUrl
                    if (settled && sharp != null && sharp != poster && chrome > 0.01f) {
                        PosterArt(sharp, displayTitle, Modifier.fillMaxSize().graphicsLayer { alpha = chrome }, crossfadeMillis = 0)
                    }
                    Box(
                        Modifier.fillMaxSize().graphicsLayer { alpha = chrome }.background(
                            Brush.verticalGradient(
                                0f to surfaceC.copy(alpha = 0.35f),
                                0.25f to Color.Transparent,
                                1f to Color.Transparent
                            )
                        )
                    )
                    }
                    // the blur strips sit NEXT TO the artwork they sample (inside it they would sample themselves),
                    // and arrive once the page has settled so building them never costs a frame of the flight
                    val blurReady = blurReadyOuter
                    val blurAlpha by androidx.compose.animation.core.animateFloatAsState(
                        if (blurReady) 1f else 0f, androidx.compose.animation.core.tween(300), label = "detailBlurIn"
                    )
                    if (LocalGlassMode.current != GlassMode.Off && blurReady &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    ) {
                        // the artwork's own blurred copy, masked to the top and bottom strips: no backdrop capture
                        val topPx = with(androidx.compose.ui.platform.LocalDensity.current) { topBlurH.toPx() }
                        val botPx = with(androidx.compose.ui.platform.LocalDensity.current) { 170.dp.toPx() }
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    alpha = blurAlpha * chrome
                                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    val h = size.height
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0f to Color.Black,
                                            (topPx / h).coerceIn(0f, 0.45f) to Color.Transparent,
                                            ((h - botPx) / h).coerceIn(0.5f, 1f) to Color.Transparent,
                                            1f to Color.Black
                                        ),
                                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                    )
                                    // same fade-out as the artwork, so the blurred strip never ends in an edge either
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0f to Color.Black,
                                            0.50f to Color.Black,
                                            1f to Color.Black.copy(alpha = 1f - chrome)
                                        ),
                                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                                    )
                                }
                        ) {
                            PosterArt(
                                loaded?.backgroundPosterUrl ?: loaded?.posterUrl ?: poster, displayTitle,
                                Modifier.fillMaxSize().blur(24.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded),
                                crossfadeMillis = 0
                            )
                        }
                    }
                    val backTouch = rememberGlassTouch()
                    Box(
                        Modifier.align(Alignment.TopStart).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility).padding(start = 18.dp, top = 8.dp).size(48.dp)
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

                    val titleA by androidx.compose.animation.core.animateFloatAsState(
                        if (!fromHero || (heroLanded && !leavingNow)) 1f else 0f,
                        androidx.compose.animation.core.tween(if (!fromHero || (heroLanded && !leavingNow)) 260 else 80),
                        label = "detailTitleA"
                    )
                    Column(Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = titleA }.padding(horizontal = 24.dp)) {
                        // the countdown runs right above the title; the title itself stays
                        if (upcomingMode) {
                            if (releaseMillis != null) CountdownTimer(releaseMillis)
                            else Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    "Coming soon",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        Text(
                            displayTitle,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.8).sp
                            ),
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            loaded?.year?.toString(),
                            loaded?.type?.name,
                            loaded?.duration?.takeIf { it > 0 }?.let { "$it min" }
                        ).joinToString("  •  ")
                        if (meta.isNotBlank()) {
                            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                meta.split("  \u2022  ").forEachIndexed { i, part ->
                                    Surface(
                                        shape = CircleShape,
                                        color = if (i == 0) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            part,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (i == 0) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (loading) {
                item { WavyProgress(null, Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) }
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

            if (loaded != null && settled) {
                // ---- actions ----
                if (upcomingMode) item {
                    FlowActionButtonGroup(
                        primary = FlowAction(
                            if (notifyOn) Icons.Filled.Check else Icons.Filled.Notifications,
                            if (notifyOn) "Notified" else "Notify"
                        ) {
                            notifyOn = com.primebox.data.Upcoming.toggleNotify(context, url, displayTitle, poster, releaseMillis)
                        },
                        extras = listOf(
                            FlowAction(Icons.Filled.Share, "Share") {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Coming soon: $displayTitle\n" + com.primebox.data.DeepLink.shareUrl(loaded.url))
                                }
                                context.startActivity(Intent.createChooser(send, "Share"))
                            }
                        ),
                        modifier = Modifier.riseIn(0, 20.dp).padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                }
                if (!upcomingMode) item {
                    // these providers stream nothing usable, so they only offer Download
                    val playable = provider?.name?.let {
                        it.contains("MovieBox", true) || it.contains("MaxQ", true)
                    } ?: true
                    FlowActionButtonGroup(
                        primary = if (playable) FlowAction(
                            Icons.Filled.PlayArrow,
                            if (linksLoading) "Finding sources…" else "Watch now",
                            loading = linksLoading
                        ) { watchNow() } else FlowAction(
                            if (everythingDownloaded) Icons.Filled.DownloadDone else Icons.Filled.Download,
                            if (linksLoading) "Finding links…" else if (everythingDownloaded) "Downloaded" else "Download",
                            loading = linksLoading
                        ) { if (everythingDownloaded) DownloadToast.show(displayTitle, poster, "Already downloaded") else openDownload() },
                        extras = listOf(
                            *if (playable) arrayOf(
                                FlowAction(if (everythingDownloaded) Icons.Filled.DownloadDone else Icons.Filled.Download, if (everythingDownloaded) "Downloaded" else "Download") {
                                    if (everythingDownloaded) DownloadToast.show(displayTitle, poster, "Already downloaded") else openDownload()
                                }
                            ) else emptyArray(),
                            FlowAction(Icons.Filled.Share, "Share") {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Watch $displayTitle\n" + com.primebox.data.DeepLink.shareUrl(loaded.url))
                                }
                                context.startActivity(Intent.createChooser(send, "Share"))
                            }
                        ),
                        modifier = Modifier.riseIn(0, 20.dp).padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                }

                // ---- tags + plot ----
                loaded.tags?.takeIf { it.isNotEmpty() }?.let { tags ->
                    item {
                        androidx.compose.foundation.lazy.LazyRow(
                            Modifier.riseIn(1, 20.dp),
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(tags.take(8)) { tag ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        tag,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                val plot = loaded.plot
                if (!plot.isNullOrBlank()) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.riseIn(2, 20.dp).padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth()
                        ) {
                        Column(Modifier.padding(16.dp).animateContentSize()) {
                            DetailSection("Storyline", Icons.Filled.Description, BadgeShape.Cookie9, Tone.Primary)
                            Spacer(Modifier.height(10.dp))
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
                }


                // ---- cast ----
                val castList = loaded.actors.orEmpty()
                if (castList.isNotEmpty()) {
                    item {
                        Column {
                            DetailSection("Cast", Icons.Filled.Groups, BadgeShape.Clover4, Tone.Tertiary, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                            androidx.compose.foundation.lazy.LazyRow(
                                contentPadding = PaddingValues(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(castList) { castIndex, castEntry ->
                                    val actor = castEntry.actor
                                    val actorShape = CastShapes[castIndex % CastShapes.size].asShape()
                                    Column(
                                        Modifier.width(96.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (!actor.image.isNullOrBlank()) {
                                            coil.compose.AsyncImage(
                                                model = actor.image,
                                                contentDescription = actor.name,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(88.dp)
                                                    .clip(actorShape)
                                            )
                                        } else {
                                            Box(
                                                Modifier
                                                    .size(88.dp)
                                                    .clip(actorShape)
                                                    .background(MaterialTheme.colorScheme.secondaryContainer),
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
                if (episodes.isNotEmpty() && !upcomingMode) {
                    item {
                        Column {
                            val seasonNames = (loaded as? com.lagradost.cloudstream3.EpisodeResponse)?.seasonNames
                            if (dubOptions.size > 1) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val activeDub = dub?.takeIf { it in dubOptions } ?: dubOptions.first()
                                    items(dubOptions) { option ->
                                        FilterChip(
                                            selected = option == activeDub,
                                            onClick = { dub = option; season = null },
                                            label = { Text(option.name) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            // CloudStream's row: Season, range (long lists), sort, download all
                            Row(
                                Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (seasons.size > 1) {
                                    EpisodeBarButton(com.primebox.data.EpisodeOrder.seasonLabel(seasonNames, activeSeason), chevron = true) { pickSheet = "season" }
                                }
                                if (episodeRanges.size > 1) {
                                    EpisodeBarButton(com.primebox.data.EpisodeOrder.rangeLabel(episodeRanges[activeRange]), chevron = true) { pickSheet = "range" }
                                }
                                if (ascEpisodes.size > 1) {
                                    EpisodeBarButton(activeSort.button(true), chevron = false) { pickSheet = "sort" }
                                }
                                androidx.compose.material3.IconButton(onClick = { showSeriesDl = true }) {
                                    Icon(Icons.Filled.Download, "Download all episodes", modifier = Modifier.size(34.dp))
                                }
                            }
                            Text(
                                "${ascEpisodes.size} ${if (ascEpisodes.size == 1) "Episode" else "Episodes"}",
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 12.dp)
                            )
                        }
                    }
                    itemsIndexed(shownEpisodes, key = { index, ep -> "ep|$index|${ep.season}|${ep.episode}" }) { index, episode ->
                        val number = episode.episode ?: (index + 1)
                        // CloudStream: no name (or just "Episode N") -> "Episode N", otherwise "N. name"
                        val label = com.primebox.data.EpisodeOrder.label(episode.name, number)
                        // the episode's own picture only; with none the tile stays plain (CloudStream shows no poster then)
                        val thumbUrl = episode.posterUrl?.takeIf { it.isNotBlank() }
                        val epDl = downloadOf(episode, index)
                        val epDone = epDl?.state == Downloader.State.DONE
                        val epBusy = epDl != null && (epDl.state == Downloader.State.RUNNING ||
                            epDl.state == Downloader.State.QUEUED || epDl.state == Downloader.State.PAUSED)
                        // once something of the series is on the phone, the episodes that are not get dimmed
                        val epDim = anyEpisodeDownloaded && !epDone && !epBusy
                        val epDimAlpha by androidx.compose.animation.core.animateFloatAsState(
                            if (epDim) 0.5f else 1f, androidx.compose.animation.core.tween(320), label = "epDim"
                        )
                        Surface(
                            shape = segmentShape(index, shownEpisodes.size, outer = 24.dp, inner = 6.dp),
                            color = if (selectedEpisode == episode) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 1.dp).graphicsLayer { alpha = epDimAlpha }
                        ) {
                        ListItem(
                            headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
                            supportingContent = {
                                val sub = episode.description?.takeIf { it.isNotBlank() }
                                    ?: episode.runTime?.let { "$it min" }
                                if (sub != null) Text(sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            },
                            leadingContent = {
                                Box(Modifier.size(width = 120.dp, height = 68.dp).clip(MaterialTheme.shapes.medium)) {
                                    if (thumbUrl != null) PosterArt(thumbUrl, label, Modifier.fillMaxSize(), showTitleFallback = false)
                                    else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
                                    // the round play button over the picture, as in CloudStream
                                    Box(
                                        Modifier.align(Alignment.Center).size(36.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                }
                            },
                            trailingContent = {
                                when {
                                    epDone -> Icon(
                                        Icons.Filled.DownloadDone, contentDescription = "Downloaded",
                                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp)
                                    )
                                    epBusy -> Box(
                                        Modifier.size(40.dp).clip(CircleShape).clickable {
                                            // tap the ring to stop, tap again to carry on
                                            if (epDl!!.state == Downloader.State.PAUSED) Downloader.start(context, epDl)
                                            else Downloader.pause(epDl)
                                        },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            progress = { (epDl!!.progress / 100f).coerceIn(0f, 1f) },
                                            strokeWidth = 3.dp, modifier = Modifier.size(30.dp)
                                        )
                                        Icon(
                                            if (epDl!!.state == Downloader.State.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                            contentDescription = if (epDl.state == Downloader.State.PAUSED) "Continue" else "Stop",
                                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = {
                                            // straight to the quality list for this episode, in download mode
                                            selectedEpisode = episode
                                            autoPlay = false
                                            downloadMode = true
                                            showSources = true
                                            fetchLinks(episode.data)
                                        }) {
                                            Icon(Icons.Filled.Download, contentDescription = "Download this episode", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        Icon(Icons.Filled.PlayArrow, contentDescription = "Sources", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable {
                                val file = epDl?.filePath?.let { java.io.File(it) }
                                if (epDone && file != null && file.exists()) {
                                    // downloaded: play the file on the phone
                                    onPlayLocal(file, "$displayTitle · " + com.primebox.data.EpisodeLabels.full(episode.season, episode.episode ?: (index + 1), episode.name, seasons.size > 1))
                                } else {
                                    selectedEpisode = episode
                                    autoPlay = false
                                    downloadMode = false
                                    showSources = true
                                    fetchLinks(episode.data)
                                }
                            }
                        )
                        }
                    }
                }
            }
        }
}

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility))
    }

    pickSheet?.let { which ->
        val seasonNames = (loaded as? com.lagradost.cloudstream3.EpisodeResponse)?.seasonNames
        when (which) {
            "season" -> EpisodePickSheet(
                "Season", seasons.map { com.primebox.data.EpisodeOrder.seasonLabel(seasonNames, it) },
                seasons.indexOf(activeSeason), { season = seasons[it]; rangeIndex = 0; pickSheet = null }, { pickSheet = null }
            )
            "range" -> EpisodePickSheet(
                "Episodes", episodeRanges.map { com.primebox.data.EpisodeOrder.rangeLabel(it) },
                activeRange, { rangeIndex = it; pickSheet = null }, { pickSheet = null }
            )
            else -> EpisodePickSheet(
                "Sort by", sortOptions.map { it.menu }, sortOptions.indexOf(activeSort),
                { sortIndex = sortOptions[it].ordinal; pickSheet = null }, { pickSheet = null }
            )
        }
    }

    if (showSeriesDl) {
        SeriesDownloadSheet(
            title = displayTitle,
            poster = poster,
            provider = provider,
            episodes = ascEpisodes,
            cached = { synchronized(linkCache) { linkCache[it] } },
            store = { k, v -> synchronized(linkCache) { linkCache[k] = v } },
            onDismiss = { showSeriesDl = false },
            seriesUrl = url,
            multiSeason = seasons.size > 1,
            onStarted = { started, skipped ->
                showSeriesDl = false
                // the new pop-up from the bottom is the only announcement; the old white bar is gone
                if (started == 0 && skipped > 0) {
                    DownloadToast.show(displayTitle, poster, "Already downloading or downloaded")
                }
            }
        )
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
                PlayQueue.clear()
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
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                SourceHeader(
                    title = if (downloadMode) "Download" else "Sources",
                    subtitle = selectedEpisode?.takeIf { loaded !is MovieLoadResponse }?.let { it.name ?: "Episode ${it.episode ?: ""}" }
                        ?: displayTitle,
                    status = when {
                        linksLoading && links.isEmpty() -> "Finding sources\u2026"
                        linksLoading -> "Found ${links.size} so far\u2026"
                        links.isEmpty() -> "No sources yet"
                        else -> "${links.size} sources ready"
                    },
                    loading = linksLoading
                )
                Spacer(Modifier.height(14.dp))
                AnimatedVisibility(
                    visible = linksLoading && links.isEmpty(),
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut()
                ) { SourceSkeletonRows(3) }
                if (linksError != null && !linksLoading) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                linksError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = { sourcesFor?.let { fetchLinks(it, force = true) } }) { Text("Try again") }
                        }
                    }
                }
                Column(
                    Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    links.forEachIndexed { i, link ->
                        if (downloadMode) {
                            DownloadSourceRow(
                                poster = poster,
                                title = displayTitle,
                                detail = provider?.name.orEmpty(),
                                lang = titleLangCode ?: provider?.lang,
                                quality = link.quality,
                                index = i,
                                count = links.size,
                                onClick = { requestDownload(link) },
                                modifier = Modifier.riseIn(i, 16.dp)
                            )
                        } else SourceRow(
                            title = provider?.name ?: "Source",
                            supporting = link.type.name,
                            quality = link.quality,
                            index = i,
                            count = links.size,
                            onPlay = { playLink(link) },
                            onDownload = { requestDownload(link) },
                            modifier = Modifier.riseIn(i, 16.dp),
                            language = titleLangCode?.let { com.primebox.ext.Languages.name(it) }
                                ?: provider?.lang?.let { com.primebox.ext.Languages.name(it) }
                        )
                    }
                }
            }
        }
    }
}


/** Shapes used for cast photos; every actor gets the next one so a row reads as a playful set. */
private val CastShapes = listOf(
    BadgeShape.Cookie9, BadgeShape.Clover4, BadgeShape.Pentagon, BadgeShape.Sunny,
    BadgeShape.Flower, BadgeShape.SoftBurst, BadgeShape.Cookie6, BadgeShape.Cookie12
)

/** A section title for the detail page: a small Material 3 shape with its icon, a bold title, an optional count. */
@Composable
private fun DetailSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    shape: BadgeShape,
    tone: Tone,
    modifier: Modifier = Modifier,
    count: Int? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ShapedIcon(icon, shape, tone, size = 34.dp, iconSize = 19.dp)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (count != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                "$count",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}


/** The dark rounded buttons above CloudStream's episode list. */
@Composable
private fun EpisodeBarButton(text: String, chevron: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.height(46.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, style = MaterialTheme.typography.titleMedium)
            if (chevron) {
                Spacer(Modifier.width(10.dp))
                Icon(Icons.Filled.KeyboardArrowDown, null)
            }
        }
    }
}

/** CloudStream's pick list: a title, then the options with a tick on the chosen one. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun EpisodePickSheet(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 440.dp)) {
                options.forEachIndexed { i, text ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(i) }.padding(horizontal = 24.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(56.dp)) { if (i == selected) Icon(Icons.Filled.Check, null) }
                        Text(
                            text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                            color = if (i == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
