@file:OptIn(ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.background
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.primebox.data.Card
import com.primebox.data.HomeCache
import com.primebox.data.Net
import com.primebox.data.Store
import com.primebox.ext.ExtensionManager
import com.primebox.ext.Providers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val CACHE_TTL_MS = 30L * 60L * 1000L

/** Rows per provider kept for the life of the process, so coming back from a detail page is instant. */
private var heroBlurWarm = false

private object HomeSession {
    val rows = HashMap<String, List<HomeCache.Row>>()
    /** Horizontal scroll per row name, kept outside the route composition. */
    val rowScroll = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()

    fun rowState(name: String): androidx.compose.foundation.lazy.LazyListState =
        rowScroll.getOrPut(name) { androidx.compose.foundation.lazy.LazyListState() }
}

/** The rows the Home screen last showed (trending ones first), for screens that want the same shelves. */
fun homeShelves(): List<HomeCache.Row> {
    val all = HomeSession.rows.values.flatten().filter { it.items.isNotEmpty() && !it.horizontal }
    val trending = all.filter { it.name.contains("trend", true) || it.name.contains("popular", true) || it.name.contains("top", true) }
    return (trending + all.filterNot { it in trending }).distinctBy { it.name }.take(4)
}

/**
 * Streaming-style home: a full-bleed auto-sliding hero under a transparent top bar (logo,
 * source pill, category chips), then Top 10 / landscape / poster rows and a flat bottom
 * navigation. Built from Material 3 components; pull down to refresh.
 */
@Composable
fun HomeScreen(
    refreshKey: Int,
    listState: LazyListState,
    ctx: SharedCtx?,
    snackbar: SnackbarHostState,
    onOpenDetail: (Card, String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenSwitcher: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val revision by ExtensionManager.revision.collectAsStateWithLifecycle()
    val extensionsReady by ExtensionManager.ready.collectAsStateWithLifecycle()

    // Extensions load on a worker thread at start-up; re-resolve once they are ready
    // (previously the home screen stayed on "no extension" until something else changed).
    // every installed extension feeds the home screen at once
    val providers = remember(refreshKey, revision) { Providers.enabled() }
    val provider = providers.firstOrNull()
    val providerName = remember(providers) { providers.joinToString("|") { it.name } }

    var rows by remember(providerName) {
        mutableStateOf(providerName?.let { HomeSession.rows[it] }.orEmpty())
    }
    var loading by remember(providerName) { mutableStateOf(providerName != null && rows.isEmpty()) }
    var error by remember(providerName) { mutableStateOf<String?>(null) }
    var selectedType by remember(providerName) { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var handledReload by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var sheetRow by remember { mutableStateOf<HomeCache.Row?>(null) }

    var lastProvider by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(providerName, reload) {
        if (providers.isEmpty()) {
            loading = false
            return@LaunchedEffect
        }
        // extensions finish loading one by one, so the provider list changes several times
        // in the first second; wait for it to settle instead of refetching each time
        kotlinx.coroutines.delay(500)
        // switching source wipes the screen and refetches, so the skeleton shows again
        val switched = lastProvider != null && lastProvider != providerName
        lastProvider = providerName
        if (switched) {
            rows = emptyList()
            loading = true
            com.primebox.data.DevLog.log("HOME", "source changed: " + providerName + ", refreshing")
        }
        val manual = reload != handledReload || switched
        handledReload = reload

        // disk cache is read off the main thread
        val cached = withContext(Dispatchers.IO) { HomeCache.load(context, providerName) }
        if (cached != null && cached.rows.isNotEmpty() && rows.isEmpty()) {
            rows = cached.rows
            HomeSession.rows[providerName] = cached.rows
        }
        val fresh = cached != null && cached.rows.isNotEmpty() &&
            System.currentTimeMillis() - cached.time < CACHE_TTL_MS
        if (fresh && !manual && !switched) {
            loading = false
            return@LaunchedEffect
        }

        loading = rows.isEmpty()
        refreshing = manual
        error = null
        val multi = providers.size > 1
        val fetched = withContext(Dispatchers.IO) {
            if (!Net.isOnline(context)) return@withContext emptyList<Pair<String, List<HomeCache.Row>>>()
            val gate = Semaphore(6)
            val jobs = providers.map { api ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        runCatching {
                            // Ask the extension for everything it can give: every main page
                            // entry, and the first PAGES pages of each, then merge the rows so
                            // each one is as full as the provider allows.
                            val PAGES = 3
                            val pages = api.mainPage.ifEmpty { listOf(MainPageData("", "", false)) }
                            val byName = LinkedHashMap<String, HomeCache.Row>()
                            for (page in pages) {
                                for (number in 1..PAGES) {
                                    val response = runCatching {
                                        withTimeout(15_000) {
                                            api.getMainPage(number, MainPageRequest(page.name, page.data, page.horizontalImages))
                                        }
                                    }.getOrNull() ?: continue
                                    response.items.forEach { list ->
                                        val cards = list.list.map { Card.from(it) }
                                        if (cards.isEmpty()) return@forEach
                                        val name = if (multi) "${api.name}  •  ${list.name}" else list.name
                                        val existing = byName[name]
                                        byName[name] = if (existing == null) {
                                            HomeCache.Row(name, cards.distinctBy { it.url }, list.isHorizontalImages)
                                        } else {
                                            existing.copy(items = (existing.items + cards).distinctBy { it.url })
                                        }
                                    }
                                }
                            }
                            val seen = HashSet<String>()
                            val uniqueRows = byName.values.mapNotNull { row ->
                                val items = row.items.filter { seen.add(it.url) }
                                if (items.isEmpty()) null else row.copy(items = items)
                            }
                            api.name to uniqueRows
                        }.getOrDefault(api.name to emptyList())
                    }
                }
            }
            jobs.awaitAll()
        }
        loading = false
        refreshing = false
        com.primebox.data.DevLog.log(
            "HOME",
            "providers: " + (fetched.joinToString(", ") { it.first + "=" + it.second.size } )
        )
        val seenUrls = HashSet<String>()
        val seenRows = HashSet<String>()
        val merged = fetched.flatMap { it.second }
            .filter { seenRows.add(it.name.trim().lowercase()) }
            .mapNotNull { row ->
                val items = row.items.filter { seenUrls.add(it.url) }
                if (items.isEmpty()) null else row.copy(items = items)
            }
        if (merged.isEmpty()) {
            if (rows.isEmpty()) error = "No extension returned content — check your connection or the sources"
            else snackbar.showSnackbar("Couldn't refresh — showing saved content")
            return@LaunchedEffect
        }
        rows = merged
        HomeSession.rows[providerName] = merged
        withContext(Dispatchers.IO) { HomeCache.save(context, providerName, merged) }
    }

    val adultOn = Store.adultMode
    val visibleRows = remember(rows, selectedType, adultOn) {
        val type = selectedType
        val safe = if (adultOn) rows else rows.mapNotNull { row ->
            val kept = row.items.filter { !Store.isAdult(it.name) }
            if (kept.isEmpty()) null else row.copy(items = kept)
        }
        if (type == null) safe else safe.mapNotNull { row ->
            val filtered = row.items.filter { it.type.equals(type, true) }
            if (filtered.isEmpty()) null else row.copy(items = filtered)
        }
    }
    // rotate the hero window on every reload so the banners change instead of repeating.
    // distinctBy keeps page keys unique, which the pager now relies on.
    val heroItems = remember(visibleRows, reload) {
        // the hero carousel is films only: no series, no cartoons, no anime
        val movieRows = visibleRows.filter { row ->
            val n = row.name.lowercase()
            !n.contains("series") && !n.contains("cartoon") &&
                !n.contains("anime") && !n.contains("tv show") && !n.contains("tv series")
        }
        // providers often leave `type` empty, so a film from a film row still counts
        fun isFilm(rowName: String, type: String?): Boolean {
            if (type.equals("Movie", true)) return true
            if (!type.isNullOrBlank()) return false
            val n = rowName.lowercase()
            return !n.contains("series") && !n.contains("cartoon") &&
                !n.contains("anime") && !n.contains("tv")
        }
        val fromRows = movieRows.flatMap { row -> row.items.filter { isFilm(row.name, it.type) } }
        val anyMovie = visibleRows.flatMap { row -> row.items.filter { isFilm(row.name, it.type) } }
        val pool = (fromRows.ifEmpty { anyMovie }).distinctBy { it.url }
        if (pool.isEmpty()) emptyList()
        else (0 until minOf(8, pool.size)).map { pool[(it + reload * 3) % pool.size] }
    }

    val continueWatching = remember(refreshKey) {
        Store.history().take(12).map { Card(it.title, it.url, it.poster, null, null, it.provider) }
    }

    sheetRow?.let { row ->
        ModalBottomSheet(
            onDismissRequest = { sheetRow = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            GlassWindowBlur()
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(row.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${row.items.size} titles",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp + LocalBarInset.current),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItems(row.items) { card ->
                        PosterCard(
                            card = card,
                            width = null,
                            onClick = {
                                sheetRow = null
                                onOpenDetail(card, "grid|${row.name}|${card.url}")
                            }
                        )
                    }
                }
            }
        }
    }

    // the PrimeBox name folds into the logo while the page is scrolled up, and comes back scrolling down
    var brandFolded by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        var last = listState.firstVisibleItemIndex * 100_000 + listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex * 100_000 + listState.firstVisibleItemScrollOffset }
            .collect { now ->
                val delta = now - last
                if (now < 40) brandFolded = false
                else if (delta > 24) brandFolded = true
                else if (delta < -24) brandFolded = false
                if (kotlin.math.abs(delta) > 24 || now < 40) last = now
            }
    }
    val solidBar by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 360 }
    }
    // status bar icons: white over the hero image, normal (dark in light mode) once the bar is solid
    val view = LocalView.current
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    DisposableEffect(solidBar, isDarkTheme) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = solidBar && !isDarkTheme
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDarkTheme
            }
        }
    }

    val scrim by animateFloatAsState(if (solidBar) 0f else 1f, label = "barScrim")
    val listGlass = rememberGlassState()
    val surface = MaterialTheme.colorScheme.surface
    val top10Index = remember(visibleRows) {
        visibleRows.indexOfFirst { r ->
            val n = r.name.lowercase()
            n.contains("trending") || n.contains("top") || n.contains("popular")
        }.takeIf { it >= 0 } ?: 0
    }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                val online = runCatching { Net.isOnline(context) }.getOrDefault(false)
                if (online) {
                    // real refresh: drop the cache, clear the screen so the skeleton shows,
                    // then fetch fresh rows and cache those
                    runCatching { HomeCache.save(context, providerName, emptyList()) }
                    rows = emptyList()
                    com.primebox.data.DevLog.log("HOME", "refresh: cache cleared, fetching fresh")
                } else {
                    com.primebox.data.DevLog.log("HOME", "refresh: offline, keeping cached rows")
                }
                reload++
            },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().glassSource(listGlass),
                contentPadding = PaddingValues(bottom = 24.dp + LocalBarInset.current)
            ) {
                // the loading state is ONE skeleton of the whole page; it fades out as the real rows fade in
                val showSkeleton = (providers.isEmpty() && !extensionsReady) ||
                    (providers.isNotEmpty() && (loading || refreshing))
                when {
                    heroItems.isNotEmpty() -> item(key = "hero") {
                        HeroPager(
                            heroItems, ctx,
                            modifier = Modifier.animateItem(fadeInSpec = tween(520), placementSpec = null, fadeOutSpec = tween(200)),
                            // the type filter lives INSIDE the hero's bottom blur, under the dots
                            bottomContent = {
                                if (!showSkeleton && providers.isNotEmpty()) {
                                    FilterCapsule(
                                        api = provider,
                                        rows = rows,
                                        selected = selectedType,
                                        onSelect = { selectedType = it },
                                        overImage = false,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            },
                            onOpen = { card, key -> onOpenDetail(card, key) }
                        )
                    }
                    showSkeleton -> item(key = "skeleton") {
                        HomeSkeleton(Modifier.animateItem(fadeInSpec = tween(240), placementSpec = null, fadeOutSpec = tween(320)))
                    }
                    else -> item(key = "bar-space") { Spacer(Modifier.height(110.dp)) }
                }

                // the type filter (All / Movie / TvSeries ...) sits right under the hero, not in the top bar
                if (!showSkeleton && providers.isNotEmpty() && heroItems.isEmpty()) {
                    item(key = "filters") {
                        FilterCapsule(
                            api = provider,
                            rows = rows,
                            selected = selectedType,
                            onSelect = { selectedType = it },
                            overImage = false,
                            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 4.dp)
                        )
                    }
                }

                when {
                    showSkeleton -> Unit

                    providers.isEmpty() -> item {
                        EmptyState(
                            icon = Icons.Filled.Extension,
                            title = "No extension yet",
                            body = "Add a repository or import a .cs3 file, then pick a source.",
                            actionLabel = "Open extensions",
                            onAction = onOpenExtensions
                        )
                    }

                    error != null && rows.isEmpty() -> item {
                        EmptyState(
                            icon = Icons.Filled.CloudOff,
                            title = "Could not load",
                            body = error.orEmpty(),
                            actionLabel = "Retry",
                            onAction = { reload++ }
                        )
                    }

                    visibleRows.isEmpty() -> item {
                        EmptyState(
                            icon = Icons.Filled.VideoLibrary,
                            title = "Nothing here",
                            body = "This source returned no titles for the selected filter."
                        )
                    }

                    else -> {
                        if (continueWatching.isNotEmpty()) {
                            item(key = "continue") {
                                Column {
                                    SectionHeader("Continue Watching")
                                    LazyRow(
                                        state = HomeSession.rowState("continue"),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(continueWatching) { card ->
                                            val key = "continue|${card.url}"
                                            LandscapeCard(
                                                card, onClick = { onOpenDetail(card, key) },
                                                subtitle = card.api, ctx = ctx, sharedKey = key
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        itemsIndexed(visibleRows) { index, row ->
                            Column(Modifier.animateItem()) {
                                SectionHeader(
                                    if (index == top10Index) "Top 10 • ${row.name}" else row.name,
                                    onSeeAll = { sheetRow = row }
                                )
                                LazyRow(
                                    state = HomeSession.rowState(row.name),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(if (index == top10Index) 4.dp else 10.dp)
                                ) {
                                    if (index == top10Index && !row.horizontal) {
                                        val ranked = row.items
                                            .filter { it.type.equals("Movie", true) }
                                            .ifEmpty { row.items }
                                            .take(10)
                                        itemsIndexed(ranked) { rank, card ->
                                            val key = "${row.name}|${card.url}"
                                            Top10Card(rank + 1, card, ctx, key) { onOpenDetail(card, key) }
                                        }
                                    } else {
                                        items(row.items) { card ->
                                            val key = "${row.name}|${card.url}"
                                            if (row.horizontal) {
                                                LandscapeCard(
                                                    card, onClick = { onOpenDetail(card, key) },
                                                    subtitle = card.type, ctx = ctx, sharedKey = key
                                                )
                                            } else {
                                                PosterCard(
                                                    card, onClick = { onOpenDetail(card, key) },
                                                    ctx = ctx, sharedKey = key, showTitle = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Transparent over the hero image (white content, dark scrim), solid once the list scrolls
        // (theme content colours). Colours animate, so light mode no longer shows dark-on-dark text.
        val content by animateColorAsState(
            if (solidBar) MaterialTheme.colorScheme.onSurface else Color.White,
            animationSpec = tween(250), label = "barContent"
        )
        val pillContainer by animateColorAsState(
            if (solidBar) MaterialTheme.colorScheme.secondaryContainer else Color.Black.copy(alpha = 0.38f),
            animationSpec = tween(250), label = "pill"
        )
        val pillContent by animateColorAsState(
            if (solidBar) MaterialTheme.colorScheme.onSecondaryContainer else Color.White,
            animationSpec = tween(250), label = "pillContent"
        )

        // fully transparent bar: only its controls (each on its own Material 3 shape) float above the page
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shapeFill = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
                // logo + name are ONE Material 3 pill. Scrolling the page up folds the name into the logo
                // (right to left, with a bounce); scrolling back down lets it out again.
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(shapeFill)
                        .animateContentSize(spring(dampingRatio = 0.5f, stiffness = 420f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.primebox.R.drawable.prime_logo),
                            contentDescription = "PrimeBox",
                            modifier = Modifier.size(20.dp).logoFlightTarget(LocalLogoFlight.current)
                        )
                    }
                    AnimatedVisibility(
                        visible = !brandFolded,
                        enter = expandHorizontally(spring(dampingRatio = 0.5f, stiffness = 420f), expandFrom = Alignment.Start) +
                            slideInHorizontally(spring(dampingRatio = 0.55f, stiffness = 420f)) { -it / 2 } + fadeIn(tween(180)),
                        exit = shrinkHorizontally(spring(dampingRatio = 0.6f, stiffness = 480f), shrinkTowards = Alignment.Start) +
                            slideOutHorizontally(tween(220)) { -it / 2 } + fadeOut(tween(160))
                    ) {
                        Text(
                            "PrimeBox",
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic,
                            letterSpacing = 0.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 0.dp, end = 16.dp)
                        )
                    }
                }
                // only the admin may change which source the home screen shows
                if (com.primebox.data.Store.isAdmin) {
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = shapeFill,
                    modifier = Modifier.height(34.dp).clickable { onOpenSwitcher() }
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Layers,
                            contentDescription = "Change source",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Source",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(BadgeShape.Cookie6.asShape())
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f))
                        .settingsOriginTarget()
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

internal val HERO_HEIGHT = 560.dp
/** Extra hero height under the dots, where the type filter chips sit on the blurred artwork. */
private val HERO_FILTER_ROOM = 60.dp

private var heroPageMemory = 0

/** A strip of progressive blur over the hero artwork: full strength at the edge, none at the inner end. */
@OptIn(dev.chrisbanes.haze.ExperimentalHazeApi::class)
internal fun Modifier.heroBlur(state: dev.chrisbanes.haze.HazeState, surface: Color, fromTop: Boolean): Modifier =
    hazeEffect(
        state,
        dev.chrisbanes.haze.HazeStyle(
            backgroundColor = surface,
            tints = listOf(dev.chrisbanes.haze.HazeTint(surface.copy(alpha = if (fromTop) 0.16f else 0.25f))),
            blurRadius = 22.dp,
            noiseFactor = 0f,
            fallbackTint = dev.chrisbanes.haze.HazeTint(surface.copy(alpha = 0.2f))
        )
    ) {
        inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.33f)
        progressive = dev.chrisbanes.haze.HazeProgressive.verticalGradient(
            startIntensity = if (fromTop) 1f else 0f,
            endIntensity = if (fromTop) 0f else 1f
        )
    }

/** Full-bleed hero: swipeable, auto-advances every 5 s (paused while dragging), dot indicator. */
@Composable
private fun HeroPager(
    items: List<Card>,
    ctx: SharedCtx?,
    modifier: Modifier = Modifier,
    bottomContent: @Composable () -> Unit = {},
    onOpen: (Card, String) -> Unit
) {
    // remembered across visits: coming back from a title must land on the page that was opened, or the
    // poster has no card to fly home to
    val pager = rememberPagerState(initialPage = heroPageMemory.coerceIn(0, (items.size - 1).coerceAtLeast(0))) { items.size }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { heroPageMemory = it } }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    // stable content identity: an index must never stand in for a title
    val heroIds = remember(items) { items.map { it.url } }

    // reconcile the pager whenever the hero list is refreshed, rotated or filtered
    LaunchedEffect(heroIds) {
        if (items.isEmpty()) return@LaunchedEffect
        val target = pager.currentPage.coerceIn(0, items.lastIndex)
        if (target != pager.currentPage) pager.scrollToPage(target)
    }

    // the auto advance lives inside HeroPageChange; it stops while a title is open over this page
    val pageCovered = LocalPageCovered.current
    val surface = MaterialTheme.colorScheme.surface

    Box(modifier.fillMaxWidth().height(HERO_HEIGHT + HERO_FILTER_ROOM)) {
        HeroPageChange(
            pager = pager,
            pageCount = items.size,
            autoAdvance = items.size > 1 && !pageCovered,
            beyondViewportPageCount = 1,
            // page identity is the content url, so a rotated list cannot reuse a slot
            key = { page -> items.getOrNull(page)?.url ?: "hero-page-$page" }
        ) { page, pageOffset ->
            val card = items[page]
            val sharedKey = "hero|${card.url}"
            val gs = rememberGlassState()
            // live blur of the artwork itself: heavy under the status bar and in the lower third,
            // fading to nothing towards the middle, so the picture melts into the page
            val heroHaze = remember { dev.chrisbanes.haze.HazeState() }
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            // at rest only the page on screen pays for blur / glass; the pre-built neighbours join in the moment a swipe
            // or the auto-advance starts, so a hero change never has three blurred full-screen pages running
            val live by remember { derivedStateOf { kotlin.math.abs(pageOffset()) < 0.999f || pager.isScrollInProgress } }
            Box(Modifier.fillMaxSize().clickable { onOpen(card, sharedKey) }) {
                Box(
                    Modifier.fillMaxSize().heroMediaDrift(pageOffset).then(
                        if (live) Modifier.glassSource(gs).hazeSource(heroHaze) else Modifier
                    )
                ) {
                PosterArt(card.poster, card.name, Modifier.fillMaxSize(), crossfadeMillis = 0)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.30f),
                            0.32f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.68f to surface.copy(alpha = 0.22f),
                            0.86f to surface.copy(alpha = 0.45f),
                            0.96f to surface.copy(alpha = 0.78f),
                            1f to surface
                        )
                    )
                )
                }
                // the blur strips belong to the glass setting: with glass off the artwork stays sharp
                // (and they come in once the page has finished arriving, so building them never costs a frame
                // of the poster's flight home)
                // once warm, later visits (back from a title, scrolling up, other tabs) start blurred at once
                var blurReady by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) { if (!blurReady) { kotlinx.coroutines.delay(550); blurReady = true }; heroBlurWarm = true }
                val blurAlpha by androidx.compose.animation.core.animateFloatAsState(
                    if (blurReady) 1f else 0f, tween(0), label = "heroBlurIn"
                )
                if (LocalGlassMode.current != GlassMode.Off && blurReady && live) {
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(statusTop + 60.dp)
                            .graphicsLayer { alpha = blurAlpha }
                            .heroBlur(heroHaze, surface, fromTop = true)
                    )
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(300.dp)
                            .graphicsLayer { alpha = blurAlpha }
                            .heroBlur(heroHaze, surface, fromTop = false)
                    )
                }
                // the hero's last stretch melts into the page colour, so no edge or divider shows under the chips
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp).background(
                        Brush.verticalGradient(0f to Color.Transparent, 0.55f to surface.copy(alpha = 0.7f), 1f to surface)
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 34.dp + HERO_FILTER_ROOM)
                        .heroTextDrift(pageOffset),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        card.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(card.type, card.quality).joinToString("  •  ")
                    if (meta.isNotBlank()) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Row(
                        Modifier.padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onOpen(card, sharedKey) },
                            contentPadding = PaddingValues(horizontal = 28.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Watch Now", style = MaterialTheme.typography.titleSmall)
                        }
                        val infoTouch = rememberGlassTouch()
                        Box(
                            Modifier.size(48.dp).liquidTouch(infoTouch, 1.18f).glassSurface(
                                touch = infoTouch,
                                state = gs,
                                shape = androidx.compose.foundation.shape.CircleShape,
                                fallback = MaterialTheme.colorScheme.secondaryContainer,
                                tint = MaterialTheme.colorScheme.surface,
                                rim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                tintAlpha = 0.2f
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(onClick = { onOpen(card, sharedKey) }) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = "Details",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
        // The container-transform source for the hero. It lives OUTSIDE the pager, so the page-change effect
        // (recorded layers, wipe, drift) can never interfere with it, exactly like a plain thumbnail. It is
        // painted at a whisper of alpha at rest (the real hero is drawn by the page), and the transition
        // draws it at full strength in the overlay while it travels.
        val sourceCard = items.getOrNull(pager.settledPage)
        if (sourceCard != null) androidx.compose.runtime.key(sourceCard.url) {
            PosterArt(
                sourceCard.poster,
                sourceCard.name,
                Modifier.fillMaxSize().graphicsLayer { alpha = 0.004f }.sharedPoster(ctx, "hero|${sourceCard.url}", 0.dp),
                crossfadeMillis = 0
            )
        }

        if (items.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp + HERO_FILTER_ROOM),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(items.size) { i ->
                    val active = pager.currentPage == i
                    val width by animateDpAsState(if (active) 20.dp else 6.dp, label = "dot")
                    Box(
                        Modifier
                            .height(4.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.95f else 0.35f))
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 6.dp)) { bottomContent() }
    }
}

/** "Top 10" tile: a large outlined rank numeral tucked behind the poster. */
@Composable
private fun Top10Card(rank: Int, card: Card, ctx: SharedCtx?, key: String, onClick: () -> Unit) {
    Box(Modifier.width(112.dp)) {
        PosterCard(card, onClick = onClick, width = 112.dp, ctx = ctx, sharedKey = key, showTitle = false)
        // the rank sits on the poster, bottom-left, in a highlight colour with a soft shadow so it reads on any artwork
        Text(
            rank.toString(),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 4f), 14f)
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 2.dp)
        )
    }
}

/**
 * The type filter, always in plain sight: "All", "Movie", "TvSeries" ... side by side in one scrolling
 * line, the current one highlighted. Nothing to open first, one tap applies it.
 */
@Composable
private fun FilterCapsule(
    api: MainAPI?,
    rows: List<HomeCache.Row>,
    selected: String?,
    onSelect: (String?) -> Unit,
    overImage: Boolean,
    modifier: Modifier = Modifier
) {
    val types = remember(api, rows) {
        val set = linkedSetOf<String>()
        api?.supportedTypes?.forEach { set.add(it.name) }
        rows.forEach { row -> row.items.forEach { card -> card.type?.let { set.add(it) } } }
        set.toList()
    }
    val scheme = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (overImage) Color.Black.copy(alpha = 0.38f) else glassPanelColor(scheme.surfaceContainerHigh, 0.5f),
        labelColor = if (overImage) Color.White else scheme.onSurface,
        selectedContainerColor = if (overImage) Color.White else scheme.secondaryContainer,
        selectedLabelColor = if (overImage) Color.Black else scheme.onSecondaryContainer,
        selectedLeadingIconColor = if (overImage) Color.Black else scheme.onSecondaryContainer
    )
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        (listOf<String?>(null) + types).forEach { type ->
            val isSelected = type == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(type) },
                label = { Text(type ?: "All") },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
                shape = CircleShape,
                colors = chipColors,
                border = if (!overImage && LocalGlassMode.current != GlassMode.Off && !isSelected)
                    androidx.compose.foundation.BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)) else null
            )
        }
    }
}

/** Trending / language rows float to the top, like CloudStream's ordered home. */
private fun rowPriority(name: String): Int {
    val n = name.lowercase()
    var score = 100
    // content kind decides the order: movies, then anime, then web series
    score += when {
        n.contains("web series") || n.contains("webseries") || n.contains("web-series") ||
            n.contains("tv show") || n.contains("tv series") || n.contains("series") -> 80
        n.contains("anime") || n.contains("cartoon") || n.contains("donghua") -> 40
        else -> 0
    }
    if (n.contains("trending") || n.contains("top") || n.contains("popular") || n.contains("hot")) score -= 40
    if (n.contains("new") || n.contains("latest") || n.contains("recent") || n.contains("release")) score -= 20
    if (n.contains("hindi")) score -= 16
    if (n.contains("bengali") || n.contains("bangla")) score -= 15
    if (n.contains("tamil") || n.contains("telugu") || n.contains("malayalam") || n.contains("kannada")) score -= 13
    if (n.contains("dubbed") || n.contains("web series")) score -= 6
    if (n.contains("movie")) score -= 5
    if (n.contains("anime")) score += 4
    return score
}
