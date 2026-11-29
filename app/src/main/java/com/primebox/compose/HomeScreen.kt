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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
private object HomeSession {
    val rows = HashMap<String, List<HomeCache.Row>>()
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

    LaunchedEffect(providerName, reload) {
        if (providers.isEmpty()) {
            loading = false
            return@LaunchedEffect
        }
        val manual = reload != handledReload
        handledReload = reload

        // disk cache is read off the main thread
        val cached = withContext(Dispatchers.IO) { HomeCache.load(context, providerName) }
        if (cached != null && cached.rows.isNotEmpty() && rows.isEmpty()) {
            rows = cached.rows
            HomeSession.rows[providerName] = cached.rows
        }
        val fresh = cached != null && cached.rows.isNotEmpty() &&
            System.currentTimeMillis() - cached.time < CACHE_TTL_MS
        if (fresh && !manual) {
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
                            val page = api.mainPage.firstOrNull() ?: MainPageData("", "", false)
                            val response = withTimeout(15_000) {
                                api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages))
                            } ?: return@runCatching api.name to emptyList<HomeCache.Row>()
                            val rows = response.items.mapNotNull { list ->
                                val cards = list.list.map { Card.from(it) }.distinctBy { it.url }
                                if (cards.isEmpty()) null
                                else HomeCache.Row(
                                    name = if (multi) "${api.name}  •  ${list.name}" else list.name,
                                    items = cards,
                                    horizontal = list.isHorizontalImages
                                )
                            }
                            api.name to rows
                        }.getOrDefault(api.name to emptyList())
                    }
                }
            }
            jobs.awaitAll()
        }
        loading = false
        refreshing = false
        val merged = fetched.flatMap { it.second }.sortedBy { rowPriority(it.name) }
        if (merged.isEmpty()) {
            if (rows.isEmpty()) error = "No extension returned content — check your connection or the sources"
            else snackbar.showSnackbar("Couldn't refresh — showing saved content")
            return@LaunchedEffect
        }
        rows = merged
        HomeSession.rows[providerName] = merged
        withContext(Dispatchers.IO) { HomeCache.save(context, providerName, merged) }
    }

    val visibleRows = remember(rows, selectedType) {
        val type = selectedType
        if (type == null) rows else rows.mapNotNull { row ->
            val filtered = row.items.filter { it.type.equals(type, true) }
            if (filtered.isEmpty()) null else row.copy(items = filtered)
        }
    }
    // rotate the hero window on every reload so the banners change instead of repeating.
    // distinctBy keeps page keys unique, which the pager now relies on.
    val heroItems = remember(visibleRows, reload) {
        val pool = visibleRows.flatMap { it.items }.distinctBy { it.url }
        if (pool.isEmpty()) emptyList()
        else (0 until minOf(6, pool.size)).map { pool[(it + reload * 3) % pool.size] }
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
            onRefresh = { reload++ },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().glassSource(listGlass),
                contentPadding = PaddingValues(bottom = 24.dp + LocalBarInset.current)
            ) {
                when {
                    heroItems.isNotEmpty() -> item(key = "hero") {
                        HeroPager(heroItems, ctx) { card, key -> onOpenDetail(card, key) }
                    }
                    loading && rows.isEmpty() -> item(key = "hero-skeleton") {
                        Box(Modifier.fillMaxWidth().height(HERO_HEIGHT).shimmer())
                    }
                    else -> item(key = "bar-space") { Spacer(Modifier.height(150.dp)) }
                }

                when {
                    providers.isEmpty() && !extensionsReady -> item { SkeletonRow() }

                    providers.isEmpty() -> item {
                        EmptyState(
                            icon = Icons.Filled.Extension,
                            title = "No extension yet",
                            body = "Add a repository or import a .cs3 file, then pick a source.",
                            actionLabel = "Open extensions",
                            onAction = onOpenExtensions
                        )
                    }

                    loading && rows.isEmpty() -> item { SkeletonRow() }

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
                            Column {
                                SectionHeader(
                                    if (index == top10Index) "Top 10 • ${row.name}" else row.name,
                                    onSeeAll = { sheetRow = row }
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(if (index == top10Index) 4.dp else 10.dp)
                                ) {
                                    if (index == top10Index && !row.horizontal) {
                                        itemsIndexed(row.items.take(10)) { rank, card ->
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

        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .then(
                    if (LocalGlassMode.current != GlassMode.Off) {
                        Modifier
                            .glassSurface(
                                state = listGlass,
                                shape = androidx.compose.ui.graphics.RectangleShape,
                                fallback = surface,
                                tint = surface,
                                rim = Color.Transparent,
                                tintAlpha = 0.12f + 0.4f * (1f - scrim),
                                blur = 20.dp
                            )
                            .drawBehind {
                                drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f * scrim), Color.Transparent)))
                            }
                    } else {
                        Modifier.drawBehind {
                            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f * scrim), Color.Transparent)))
                            drawRect(surface.copy(alpha = 1f - scrim))
                        }
                    }
                )
                .statusBarsPadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "PrimeBox",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 0.5.sp,
                    color = content
                )
                Spacer(Modifier.width(8.dp))
                // fixed-size chip: no layout thrash while the sheet opens
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = pillContainer,
                    contentColor = pillContent,
                    modifier = Modifier.height(30.dp).clickable { onOpenSwitcher() }
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Layers,
                            contentDescription = "All sources",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "All",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = onOpenSettings,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = content)
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
            FilterCapsule(
                api = provider,
                rows = rows,
                selected = selectedType,
                onSelect = { selectedType = it },
                overImage = !solidBar,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }
    }
}

