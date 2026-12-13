@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.primebox.compose

import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.State
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.primebox.data.Card
import com.primebox.data.Store
import com.primebox.ext.Providers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout


/** Holds the search screen state outside the route composition so Back restores it. */
object SearchSession {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Card>>(emptyList())
    var searched by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var noExtension by mutableStateOf(false)
    val gridState = androidx.compose.foundation.lazy.grid.LazyGridState()
}

@Composable
fun SearchScreen(
    onOpenDetail: (Card, String) -> Unit,
    onOpenExtensions: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    var query by SearchSession::query
    var results by SearchSession::results
    var searched by SearchSession::searched
    var loading by remember { mutableStateOf(false) }
    var debouncing by remember { mutableStateOf(false) }
    var searchId by remember { mutableIntStateOf(0) }
    var error by SearchSession::error
    var noExtension by SearchSession::noExtension
    var recent by remember { mutableStateOf(Store.recentSearches()) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
    }
    // if anything ever takes focus away while the user is still typing, hand it back and bring the keyboard up again
    var fieldFocused by remember { mutableStateOf(false) }
    var lastTyped by remember { mutableStateOf(0L) }
    LaunchedEffect(loading, results) {
        if (!fieldFocused && System.currentTimeMillis() - lastTyped < 4_000L) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }

    fun runSearch(text: String, hideKeyboard: Boolean = true) {
        val q = text.trim()
        if (q.isEmpty()) return
        if (hideKeyboard) keyboard?.hide()
        // only the selected extension is searched; the others stay switched off
        val apis = Providers.enabled()
        if (apis.isEmpty()) {
            noExtension = true
            return
        }
        noExtension = false
        Store.addRecentSearch(q)
        recent = Store.recentSearches()
        job?.cancel() // an older, slower search must not overwrite the newest one
        val myId = ++searchId
        loading = true
        error = null
        job = scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    val gate = Semaphore(5)
                    val jobs = apis.map { api ->
                        async(Dispatchers.IO) {
                            gate.withPermit {
                                val outcome = runCatching {
                                    withTimeout(25_000) { api.search(q) }.orEmpty()
                                }
                                com.primebox.data.DevLog.log(
                                    "SEARCH",
                                    api.name + " \"" + q + "\": " + (
                                        outcome.exceptionOrNull()?.let { e -> "failed " + e.javaClass.simpleName }
                                            ?: ((outcome.getOrNull()?.size ?: 0).toString() + " hit(s)")
                                        )
                                )
                                outcome.getOrDefault(emptyList()).map { Card.from(it) }
                            }
                        }
                    }
                    jobs.awaitAll().flatten().distinctBy { it.url }
                        .sortedByDescending { it.api?.contains("MovieBox", true) == true }
                }
                if (myId == searchId) {
                    searched = true
                    results = if (Store.adultMode) found else found.filter { !Store.isAdult(it.name) }
                    error = if (found.isEmpty()) "No source returned results for \"$q\"" else null
                }
            } finally {
                // a cancelled search must never leave the spinner running, but an old one finishing
                // late must not switch the loading state off for the newer search that replaced it
                if (myId == searchId) loading = false
            }
        }
    }

    // live search: fire after a short pause in typing, not only on the keyboard action
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            debouncing = false
            if (loading) { job?.cancel(); searchId++; loading = false }
            return@LaunchedEffect
        }
        // the placeholder cards start the moment typing starts, not after the pause
        debouncing = true
        try {
            delay(400)
            // searching while typing must never pull the keyboard away
            runSearch(q, hideKeyboard = false)
        } finally {
            debouncing = false
        }
    }
    val showSkeleton = !noExtension && (loading || debouncing)

    val glassState = rememberGlassState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val titleBlock = 62.dp
    val headerH = statusTop + 18.dp + titleBlock + 48.dp + 16.dp
    val gridState = SearchSession.gridState
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { ScrollPerf.scrolling = it }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { ScrollPerf.scrolling = false } }
    val collapsed by remember {
        androidx.compose.runtime.derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 24
        }
    }
    val collapse by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            700, easing = androidx.compose.animation.core.CubicBezierEasing(0.57f, 0.53f, 0f, 1f)
        ),
        label = "searchCollapse"
    )
    val travel = with(density) { titleBlock.toPx() }
    val inkColor = MaterialTheme.colorScheme.onSurface
    val pageColor = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize()) {
    run {
        val inner = PaddingValues(0.dp)
        val gridShown = !noExtension && error == null && results.isNotEmpty()
        val topInset = headerH
        Column(Modifier.fillMaxSize().glassSource(glassState)) {
            if (!gridShown) Spacer(Modifier.height(topInset))
            if (loading && !showSkeleton) WavyProgress(
                progress = null,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = if (gridShown) topInset else 0.dp, bottom = 4.dp)
            )

            when {
                showSkeleton -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    userScrollEnabled = false,
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = if (gridShown) topInset else 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(12) { i ->
                        Column(Modifier.riseIn(i / 3, 14.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).skeleton(RoundedCornerShape(20.dp)))
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth(0.8f).height(12.dp).skeleton(RoundedCornerShape(6.dp)))
                        }
                    }
                }

                noExtension -> EmptyState(
                    icon = Icons.Filled.Extension,
                    title = "No extension installed",
                    body = "Search needs a source. Add an extension first.",
                    actionLabel = "Open extensions",
                    onAction = onOpenExtensions
                )

                error != null -> EmptyState(
                    icon = Icons.Filled.CloudOff,
                    title = "Something went wrong",
                    body = error.orEmpty(),
                    actionLabel = "Try again",
                    onAction = { runSearch(query) }
                )

                searched && !loading && results.isEmpty() -> EmptyState(
                    icon = Icons.Filled.SearchOff,
                    title = "No results",
                    body = "Try another title, or switch the source on the home screen."
                )

                results.isNotEmpty() -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    state = gridState,
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = topInset, bottom = 24.dp + LocalBarInset.current),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(results) { i, card ->
                        Box(Modifier.riseIn(if (i < 12) i / 3 else 0, 18.dp)) {
                            PosterCard(card = card, width = null, onClick = { onOpenDetail(card, "search|${card.url}") })
                        }
                    }
                }

                recent.isNotEmpty() && query.trim().length < 2 -> Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recent searches",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 22.sp),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            Store.clearRecentSearches()
                            recent = emptyList()
                        }) { Text("Clear") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        recent.forEach { item ->
                            AssistChip(
                                onClick = {
                                    query = item
                                    runSearch(item)
                                },
                                label = { Text(item) },
                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) }
                            )
                        }
                    }
                }

                loading -> Box(Modifier.fillMaxSize())

                else -> EmptyState(
                    icon = Icons.Filled.Search,
                    title = "Find something to watch",
                    body = "Type a movie, series or anime. Results come from every installed source at once."
                )
            }
        }
    }
    // Mochy-style header: big title that collapses, pill field, glass band fading in on scroll
    Box(Modifier.fillMaxWidth().height(headerH)) {
        Box(
            Modifier.matchParentSize().graphicsLayer { alpha = collapse }
                .glassBar(glassState)
        )
        Column(Modifier.padding(top = statusTop + 18.dp)) {
            Row(
                Modifier.height(titleBlock).fillMaxWidth().padding(horizontal = 24.dp)
                    .graphicsLayer {
                        alpha = (1f - collapse * 1.6f).coerceIn(0f, 1f)
                        translationY = -collapse * travel
                        val sc = 1f - collapse * 0.18f
                        scaleX = sc; scaleY = sc
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Search",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 34.sp
                    ),
                    color = inkColor, maxLines = 1
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                    .graphicsLayer { translationY = -collapse * travel },
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier.weight(1f).height(48.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(
                            "Search movies, series, anime…",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                        )
                        androidx.compose.foundation.text.BasicTextField(
                            value = query, onValueChange = { query = it; lastTyped = System.currentTimeMillis() }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, color = inkColor),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch(query); keyboardController?.hide() }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                                .onFocusChanged { fieldFocused = it.isFocused }
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Filled.Close, contentDescription = "Clear",
                            modifier = Modifier.size(20.dp).clickable { query = ""; runCatching { focus.requestFocus() } }
                        )
                    }
                }
            }
        }
    }
    }
}
