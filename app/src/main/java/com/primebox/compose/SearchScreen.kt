@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.primebox.compose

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
    var error by SearchSession::error
    var noExtension by SearchSession::noExtension
    var recent by remember { mutableStateOf(Store.recentSearches()) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
    }

    fun runSearch(text: String) {
        val q = text.trim()
        if (q.isEmpty()) return
        keyboard?.hide()
        // search every installed source at once, not just the active one
        val apis = Providers.all()
        if (apis.isEmpty()) {
            noExtension = true
            return
        }
        noExtension = false
        Store.addRecentSearch(q)
        recent = Store.recentSearches()
        job?.cancel() // an older, slower search must not overwrite the newest one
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
                searched = true
                results = if (Store.adultMode) found else found.filter { !Store.isAdult(it.name) }
                error = if (found.isEmpty()) "No source returned results for \"$q\"" else null
            } finally {
                // a cancelled search must never leave the spinner running
                loading = false
            }
        }
    }

    // live search: fire after a short pause in typing, not only on the keyboard action
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) return@LaunchedEffect
        delay(400)
        runSearch(q)
    }

    val glass = LocalGlassMode.current != GlassMode.Off
    val glassState = rememberGlassState()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                Modifier.fillMaxWidth().glassBar(glassState).statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search movies, series, anime…") },
                    singleLine = true,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = glassPanelColor(MaterialTheme.colorScheme.surfaceContainerHigh, 0.6f),
                        unfocusedContainerColor = glassPanelColor(MaterialTheme.colorScheme.surfaceContainerHigh, 0.5f)
                    ),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = ""; focus.requestFocus() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        runSearch(query)
                        keyboardController?.hide()
                    }),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                )
            }
        }
    ) { inner ->
        val gridShown = !noExtension && error == null && results.isNotEmpty()
        val topInset = inner.calculateTopPadding()
        Column(
            Modifier.fillMaxSize().glassSource(glassState)
                .padding(if (glass) PaddingValues(bottom = inner.calculateBottomPadding()) else inner)
        ) {
            if (glass && !gridShown) Spacer(Modifier.height(topInset))
            if (loading) WavyProgress(
                progress = null,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (glass && gridShown) topInset else 0.dp, bottom = 4.dp)
            )

            when {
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp + (if (glass) topInset else 0.dp), bottom = 24.dp + LocalBarInset.current),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(results, key = { _, c -> c.url }) { i, card ->
                        Box(Modifier.riseIn(if (i < 12) i / 3 else 0, 18.dp)) {
                            PosterCard(card = card, width = null, onClick = { onOpenDetail(card, "search|${card.url}") })
                        }
                    }
                }

                recent.isNotEmpty() && !loading -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recent searches",
                            style = MaterialTheme.typography.titleSmall,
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
}
