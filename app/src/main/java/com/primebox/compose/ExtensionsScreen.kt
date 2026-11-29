@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.primebox.compose

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.data.Store
import com.primebox.ext.ExtensionManager
import com.primebox.ext.Languages
import com.primebox.ext.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExtensionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val restartRequired by ExtensionManager.restartRequired.collectAsStateWithLifecycle()

    var providers by remember { mutableStateOf(Providers.all()) }
    var installed by remember { mutableStateOf(ExtensionManager.loaded()) }
    var repos by remember { mutableStateOf(Store.repositories) }
    var activeName by remember { mutableStateOf(Store.activeProvider) }
    var repoInput by remember { mutableStateOf("") }
    var repoState by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var repoPlugins by remember { mutableStateOf<Map<String, List<ExtensionManager.RepoPlugin>>>(emptyMap()) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var diagnostics by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val failedPicks = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var confirmRemove by remember { mutableStateOf(false) }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun refresh() {
        providers = Providers.all()
        installed = ExtensionManager.loaded()
        repos = Store.repositories
        activeName = Store.activeProvider
    }

    val filteredProviders = remember(providers, query) {
        if (query.isBlank()) providers else providers.filter { it.name.contains(query, true) }
    }
    val filteredInstalled = remember(installed, query) {
        if (query.isBlank()) installed else installed.filter { it.name.contains(query, true) }
    }
    val filteredPresets = remember(query) {
        if (query.isBlank()) ExtensionManager.PRESETS
        else ExtensionManager.PRESETS.filter { it.name.contains(query, true) || it.url.contains(query, true) }
    }
    val filteredRepos = remember(repos, query, repoPlugins, repoState) {
        if (query.isBlank()) repos
        else repos.filter { url ->
            url.contains(query, true) ||
                repoState[url]?.contains(query, true) == true ||
                repoPlugins[url]?.any { it.name.contains(query, true) } == true
        }
    }

    // The drop-in folder lives on shared storage; Android 11+ needs "all files access" for it.
    val needsAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val (ok, message) = withContext(Dispatchers.IO) { ExtensionManager.importFromUri(context, uri) }
                say(message)
                if (ok) refresh()
            }
        }
    }

    fun loadRepo(url: String) {
        repoState = repoState + (url to "Loading…")
        scope.launch {
            val result = runCatching { ExtensionManager.fetchRepo(url) }
            val info = result.getOrNull()
            if (info == null) {
                repoState = repoState + (url to ("Failed — " + (result.exceptionOrNull()?.message ?: "unknown error")))
            } else {
                repoState = repoState + (url to "${info.name}  •  ${info.plugins.size} extensions")
                repoPlugins = repoPlugins + (url to info.plugins)
            }
        }
    }

    val glassState = rememberGlassState()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(Modifier.glassBar(glassState)) {
                TopAppBar(
                    title = { Text("Extensions") },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    colors = glassBarColors()
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().glassSource(glassState),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, top = inner.calculateTopPadding() + 8.dp, bottom = inner.calculateBottomPadding() + 24.dp + LocalBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile("${repos.size}", "Repos", Modifier.weight(1f))
                    StatTile("${providers.size}", "Sources", Modifier.weight(1f))
                    StatTile("${installed.size}", "Installed", Modifier.weight(1f))
                }
            }

            if (restartRequired) {
                item {
                    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                        Text(
                            "Restart PrimeBox to finish removing or updating an extension — its old code stays loaded until then.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            if (needsAllFiles) {
                item {
                    OutlinedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Allow file access", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Needed to load extensions dropped into /Cloudstream3/plugins or Download. Importing with the file picker works without it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                            )
                            FilledTonalButton(onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            }) { Text("Open settings") }
                        }
                    }
                }
            }

            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { runCatching { importer.launch(arrayOf("*/*")) } },
                        label = { Text("Import .cs3") },
                        leadingIcon = { Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val (count, message) = withContext(Dispatchers.IO) { ExtensionManager.scanDownloads(context) }
                                say(message)
                                if (count > 0) refresh()
                            }
                        },
                        label = { Text("Scan Download") },
                        leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { ExtensionManager.loadAll(context) }
                                refresh()
                                say("Reloaded")
                            }
                        },
                        label = { Text("Reload") },
                        leadingIcon = { Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            scope.launch {
                                SourceHealth.testAll()
                                refresh()
                            }
                        },
                        label = { Text("Test sources") },
                        leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = { diagnostics = ExtensionManager.diagnosticsText(context) },
                        label = { Text("Load log") },
                        leadingIcon = { Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search repositories and extensions") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item { SectionLabel("Repositories") }
            items(filteredPresets) { preset ->
                ListItem(
                    headlineContent = { Text(preset.name) },
                    supportingContent = { Text("One tap add") },
                    trailingContent = {
                        Button(onClick = {
                            Store.addRepository(preset.url)
                            refresh()
                            loadRepo(preset.url)
                        }) { Text("Add") }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("Repository URL") },
                        placeholder = { Text("https://example.com/repo.json") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.size(8.dp))
                    Button(onClick = {
                        val url = repoInput.trim()
                        if (url.isNotBlank()) {
                            Store.addRepository(url)
                            repoInput = ""
                            refresh()
                            loadRepo(url)
                        }
                    }) { Text("Add") }
                }
            }

            items(filteredRepos) { repoUrl ->
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 12.dp, end = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                repoUrl,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { loadRepo(repoUrl) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Reload repository")
                            }
                            IconButton(onClick = {
                                Store.removeRepository(repoUrl)
                                refresh()
                            }) { Icon(Icons.Filled.Close, contentDescription = "Remove repository") }
                        }
                        repoState[repoUrl]?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        repoPlugins[repoUrl]?.forEach { plugin ->
                            HorizontalDivider(Modifier.padding(top = 8.dp, end = 12.dp))
                            Row(Modifier.padding(top = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(plugin.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        buildString {
                                            append("v${plugin.version}")
                                            if (plugin.authors.isNotEmpty()) append("  •  ${plugin.authors.joinToString(", ")}")
                                            if (plugin.language != null) append("  •  ${plugin.language}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val busy = plugin.url in installing
                                FilledTonalButton(
                                    enabled = !busy,
                                    onClick = {
                                        installing = installing + plugin.url
                                        scope.launch {
                                            val (ok, message) = ExtensionManager.install(context, plugin)
                                            installing = installing - plugin.url
                                            say(message)
                                            if (ok) {
                                                if (Store.activeProvider.isNullOrBlank()) {
                                                    Providers.all().firstOrNull()?.let { Providers.select(it) }
                                                }
                                                refresh()
                                            }
                                        }
                                    }
                                ) {
                                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else Text("Install")
                                }
                            }
                        }
                    }
                }
            }

            if (SourceHealth.running || SourceHealth.results.isNotEmpty()) {
                item { SectionLabel("Source health") }
                if (SourceHealth.running) {
                    item { Muted("Testing every source — this can take a minute") }
                }
                items(SourceHealth.results) { result ->
                    val icon = remember(result.provider) { ExtensionManager.iconFor(result.provider) }
                    ListItem(
                        headlineContent = { Text(result.provider.name) },
                        supportingContent = {
                            Text(
                                if (result.ok) "Working  •  ${result.ms} ms" else result.reason,
                                color = if (result.ok) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error
                            )
                        },
                        leadingContent = {
                            if (!icon.isNullOrBlank()) {
                                coil.compose.AsyncImage(
                                    model = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp).clip(MaterialTheme.shapes.small)
                                )
                            } else {
                                Box(
                                    Modifier.size(32.dp).clip(MaterialTheme.shapes.small)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) { Text(result.provider.name.take(1)) }
                            }
                        },
                        trailingContent = {
                            if (result.ok) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Working",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Checkbox(
                                    checked = result.provider.name in failedPicks,
                                    onCheckedChange = { on ->
                                        if (on) failedPicks.add(result.provider.name)
                                        else failedPicks.remove(result.provider.name)
                                    }
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
                if (failedPicks.isNotEmpty()) {
                    item {
                        Button(
                            onClick = { confirmRemove = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Remove ${failedPicks.size} failing source(s)") }
                    }
                }
            }

            item { SectionLabel("Active source") }
            if (providers.isEmpty()) {
                item { Muted("No extension loaded") }
            }
            items(filteredProviders) { api ->
                ListItem(
                    headlineContent = { Text(api.name) },
                    supportingContent = { Text(Languages.chip(api.lang)) },
                    leadingContent = { RadioButton(selected = activeName == api.name && Providers.isActive(api), onClick = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable {
                        Providers.select(api)
                        refresh()
                    }
                )
            }

            item { SectionLabel("Installed extensions") }
            if (installed.isEmpty()) {
                item { Muted("Nothing installed yet") }
            }
            items(filteredInstalled) { item ->
                ListItem(
                    headlineContent = { Text(item.name) },
                    supportingContent = {
                        Text(
                            "${if (item.isLocal) "local file" else "downloaded"}  •  " +
                                "v${if (item.version == Int.MIN_VALUE) "?" else item.version}  •  ${item.providers.size} providers"
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = {
                            ExtensionManager.unload(context, item)
                            refresh()
                        }) { Icon(Icons.Filled.Delete, contentDescription = "Remove ${item.name}") }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${failedPicks.size} source(s)?") },
            text = {
                Text(
                    "These extensions failed their test and will be deleted from this device. " +
                        "You can reinstall any of them from a repository later."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val picks = failedPicks.toList()
                    confirmRemove = false
                    failedPicks.clear()
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            picks.forEach { name ->
                                SourceHealth.results.firstOrNull { it.provider.name == name }?.let { result ->
                                    SourceHealth.loadedFor(result.provider)?.let { entry ->
                                        ExtensionManager.unload(context, entry)
                                    }
                                }
                            }
                        }
                        refresh()
                        say("Removed ${picks.size} source(s) — restart PrimeBox to unload them")
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } }
        )
    }

    diagnostics?.let { text ->
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { diagnostics = null },
            confirmButton = { TextButton(onClick = { diagnostics = null }) { Text("Close") } },
            title = { GlassWindowBlur(); Text("Extension log") },
            text = {
                Box(Modifier.height(360.dp)) {
                    SelectionContainer {
                        LazyColumn {
                            item { Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Small rounded count tile used in the header summary. */
@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
