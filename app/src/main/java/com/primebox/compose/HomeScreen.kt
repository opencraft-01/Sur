@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.ui.draw.blur
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.foundation.gestures.detectTapGestures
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

/** true while the Home list is being dragged or flung; the hero's live blur rests meanwhile so scrolling stays smooth */
private var homeScrolling by androidx.compose.runtime.mutableStateOf(false)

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
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenSeeAll: (HomeCache.Row) -> Unit = {}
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
        val fetched = withContext(Dispatchers.IO) {
            if (!Net.isOnline(context)) return@withContext emptyList<Pair<String, List<HomeCache.Row>>>()
            val gate = Semaphore(6)
            // pages per section: FlixFox pages its home, so each section is asked for its next pages too
            val PAGES = 3
            providers.map { api ->
                // every section of the extension's own home page is fetched in parallel
                val entries = api.mainPage.ifEmpty { listOf(MainPageData("", "", false)) }
                val perEntry = entries.map { page ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            val byName = LinkedHashMap<String, HomeCache.Row>()
                            for (number in 1..PAGES) {
                                val response = runCatching {
                                    withTimeout(15_000) {
                                        api.getMainPage(number, MainPageRequest(page.name, page.data, page.horizontalImages))
                                    }
                                }.getOrNull() ?: break
                                var got = 0
                                response.items.forEach { list ->
                                    val cards = list.list.map { Card.from(it) }
                                    if (cards.isEmpty()) return@forEach
                                    got += cards.size
                                    val existing = byName[list.name]
                                    byName[list.name] = if (existing == null) {
                                        HomeCache.Row(list.name, cards.distinctBy { it.url }, list.isHorizontalImages)
                                    } else {
                                        existing.copy(items = (existing.items + cards).distinctBy { it.url })
                                    }
                                }
                                if (got == 0 || !response.hasNext) break
                            }
                            byName.values.toList()
                        }
                    }
                }
                // keep the extension's own section order, merging sections that share a name
                val rowsByName = LinkedHashMap<String, HomeCache.Row>()
                perEntry.awaitAll().flatten().forEach { row ->
                    val existing = rowsByName[row.name]
                    rowsByName[row.name] = if (existing == null) row
                    else existing.copy(items = (existing.items + row.items).distinctBy { it.url })
                }
                api.name to rowsByName.values.toList()
            }
        }
        loading = false
        refreshing = false
        com.primebox.data.DevLog.log(
            "HOME",
            "providers: " + (fetched.joinToString(", ") { it.first + "=" + it.second.size } )
        )
        val seenRows = HashSet<String>()
        val merged = fetched.flatMap { it.second }
            .filter { it.items.isNotEmpty() && seenRows.add(it.name.trim().lowercase()) }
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
    // the admin's published settings (hide / order / title / limits), applied on top of what the extensions returned
    val remote by com.primebox.remote.RemoteConfigSyncManager.config.collectAsStateWithLifecycle()
    val adultRows = remember(rows, adultOn) {
        if (adultOn) rows else rows.mapNotNull { row ->
            val kept = row.items.filter { !Store.isAdult(it.name) }
            if (kept.isEmpty()) null else row.copy(items = kept)
        }
    }
    val safeRows = remember(adultRows, remote) { com.primebox.remote.HomeRemoteController.applyRows(adultRows, remote) }
    // tell the Admin panel which rows really exist (the discovered list, before any admin choice is applied)
    LaunchedEffect(rows, providerName) {
        if (rows.isNotEmpty()) com.primebox.remote.AppVerificationReporter.reportHomeInventory(rows, providers)
    }
    LaunchedEffect(safeRows, remote) {
        if (remote != null && safeRows.isNotEmpty()) com.primebox.remote.AppVerificationReporter.mark("displayPrepared", "ok")
    }
    val upcomingPlan = remember(remote) { com.primebox.remote.UpcomingRemoteController.plan(remote) }
    val typeRows = remember(safeRows, selectedType) {
        val type = selectedType
        if (type == null) safeRows else safeRows.mapNotNull { row ->
            val filtered = row.items.filter { it.type.equals(type, true) }
            if (filtered.isEmpty()) null else row.copy(items = filtered)
        }
    }
    // The hero follows the chip: All and Movie show films, TvSeries (or any other type) shows that type. It is built from
    // ALL rows, not the chip-filtered ones, so choosing a type can never empty it. Newest titles first, then trending,
    // then the all-time lists, in the source's own order; up to 24, rotated on every reload.
    // trending (and the like) ahead of the all-time lists, latest in between
    fun trendTier(tier: Int): Int = when (tier) { 1 -> 0; 0 -> 1; 2 -> 2; else -> 3 }
    // The hand-picked new releases that the providers really have (assets/hero_list.json), with the sharpest picture
    // The admin's hero entries (Firebase) win over the built-in list; each is searched with the normal extension search
    val remoteHero = remember(remote) {
        remote?.takeIf { it.heroEnabled }?.heroItems?.filter { it.enabled }?.sortedBy { it.order }.orEmpty()
    }
    val heroKey = remember(remote, providerName, remoteHero) {
        if (remoteHero.isNotEmpty()) "remote|${remote?.publishId}|$providerName" else providerName
    }
    var curated by remember(heroKey) { mutableStateOf(com.primebox.data.HeroList.cached(context, heroKey)) }
    LaunchedEffect(heroKey, extensionsReady) {
        if (providers.isEmpty() || !Net.isOnline(context)) return@LaunchedEffect
        if (com.primebox.data.HeroList.fresh(context, heroKey) && curated != null) return@LaunchedEffect
        delay(1500) // after the first screen is up
        val got = withContext(Dispatchers.IO) {
            if (remoteHero.isNotEmpty()) {
                com.primebox.data.HeroList.resolve(
                    context, providers,
                    remoteHero.map { e -> com.primebox.data.HeroList.Wanted(e.title.ifBlank { e.query }, "", e.year, e.preferredExtension, e.query) },
                    heroKey
                )
            } else com.primebox.data.HeroList.resolve(context, providers)
        }
        com.primebox.remote.AppVerificationReporter.mark("heroSearch", if (got.isNotEmpty()) "ok" else "failed")
        if (got.isNotEmpty()) curated = got
    }
    // the admin switched the hero off
    val heroOff = remote?.heroEnabled == false
    val heroItems = remember(safeRows, selectedType, reload, curated, heroOff) {
        val type = selectedType
        if (heroOff) return@remember emptyList<Card>()
        val filmMode = type == null || type.equals("Movie", true)
        curated?.takeIf { filmMode && it.isNotEmpty() }?.let { list ->
            return@remember list.map { it.copy(poster = com.primebox.data.HeroPoster.sharp(it.poster)) }
        }
        fun looksSeries(rowName: String): Boolean {
            val n = rowName.lowercase()
            return n.contains("series") || n.contains("tv show") || n.contains("tv series") || n.contains("show")
        }
        fun looksOther(rowName: String): Boolean {
            val n = rowName.lowercase()
            return n.contains("cartoon") || n.contains("anime")
        }
        // providers often leave `type` empty, so the shelf's own name decides then
        fun matches(rowName: String, itemType: String?): Boolean = when {
            filmMode -> when {
                itemType.equals("Movie", true) -> true
                !itemType.isNullOrBlank() -> false
                else -> !looksSeries(rowName) && !looksOther(rowName) && !rowName.lowercase().contains("tv")
            }
            else -> when {
                itemType.equals(type, true) -> true
                !itemType.isNullOrBlank() -> false
                else -> looksSeries(rowName) || rowName.lowercase().contains("tv")
            }
        }
        fun tier(rowName: String): Int {
            val n = rowName.lowercase()
            return when {
                listOf("latest", "new", "recent", "added", "release", "just", "fresh").any { n.contains(it) } -> 0
                listOf("trend", "hot", "rising").any { n.contains(it) } -> 1
                listOf("top", "best", "popular", "all time", "all-time", "most", "classic").any { n.contains(it) } -> 2
                else -> 3
            }
        }
        val ranked = safeRows.flatMap { row ->
            if (com.primebox.data.Upcoming.isUpcomingRow(row.name)) return@flatMap emptyList<Pair<Card, Int>>()
            val shelfOk = filmMode.not() || (!looksSeries(row.name) && !looksOther(row.name))
            row.items.filter { matches(row.name, it.type) && !it.poster.isNullOrBlank() && (shelfOk || !it.type.isNullOrBlank()) }
                .map { Pair(it, tier(row.name)) }
        }.distinctBy { it.first.url }
        // Hindi and Bengali first, and trending before the rest; both providers show the same film once
        fun lang(c: Card): String? {
            val l = c.lang?.lowercase()
            return when {
                l == "hi" || l == "hindi" -> "hi"
                l == "bn" || l == "bengali" || l == "bangla" -> "bn"
                else -> com.primebox.ext.Languages.fromTitle(c.name)?.lowercase()?.let {
                    when (it) { "hi", "hindi" -> "hi"; "bn", "bengali", "bangla" -> "bn"; else -> null }
                }
            }
        }
        fun sameTitle(c: Card): String =
            c.name.lowercase().replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ").replace(Regex("[^a-z0-9]+"), "")
        val sorted = ranked.sortedBy { (it.first.let { c -> if (lang(c) != null) 0 else 1 }) * 10 + trendTier(it.second) }
            .map { it.first }
            .distinctBy { sameTitle(it) }
        val preferred = sorted.filter { lang(it) != null }
        val base = if (preferred.size >= 4) preferred else sorted
        // alternate Hindi and Bengali so neither fills the whole hero
        val hi = base.filter { lang(it) == "hi" }
        val bn = base.filter { lang(it) == "bn" }
        val other = base.filter { lang(it) == null }
        val mixed = ArrayList<Card>()
        var i = 0
        while (mixed.size < 10 && (i < hi.size || i < bn.size)) {
            if (i < hi.size) mixed.add(hi[i])
            if (mixed.size < 10 && i < bn.size) mixed.add(bn[i])
            i++
        }
        for (c in other) if (mixed.size < 10) mixed.add(c)
        // the sharpest picture the source offers
        mixed.map { it.copy(poster = com.primebox.data.HeroPoster.sharp(it.poster)) }
    }
    // The whole home page of the selected extension: every row it returns, in its own order, with
    // nothing filtered by language and nothing removed because it is also in the hero.
    // Home e shudhu Hindi ar Bengali title thake
    val languageRows = remember(typeRows) {
        typeRows.mapNotNull { row ->
            val kept = row.items.filter { com.primebox.ext.Languages.isHindiOrBengali(it.name) }
            if (kept.isEmpty()) null else row.copy(items = kept)
        }
    }

    val visibleRows = remember(languageRows) {
        val seenNames = HashSet<String>()
        languageRows.mapNotNull { row ->
            // a repeated card inside one row would give duplicate list keys
            val items = row.items.distinctBy { it.url }
            if (items.isEmpty() || com.primebox.data.Upcoming.isUpcomingRow(row.name) || !seenNames.add(row.name)) null else row.copy(items = items)
        }
    }

    val continueWatching = remember(refreshKey) {
        Store.history().take(12).map { Card(it.title, it.url, it.poster, null, null, it.provider) }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress || listState.firstVisibleItemIndex > 0 }
            .collect { homeScrolling = it; ScrollPerf.scrolling = listState.isScrollInProgress }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { ScrollPerf.scrolling = false }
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
    val reveal = rememberRevealSeenState()
    val surface = MaterialTheme.colorScheme.surface
    val top10Index = remember(visibleRows) {
        visibleRows.indexOfFirst { r ->
            val n = r.name.lowercase()
            n.contains("trending") || n.contains("top") || n.contains("popular")
        }.takeIf { it >= 0 } ?: 0
    }

    var avatarBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var profilePath by remember { mutableStateOf(com.primebox.data.Store.profilePhoto) }
    var profileName by remember { mutableStateOf(com.primebox.data.Store.userName) }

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

                // Upcoming sits right under the hero: the extension's own shelf with each title's release day
                if (!showSkeleton && providers.isNotEmpty() && upcomingPlan.position <= 0) {
                    item(key = "upcoming") {
                        UpcomingSection(rows = safeRows, api = provider, onOpenDetail = onOpenDetail)
                    }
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
                                Column(Modifier.revealOnAppear("row|continue", reveal, cascade = true)) {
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
                                                subtitle = null, ctx = ctx, sharedKey = key,
                                                modifier = Modifier.revealOnAppear("card|$key", reveal, cascade = true)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        itemsIndexed(visibleRows) { index, row ->
                          Column {
                            Column(Modifier.revealOnAppear("row|${row.name}", reveal, cascade = true)) {
                                SectionHeader(
                                    if (index == top10Index) "Top 10 • ${com.primebox.data.UiNames.clean(row.name)}" else com.primebox.data.UiNames.clean(row.name),
                                    onSeeAll = { onOpenSeeAll(row) }
                                )
                                LazyRow(
                                    state = HomeSession.rowState(row.name),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(if (index == top10Index) 8.dp else 12.dp)
                                ) {
                                    if (index == top10Index && !row.horizontal) {
                                        val ranked = row.items
                                            .filter { it.type.equals("Movie", true) }
                                            .ifEmpty { row.items }
                                            .take(10)
                                        itemsIndexed(ranked) { rank, card ->
                                            val key = "$index|top|$rank|${card.url}"
                                            Top10Card(rank + 1, card, ctx, key, Modifier.revealOnAppear("card|$key", reveal, cascade = true)) { onOpenDetail(card, key) }
                                        }
                                    } else {
                                        itemsIndexed(row.items) { cardIndex, card ->
                                            val key = "$index|$cardIndex|${card.url}"
                                            if (row.horizontal) {
                                                LandscapeCard(
                                                    card, onClick = { onOpenDetail(card, key) },
                                                    subtitle = card.type, ctx = ctx, sharedKey = key,
                                                    modifier = Modifier.revealOnAppear("card|$key", reveal, cascade = true)
                                                )
                                            } else {
                                                PosterCard(
                                                    card, onClick = { onOpenDetail(card, key) },
                                                    ctx = ctx, sharedKey = key, showTitle = true,
                                                    modifier = Modifier.revealOnAppear("card|$key", reveal, cascade = true)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            // the admin can put Upcoming further down: right after the Nth row
                            if (upcomingPlan.position > 0 && index == minOf(upcomingPlan.position, visibleRows.size) - 1) {
                                UpcomingSection(rows = safeRows, api = provider, onOpenDetail = onOpenDetail)
                            }
                          }
                        }
                    }
                }
            }
        }

        // ---- the top bar, Mochy Music's way ------------------------------------------------------------------
        // the brand mark over the hero swaps for a bold "Home" once the hero has scrolled away (blur + scale + fade),
        // and a progressive glass grows under the bar as the page moves up beneath it
        val content by animateColorAsState(
            if (solidBar) MaterialTheme.colorScheme.onSurface else Color.White,
            animationSpec = tween(250), label = "barContent"
        )
        val density = LocalDensity.current
        val collapsePx = with(density) { (HERO_HEIGHT - 140.dp).toPx() }
        val heroProgress by remember(collapsePx) {
            derivedStateOf {
                if (listState.firstVisibleItemIndex == 0) (listState.firstVisibleItemScrollOffset / collapsePx).coerceIn(0f, 1f) else 1f
            }
        }
        val isScrolled by remember { derivedStateOf { heroProgress > 0.5f } }
        val topBarProgress by animateFloatAsState(
            targetValue = if (isScrolled) 1f else 0f,
            animationSpec = tween(600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "topBarProgress"
        )
        val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
        val glassOn = LocalGlassMode.current != GlassMode.Off
        val showGlass by remember { derivedStateOf { heroProgress > 0.01f } }
        if (showGlass) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(statusTop + 52.dp + 22.dp)
                    .graphicsLayer {
                        alpha = heroProgress
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }
                    .then(
                        if (glassOn) Modifier.glassSurface(
                            state = listGlass,
                            shape = androidx.compose.ui.graphics.RectangleShape,
                            fallback = surface.copy(alpha = 0.92f),
                            tint = surface,
                            rim = Color.Transparent,
                            tintAlpha = 0.5f,
                            blur = 24.dp,
                            rimWidth = 0.dp
                        ) else Modifier.background(surface.copy(alpha = 0.9f))
                    )
                    .drawWithContent {
                        drawContent()
                        // the glass melts into the page at its lower edge, no line where it stops
                        drawRect(
                            brush = Brush.verticalGradient(0f to Color.Black, 0.6f to Color.Black, 1f to Color.Transparent),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
            )
        }

        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp).height(52.dp)
                    .offset(y = (-8).dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shapeFill = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
                Box(contentAlignment = Alignment.CenterStart) {
                    // brand over the hero
                    Row(
                        Modifier.graphicsLayer {
                            val a = 1f - topBarProgress
                            alpha = a
                            val sc = 1f - topBarProgress * 0.25f
                            scaleX = sc; scaleY = sc
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                            renderEffect = if (a > 0.001f) barBlur(topBarProgress * 15f) else null
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.primebox.R.drawable.prime_logo),
                            contentDescription = "PrimeBox",
                            modifier = Modifier.size(30.dp).logoFlightTarget(LocalLogoFlight.current)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "PrimeBox",
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic,
                            letterSpacing = (-0.4).sp,
                            color = Color.White
                        )
                    }
                    // "Home" once the hero is gone
                    Text(
                        "Home",
                        maxLines = 1,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.9).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.graphicsLayer {
                            alpha = topBarProgress
                            renderEffect = if (topBarProgress > 0.001f) barBlur((1f - topBarProgress) * 15f) else null
                        }
                    )
                }
                Spacer(Modifier.weight(1f))
                // the profile photo sits where the gear was; tapping it opens the small menu that grows out of it
                ProfileAvatar(
                    path = profilePath,
                    modifier = Modifier
                        .graphicsLayer {
                            val sc = 1f - topBarProgress * 0.1f
                            scaleX = sc; scaleY = sc
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                            alpha = if (ProfileMenu.visible) 0f else 1f
                        }
                        .onGloballyPositioned { avatarBounds = it.boundsInRoot() }
                        .settingsOriginTarget(),
                    onClick = { ProfileMenu.visible = true; ProfileMenu.open = true }
                )
            }
        }
        ProfilePopup(
            open = ProfileMenu.open,
            anchor = avatarBounds,
            photoPath = profilePath,
            name = profileName,
            isAdmin = com.primebox.data.Store.isAdmin,
            onDismiss = { ProfileMenu.open = false },
            // the menu stays open underneath: coming back from Profile / Settings / Sources it is still there
            onProfile = { onOpenProfile() },
            onSettings = { onOpenSettings() },
            onSources = { onOpenSwitcher() },
            onClosed = { ProfileMenu.visible = false },
        )
    }
}