private val HERO_HEIGHT = 560.dp

/** Full-bleed hero: swipeable, auto-advances every 5 s (paused while dragging), dot indicator. */
@Composable
private fun HeroPager(items: List<Card>, ctx: SharedCtx?, onOpen: (Card, String) -> Unit) {
    val pager = rememberPagerState { items.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    // stable content identity: an index must never stand in for a title
    val heroIds = remember(items) { items.map { it.url } }

    // reconcile the pager whenever the hero list is refreshed, rotated or filtered
    LaunchedEffect(heroIds) {
        if (items.isEmpty()) return@LaunchedEffect
        val target = pager.currentPage.coerceIn(0, items.lastIndex)
        if (target != pager.currentPage) pager.scrollToPage(target)
    }

    // a single autoplay job that never fights a drag or an in-flight scroll
    LaunchedEffect(heroIds, dragged) {
        if (items.size < 2 || dragged) return@LaunchedEffect
        while (true) {
            delay(5000)
            if (dragged || pager.isScrollInProgress) continue
            pager.animateScrollToPage((pager.settledPage + 1) % items.size)
        }
    }
    val surface = MaterialTheme.colorScheme.surface

    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            // page identity is the content url, so a rotated list cannot reuse a slot
            key = { page -> items.getOrNull(page)?.url ?: "hero-page-$page" }
        ) { page ->
            val card = items[page]
            val sharedKey = "hero|${card.url}"
            // only the settled page owns the shared element; neighbours must not register it
            val settled = pager.settledPage == page
            val gs = rememberGlassState()
            Box(Modifier.fillMaxSize().clickable { onOpen(card, sharedKey) }) {
                Box(Modifier.fillMaxSize().glassSource(gs)) {
                PosterArt(
                    card.poster,
                    card.name,
                    Modifier.fillMaxSize().then(
                        if (settled) Modifier.sharedPoster(ctx, sharedKey) else Modifier
                    ),
                    crossfadeMillis = 0
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.30f),
                            0.32f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.76f to surface.copy(alpha = 0.60f),
                            0.90f to surface.copy(alpha = 0.90f),
                            1f to surface
                        )
                    )
                )
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 44.dp),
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

        if (items.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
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
    }
}