internal val HERO_HEIGHT = 450.dp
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

    // One tap handler for the whole hero, on its outermost box. The pages are stacked on the same spot, so a handler on
    // each page depends on which of them the touch reaches; this one asks the pager which card is showing, so a
    // tap anywhere on the picture always opens the card you see. (Swipes are not taps and go to the pager.)
    val openCurrent by androidx.compose.runtime.rememberUpdatedState(onOpen)
    Box(
        modifier.fillMaxWidth().height(HERO_HEIGHT + HERO_FILTER_ROOM)
            .pointerInput(items) {
                detectTapGestures {
                    val card = items.getOrNull(pager.currentPage) ?: return@detectTapGestures
                    com.primebox.data.DevLog.log("HERO", "tap opens \"${card.name}\" (page ${pager.currentPage})")
                    openCurrent(card, "hero|${card.url}")
                }
            }
    ) {
        HeroPageChange(
            pager = pager,
            pageCount = items.size,
            autoAdvance = com.primebox.data.Store.heroAutoplay && items.size > 1 && !pageCovered,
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
            val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
            // at rest only the page on screen pays for blur / glass; the pre-built neighbours join in the moment a swipe
            // or the auto-advance starts, so a hero change never has three blurred full-screen pages running
            val live by remember { derivedStateOf { kotlin.math.abs(pageOffset()) < 0.999f || pager.isScrollInProgress } }
            // the cards all sit on the same spot (the wipe changes them in place), so only the one actually showing may
            // take the tap: otherwise the invisible next card, drawn on top, opens its own details
            val offsetNow by androidx.compose.runtime.rememberUpdatedState(pageOffset)
            val showing by remember { derivedStateOf { kotlin.math.abs(offsetNow()) < 0.5f } }
            var pagePos by remember { mutableStateOf(Offset.Zero) }
            var pageSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
            Box(Modifier.fillMaxSize().onSizeChanged { pageSize = it }.onGloballyPositioned { pagePos = it.positionInRoot() }) {
                Box(
                    // the sources stay attached for the page's whole life: adding and removing a haze source while the
                    // pager is laying out crashed with "LayoutCoordinate operations are only valid when isAttached"
                    Modifier.fillMaxSize().heroMediaDrift(pageOffset)
                ) {
                PosterArt(card.poster, card.name, Modifier.fillMaxSize(), crossfadeMillis = 500, alignment = Alignment.TopCenter)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = 0.96f),
                            0.10f to surface.copy(alpha = 0.78f),
                            0.22f to surface.copy(alpha = 0.34f),
                            0.34f to Color.Transparent,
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
                var blurReady by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { if (!blurReady) { kotlinx.coroutines.delay(450); blurReady = true }; heroBlurWarm = true }
                val blurAlpha by androidx.compose.animation.core.animateFloatAsState(
                    if (blurReady) 1f else 0f, tween(if (blurReady) 280 else 0), label = "heroBlurIn"
                )
                // The blur is the page's own poster, blurred and masked to the top and bottom strips. It needs no
                // backdrop capture at all (the capture clashed with the wipe's recorded layers and tore the picture),
                // and it moves with the poster, so it can never lag behind it.
                if (LocalGlassMode.current != GlassMode.Off && blurReady && live &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                ) {
                    val topPx = with(androidx.compose.ui.platform.LocalDensity.current) { (statusTop + 130.dp).toPx() }
                    val botPx = with(androidx.compose.ui.platform.LocalDensity.current) { 300.dp.toPx() }
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                alpha = blurAlpha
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
                            }
                            .heroMediaDrift(pageOffset)
                    ) {
                        PosterArt(
                            card.poster, card.name,
                            Modifier.fillMaxSize().blur(24.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded),
                            crossfadeMillis = 0
                        )
                    }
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
                    // "[Hindi] [CAM]" tags are not part of the name: the name stays clean, the tags become small pills
                    val tags = remember(card.name) { Regex("\\[([^\\]]+)\\]").findAll(card.name).map { it.groupValues[1].trim() }.toList() }
                    val cleanName = remember(card.name) { card.name.replace(Regex("\\[[^\\]]*\\]"), " ").replace(Regex("\\s{2,}"), " ").trim().ifBlank { card.name } }
                    Text(
                        cleanName,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp,
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 4f), 18f)
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val chips = listOfNotNull(card.type, card.quality) + tags
                    if (chips.isNotEmpty()) {
                        Row(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            chips.take(4).forEach { t ->
                                Text(
                                    t.toString(),
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                                        .border(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f), CircleShape)
                                        .padding(horizontal = 11.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Frosted glass pill: the hero's own poster, blurred, shows through it (no backdrop capture, so it can
                        // never tear against the page-change wipe), with a tint, a top highlight and a hairline rim.
                        val playTouch = rememberGlassTouch()
                        val glassMode = LocalGlassMode.current
                        var pillPos by remember { mutableStateOf(Offset.Zero) }
                        Box(
                            // a fixed, small pill: the blurred copy inside is as big as the page and must not widen it
                            Modifier.height(40.dp).width(132.dp)
                                .liquidTouch(playTouch, 1.12f)
                                .onGloballyPositioned { pillPos = it.positionInRoot() }
                                .clip(CircleShape)
                                .background(Color(0xFF4A4340).copy(alpha = 0.40f))
                                .clickable(enabled = showing) { onOpen(card, sharedKey) }
                        ) {
                            if (glassMode != GlassMode.Off && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && pageSize.width > 0) {
                                val dx = (pagePos.x - pillPos.x).toInt()
                                val dy = (pagePos.y - pillPos.y).toInt()
                                val widthDp = with(androidx.compose.ui.platform.LocalDensity.current) { pageSize.width.toDp() }
                                val heightDp = with(androidx.compose.ui.platform.LocalDensity.current) { pageSize.height.toDp() }
                                PosterArt(
                                    card.poster, card.name,
                                    Modifier.wrapContentSize(unbounded = true, align = Alignment.TopStart)
                                        .requiredSize(widthDp, heightDp)
                                        .offset { androidx.compose.ui.unit.IntOffset(dx, dy) }
                                        .blur(20.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded),
                                    crossfadeMillis = 0, showTitleFallback = false, alignment = Alignment.TopCenter
                                )
                            }
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = if (glassMode == GlassMode.Liquid) 0.30f else 0.20f),
                                        0.5f to Color.White.copy(alpha = 0.04f),
                                        1f to Color.Black.copy(alpha = 0.16f)
                                    )
                                )
                            )
                            Box(Modifier.matchParentSize().border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape))
                            Row(
                                Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "WATCH", color = Color.White, fontSize = 15.sp,
                                fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp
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
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.004f }.sharedPoster(ctx, "hero|${sourceCard.url}", 0.dp)) {
                PosterArt(sourceCard.poster, sourceCard.name, Modifier.fillMaxSize(), crossfadeMillis = 0, alignment = Alignment.TopCenter)
                // the same scrim the hero page wears, so the picture does not change brightness the instant it lifts off
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = 0.96f),
                            0.10f to surface.copy(alpha = 0.78f),
                            0.22f to surface.copy(alpha = 0.34f),
                            0.34f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.68f to surface.copy(alpha = 0.22f),
                            0.86f to surface.copy(alpha = 0.45f),
                            0.96f to surface.copy(alpha = 0.78f),
                            1f to surface
                        )
                    )
                )
            }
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
private fun Top10Card(rank: Int, card: Card, ctx: SharedCtx?, key: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.width(132.dp)) {
        PosterCard(card, onClick = onClick, width = 132.dp, ctx = ctx, sharedKey = key, showTitle = false)
        // the rank sits on the poster, bottom-left, big and italic, in the accent colour with a soft shadow so it reads on any artwork
        Text(
            rank.toString(),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 72.sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
                letterSpacing = (-4).sp,
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 4f), 16f)
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 0.dp)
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