/** "Top 10" tile: a large outlined rank numeral tucked behind the poster. */
@Composable
private fun Top10Card(rank: Int, card: Card, ctx: SharedCtx?, key: String, onClick: () -> Unit) {
    Box(Modifier.height(168.dp)) {
        Text(
            rank.toString(),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 120.sp,
                fontWeight = FontWeight.Black,
                drawStyle = Stroke(width = 5f, join = StrokeJoin.Round)
            ),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.BottomStart).offset(x = 2.dp, y = 14.dp)
        )
        PosterCard(
            card, onClick = onClick, width = 112.dp, ctx = ctx, sharedKey = key, showTitle = false,
            modifier = Modifier.align(Alignment.BottomEnd).padding(start = if (rank >= 10) 96.dp else 62.dp)
        )
    }
}

/** Loading state that mirrors the real layout: hero block, then section + card rows. */
@Composable
private fun SkeletonRow() {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(HERO_HEIGHT - 40.dp)
                .clip(RoundedCornerShape(28.dp))
                .shimmer()
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.height(16.dp).width(120.dp).clip(RoundedCornerShape(8.dp)).shimmer())
            Box(Modifier.height(12.dp).width(52.dp).clip(RoundedCornerShape(6.dp)).shimmer())
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(3) { PosterSkeleton() }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.height(16.dp).width(96.dp).clip(RoundedCornerShape(8.dp)).shimmer())
            Box(Modifier.height(12.dp).width(52.dp).clip(RoundedCornerShape(6.dp)).shimmer())
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(3) { PosterSkeleton() }
        }
    }
}

/**
 * "All" filter capsule. Collapsed it is a single chip showing the current filter; tapping it
 * grows a capsule (animated) that holds every other filter. Picking one applies it and folds back.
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
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    val capsuleColor by animateColorAsState(
        if (!expanded) Color.Transparent
        else if (overImage) Color.Black.copy(alpha = 0.45f) else scheme.surfaceContainerHigh,
        animationSpec = tween(250), label = "capsule"
    )
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = if (overImage) Color.Black.copy(alpha = 0.38f) else scheme.surfaceContainerHigh,
        labelColor = if (overImage) Color.White else scheme.onSurface,
        iconColor = if (overImage) Color.White else scheme.onSurfaceVariant,
        selectedContainerColor = if (overImage) Color.White else scheme.secondaryContainer,
        selectedLabelColor = if (overImage) Color.Black else scheme.onSecondaryContainer,
        selectedLeadingIconColor = if (overImage) Color.Black else scheme.onSecondaryContainer,
        selectedTrailingIconColor = if (overImage) Color.Black else scheme.onSecondaryContainer
    )
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")
    val others = buildList<String?> {
        if (selected != null) add(null)
        types.filter { it != selected }.forEach { add(it) }
    }

    Surface(
        shape = CircleShape,
        color = capsuleColor,
        modifier = modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = 380f))
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(if (expanded) 4.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // the current filter: always visible, toggles the capsule
            FilterChip(
                selected = true,
                onClick = { expanded = !expanded },
                label = { Text(selected ?: "All") },
                leadingIcon = { Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                trailingIcon = {
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse filters" else "Show filters",
                        modifier = Modifier.size(FilterChipDefaults.IconSize).rotate(arrow)
                    )
                },
                shape = CircleShape,
                colors = chipColors,
                border = null
            )
            AnimatedVisibility(
                visible = expanded,
                enter = expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 320f)) + fadeIn(tween(220)),
                exit = shrinkHorizontally(tween(200)) + fadeOut(tween(120))
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    others.forEach { type ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onSelect(type)
                                expanded = false
                            },
                            label = { Text(type ?: "All") },
                            shape = CircleShape,
                            colors = chipColors,
                            border = null
                        )
                    }
                }
            }
        }
    }
}

/** Trending / language rows float to the top, like CloudStream's ordered home. */
private fun rowPriority(name: String): Int {
    val n = name.lowercase()
    var score = 100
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