// blur steps of 3 px, cached, so the 600 ms swap in the top bar reuses a handful of effects instead of one per frame
private val barBlurCache = HashMap<Int, androidx.compose.ui.graphics.RenderEffect>()
private fun barBlur(px: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return null
    val step = (px / 3f).toInt() * 3
    if (step < 1) return null
    return barBlurCache.getOrPut(step) { androidx.compose.ui.graphics.BlurEffect(step.toFloat(), step.toFloat()) }
}


/** The photo picker: copies the chosen picture into the app and keeps it. Returns a launcher. */
@Composable
internal fun rememberProfilePhotoPicker(current: String, onPicked: (String) -> Unit): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val file = java.io.File(context.filesDir, "profile_${System.currentTimeMillis()}.jpg")
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { out -> input.copyTo(out) }
                }
            }.isSuccess
            if (ok) {
                java.io.File(current).takeIf { current.isNotBlank() }?.delete()
                com.primebox.data.Store.profilePhoto = file.absolutePath
                onPicked(file.absolutePath)
            }
        }
    }
    return { launcher.launch("image/*") }
}

/** Round profile photo in the top bar; tap opens the profile menu. */
@Composable
private fun ProfileAvatar(path: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (path.isNotBlank() && java.io.File(path).exists()) {
            coil.compose.AsyncImage(
                model = java.io.File(path),
                contentDescription = "Profile",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Filled.Person, contentDescription = "Profile")
        }
    }
}
