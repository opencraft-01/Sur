@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import java.io.File
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.SystemUpdate
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.toShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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

private const val TAB_REPOS = 0
private const val TAB_INSTALLED = 1
private const val TAB_HEALTH = 2

/** How many extensions a repository card shows before "Show all". */
private const val PLUGIN_PREVIEW = 8

@Composable
fun ExtensionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val restartRequired by ExtensionManager.restartRequired.collectAsStateWithLifecycle()

    var providers by remember { mutableStateOf(Providers.all()) }
    var installed by remember { mutableStateOf(ExtensionManager.loaded()) }
    var offPlugins by remember { mutableStateOf<List<ExtensionManager.Available>>(emptyList()) }
    var repos by remember { mutableStateOf(Store.repositories) }
    var activeName by remember { mutableStateOf(Store.activeProvider) }
    var repoInput by remember { mutableStateOf("") }
    var repoState by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var repoPlugins by remember { mutableStateOf<Map<String, List<ExtensionManager.RepoPlugin>>>(emptyMap()) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var diagnostics by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(TAB_REPOS) }
    val failedPicks = remember { mutableStateListOf<String>() }
    var updating by remember { mutableStateOf(false) }
    var bulkMsg by remember { mutableStateOf("") }
    var bulkStep by remember { mutableStateOf("") }
    val expandedRepos = remember { mutableStateListOf<String>() }
    val fullRepos = remember { mutableStateListOf<String>() }
    var confirmRemove by remember { mutableStateOf(false) }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun refresh() {
        providers = Providers.all()
        installed = ExtensionManager.loaded()
        offPlugins = run {
            val adult = Store.adultMode
            val onNames = providers.mapNotNull { it.sourcePlugin }.map { File(it).name }.toSet()
            ExtensionManager.available(context)
                .filter { !it.loaded && it.file.name !in onNames }
                .filter { Providers.looksAdult(it.label + " " + it.file.name) == adult }
        }
        repos = Store.repositories
        activeName = Store.activeProvider
    }

    // keeps the list in step with loading that finishes in the background or from the source picker
    val revisionTick by ExtensionManager.revision.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(revisionTick) { refresh() }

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
                if (ok) {
                    refresh()
                    tab = TAB_INSTALLED
                }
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

    fun addRepo(url: String) {
        Store.addRepository(url)
        refresh()
        if (url !in expandedRepos) expandedRepos.add(url)
        loadRepo(url)
    }

    fun install(plugin: ExtensionManager.RepoPlugin) {
        installing = installing + plugin.url
        scope.launch {
            // an extension is only switched on when it is the first one, or when the user selects it later
            val (ok, message) = ExtensionManager.install(context, plugin, load = Store.activeProvider.isNullOrBlank())
            installing = installing - plugin.url
            say(message)
            if (ok) {
                // the rest of the extensions from the same repository come along by themselves
                val (more, _) = ExtensionManager.installSiblings(context, plugin) { installing = installing + it.url }
                installing = emptySet()
                if (more > 0) say("Also installed $more more extension${if (more == 1) "" else "s"} from this repository")
                if (Store.activeProvider.isNullOrBlank()) {
                    Providers.all().firstOrNull()?.let { Providers.select(it) }
                }
                refresh()
            }
        }
    }

    val glassState = rememberGlassState()
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(Modifier.glassBar(glassState)) {
                MochyTitleBar("Extensions", onBack)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
GlassPage(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().glassSource(glassState),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = inner.calculateTopPadding() + 8.dp,
                bottom = inner.calculateBottomPadding() + 24.dp + LocalBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "overview") {
                OverviewCard(repos.size, providers.size, installed.size, Modifier.riseIn(0))
            }

            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (updating) return@Button
                                updating = true
                                bulkMsg = ""
                                bulkStep = ""
                                scope.launch {
                                    val report = withContext(Dispatchers.IO) {
                                        ExtensionManager.updateAll(context) { name -> bulkStep = name }
                                    }
                                    updating = false
                                    bulkStep = ""
                                    bulkMsg = report.message
                                    refresh()
                                    if (report.updated > 0) {
                                        bulkMsg = "${report.message} — restarting PrimeBox…"
                                        delay(1500)
                                        ExtensionManager.restartApp(context)
                                    }
                                }
                            },
                            shape = androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (updating) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (updating) "Updating…" else "Update all")
                        }
                        FilledTonalButton(
                            onClick = {
                                if (SourceHealth.running) return@FilledTonalButton
                                scope.launch {
                                    SourceHealth.testAll()
                                    refresh()
                                }
                            },
                            shape = androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (SourceHealth.running) "Testing…" else "Test all")
                        }
                    }
                    if (bulkStep.isNotBlank() || bulkMsg.isNotBlank()) {
                        Text(
                            bulkStep.ifBlank { bulkMsg },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )
                    }
                }
            }

            if (restartRequired) {
                item(key = "restart") {
                    Notice(
                        title = "Restart needed",
                        body = "Restart PrimeBox to finish removing or updating an extension. Its old code stays loaded until then.",
                        icon = Icons.Filled.Warning,
                        tone = Tone.Tertiary
                    )
                }
            }

            if (needsAllFiles) {
                item(key = "files") {
                    Notice(
                        title = "Allow file access",
                        body = "Needed to load extensions dropped into /Cloudstream3/plugins or Download. Importing with the file picker works without it.",
                        icon = Icons.Filled.FolderOpen,
                        tone = Tone.Secondary,
                        actionLabel = "Open settings"
                    ) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                LazyRow(
                    Modifier.riseIn(1),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ActionTile("Import .cs3", Icons.Filled.FileOpen, BadgeShape.Cookie9, Tone.Primary) {
                            runCatching { importer.launch(arrayOf("*/*")) }
                        }
                    }
                    item {
                        ActionTile("Scan Download", Icons.Filled.FolderOpen, BadgeShape.Clover4, Tone.Tertiary) {
                            scope.launch {
                                val (count, message) = withContext(Dispatchers.IO) { ExtensionManager.scanDownloads(context) }
                                say(message)
                                if (count > 0) {
                                    refresh()
                                    tab = TAB_INSTALLED
                                }
                            }
                        }
                    }
                    item {
                        ActionTile("Reload", Icons.Filled.Replay, BadgeShape.Cookie6, Tone.Secondary) {
                            scope.launch {
                                withContext(Dispatchers.IO) { ExtensionManager.loadAll(context) }
                                refresh()
                                say("Reloaded")
                            }
                        }
                    }
                    item {
                        ActionTile("Test sources", Icons.Filled.CheckCircle, BadgeShape.Sunny, Tone.Primary) {
                            tab = TAB_HEALTH
                            scope.launch {
                                SourceHealth.testAll()
                                refresh()
                            }
                        }
                    }
                    item {
                        ActionTile("Load log", Icons.Filled.BugReport, BadgeShape.Flower, Tone.Tertiary) {
                            diagnostics = ExtensionManager.diagnosticsText(context)
                        }
                    }
                }
            }

            item(key = "search") {
                TextField(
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
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth().riseIn(2)
                )
            }

            item(key = "tabs") {
                FlowConnectedToggleGroup(
                    options = listOf(
                        FlowToggleOption(TAB_REPOS, "Repos", Icons.Filled.Cloud),
                        FlowToggleOption(TAB_INSTALLED, "Installed", Icons.Filled.Extension),
                        FlowToggleOption(TAB_HEALTH, "Health", Icons.Filled.CheckCircle)
                    ),
                    selected = tab,
                    onSelected = { tab = it },
                    modifier = Modifier.riseIn(3)
                )
            }

            when (tab) {
                // ------------------------------------------------------------ repositories
                TAB_REPOS -> {
                    item(key = "add-repo") {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().animateItem()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                SectionTitle("Add a repository", Icons.Filled.Add, BadgeShape.Cookie9, Tone.Primary)
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = repoInput,
                                    onValueChange = { repoInput = it },
                                    label = { Text("Repository URL") },
                                    placeholder = { Text("https://example.com/repo.json") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.large,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        val url = repoInput.trim()
                                        if (url.isNotBlank()) {
                                            repoInput = ""
                                            addRepo(url)
                                        }
                                    }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    enabled = repoInput.isNotBlank(),
                                    onClick = {
                                        val url = repoInput.trim()
                                        repoInput = ""
                                        addRepo(url)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                    Text("Add repository")
                                }
                            }
                        }
                    }

                    if (filteredPresets.isNotEmpty()) {
                        item(key = "presets") {
                            Column(Modifier.animateItem()) {
                                SectionTitle("Popular", Icons.Filled.Layers, BadgeShape.Clover4, Tone.Tertiary)
                                Spacer(Modifier.height(10.dp))
                                SegmentedGroup {
                                    filteredPresets.forEach { preset ->
                                        row {
                                            val added = preset.url in repos
                                            ListItem(
                                                headlineContent = { Text(preset.name) },
                                                supportingContent = { Text(if (added) "Already added" else "One tap add") },
                                                leadingContent = {
                                                    Icon(Icons.Filled.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                },
                                                trailingContent = {
                                                    FilledTonalButton(enabled = !added, onClick = { addRepo(preset.url) }) {
                                                        Text(if (added) "Added" else "Add")
                                                    }
                                                },
                                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "repos-title") {
                        SectionTitle(
                            "Your repositories",
                            Icons.Filled.Cloud,
                            BadgeShape.Cookie6,
                            Tone.Secondary,
                            count = filteredRepos.size,
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (filteredRepos.isEmpty()) {
                        item(key = "repos-empty") {
                            EmptyBlock(
                                icon = Icons.Filled.Cloud,
                                title = if (repos.isEmpty()) "No repositories yet" else "No match",
                                body = if (repos.isEmpty()) "Add a repository URL above, or pick one of the popular repositories."
                                else "No repository or extension matches your search.",
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                    items(filteredRepos, key = { "repo|$it" }) { repoUrl ->
                        val plugins = repoPlugins[repoUrl].orEmpty()
                        val matching = remember(plugins, query) {
                            if (query.isBlank()) plugins else plugins.filter { it.name.contains(query, true) }
                        }
                        RepoCard(
                            url = repoUrl,
                            state = repoState[repoUrl],
                            plugins = matching,
                            totalPlugins = plugins.size,
                            expanded = repoUrl in expandedRepos || (query.isNotBlank() && matching.isNotEmpty()),
                            showAll = repoUrl in fullRepos,
                            installing = installing,
                            onToggle = { if (repoUrl in expandedRepos) expandedRepos.remove(repoUrl) else expandedRepos.add(repoUrl) },
                            onShowAll = { if (repoUrl !in fullRepos) fullRepos.add(repoUrl) },
                            onReload = {
                                if (repoUrl !in expandedRepos) expandedRepos.add(repoUrl)
                                loadRepo(repoUrl)
                            },
                            onRemove = {
                                Store.removeRepository(repoUrl)
                                expandedRepos.remove(repoUrl)
                                refresh()
                            },
                            onInstall = { install(it) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                // --------------------------------------------------------------- installed
                TAB_INSTALLED -> {
                    item(key = "active-title") {
                        SectionTitle(
                            "Active source",
                            Icons.Filled.Layers,
                            BadgeShape.Cookie9,
                            Tone.Primary,
                            count = filteredProviders.size,
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (filteredProviders.isEmpty()) {
                        item(key = "active-empty") {
                            EmptyBlock(
                                icon = Icons.Filled.Layers,
                                title = if (providers.isEmpty()) "No extension loaded" else "No match",
                                body = if (providers.isEmpty()) "Install an extension from a repository, or import a .cs3 file."
                                else "No source matches your search.",
                                modifier = Modifier.animateItem()
                            )
                        }
                    } else {
                        item(key = "active-group") {
                            SegmentedGroup(Modifier.animateItem()) {
                                filteredProviders.forEach { api ->
                                    row {
                                        val selected = activeName == api.name && Providers.isActive(api)
                                        val icon = remember(api) { ExtensionManager.iconFor(api) }
                                        ListItem(
                                            headlineContent = { Text(api.name) },
                                            supportingContent = { Text(Languages.chip(api.lang)) },
                                            leadingContent = { SourceLogo(icon, api.name) },
                                            trailingContent = { RadioButton(selected = selected, onClick = null) },
                                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                            modifier = Modifier.clickable {
                                                Providers.select(api)
                                                refresh()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (offPlugins.isNotEmpty()) {
                        item(key = "off-title") {
                            SectionTitle(
                                "Switched off — tap to turn on",
                                Icons.Filled.Extension,
                                BadgeShape.Cookie6,
                                Tone.Secondary,
                                count = offPlugins.size,
                                modifier = Modifier.animateItem()
                            )
                        }
                        item(key = "off-group") {
                            SegmentedGroup(Modifier.animateItem()) {
                                offPlugins.forEach { entry ->
                                    row {
                                        ListItem(
                                            headlineContent = { Text(entry.label) },
                                            supportingContent = { Text("Off • " + Languages.chip(entry.lang)) },
                                            leadingContent = { SourceLogo(entry.icon, entry.label) },
                                            trailingContent = { RadioButton(selected = false, onClick = null) },
                                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                            modifier = Modifier.clickable {
                                                scope.launch {
                                                    val ok = ExtensionManager.activate(context, entry)
                                                    refresh()
                                                    say(if (ok) "${entry.label} is now the active source" else (ExtensionManager.lastError ?: "Could not load ${entry.label}"))
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "installed-title") {
                        SectionTitle(
                            "Installed extensions",
                            Icons.Filled.Extension,
                            BadgeShape.Clover4,
                            Tone.Tertiary,
                            count = filteredInstalled.size,
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (filteredInstalled.isEmpty()) {
                        item(key = "installed-empty") {
                            EmptyBlock(
                                icon = Icons.Filled.Extension,
                                title = if (installed.isEmpty()) "Nothing installed yet" else "No match",
                                body = if (installed.isEmpty()) "Open the Repos tab to install your first extension."
                                else "No installed extension matches your search.",
                                modifier = Modifier.animateItem()
                            )
                        }
                    } else {
                        item(key = "installed-group") {
                            SegmentedGroup(Modifier.animateItem()) {
                                filteredInstalled.forEach { item ->
                                    row {
                                        ListItem(
                                            headlineContent = { Text(item.name) },
                                            supportingContent = {
                                                Text(
                                                    "${if (item.isLocal) "Local file" else "Downloaded"}  •  " +
                                                        "v${if (item.version == Int.MIN_VALUE) "?" else item.version}  •  ${item.providers.size} providers"
                                                )
                                            },
                                            leadingContent = {
                                                ShapedIcon(Icons.Filled.Extension, BadgeShape.Cookie6, Tone.Secondary, size = 40.dp, iconSize = 22.dp)
                                            },
                                            trailingContent = {
                                                IconButton(onClick = {
                                                    ExtensionManager.unload(context, item)
                                                    refresh()
                                                }) {
                                                    Icon(
                                                        Icons.Filled.Delete,
                                                        contentDescription = "Remove ${item.name}",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            },
                                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ------------------------------------------------------------------ health
                else -> {
                    item(key = "health-card") {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().animateItem()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                SectionTitle("Source health", Icons.Filled.CheckCircle, BadgeShape.Sunny, Tone.Primary)
                                Text(
                                    "Asks every source for its first home page and records how long it took, or why it failed.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp)
                                )
                                if (SourceHealth.running) {
                                    WavyProgress(null, Modifier.padding(bottom = 12.dp))
                                    Text(
                                        "Testing every source. This can take a minute.",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                SourceHealth.testAll()
                                                refresh()
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(if (SourceHealth.results.isEmpty()) "Test all sources" else "Test again")
                                    }
                                }
                            }
                        }
                    }

                    if (SourceHealth.results.isEmpty() && !SourceHealth.running) {
                        item(key = "health-empty") {
                            EmptyBlock(
                                icon = Icons.Filled.CheckCircle,
                                title = "No results yet",
                                body = "Run a test to see which sources are working.",
                                modifier = Modifier.animateItem()
                            )
                        }
                    }

                    if (SourceHealth.results.isNotEmpty()) {
                        item(key = "health-group") {
                            val working = SourceHealth.results.count { it.ok }
                            Column(Modifier.animateItem()) {
                                SectionTitle(
                                    "Results",
                                    Icons.Filled.Layers,
                                    BadgeShape.Cookie6,
                                    Tone.Secondary,
                                    count = SourceHealth.results.size
                                )
                                Text(
                                    "$working working, ${SourceHealth.results.size - working} failing",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 48.dp, top = 2.dp, bottom = 10.dp)
                                )
                                SegmentedGroup {
                                    SourceHealth.results.forEach { result ->
                                        row {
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
                                                leadingContent = { SourceLogo(icon, result.provider.name) },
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
                                    }
                                }
                            }
                        }
                        if (failedPicks.isNotEmpty()) {
                            item(key = "health-remove") {
                                Button(
                                    onClick = { confirmRemove = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier.fillMaxWidth().animateItem()
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                    Text("Remove ${failedPicks.size} failing source(s)")
                                }
                            }
                        }
                    }
                }
            }
        }
}
    }

    if (confirmRemove) {
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { confirmRemove = false },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = { GlassWindowBlur(); Text("Remove ${failedPicks.size} source(s)?") },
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
                        say("Removed ${picks.size} source(s). Restart PrimeBox to unload them")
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
            icon = { Icon(Icons.Filled.BugReport, contentDescription = null) },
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

// ---------------------------------------------------------------------------- pieces

/** Repositories, sources and installed extensions at a glance, each count on its own shape. */
@Composable
private fun OverviewCard(repos: Int, sources: Int, installed: Int, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Stat(repos, "Repositories", Icons.Filled.Cloud, BadgeShape.Cookie9, Tone.Primary, 0)
            Stat(sources, "Sources", Icons.Filled.Layers, BadgeShape.Clover4, Tone.Tertiary, 1)
            Stat(installed, "Installed", Icons.Filled.Extension, BadgeShape.Cookie6, Tone.Secondary, 2)
        }
    }
}

@Composable
private fun Stat(value: Int, label: String, icon: ImageVector, shape: BadgeShape, tone: Tone, index: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ShapedIcon(icon, shape, tone, size = 52.dp, iconSize = 26.dp, index = index)
        Spacer(Modifier.height(10.dp))
        Text(
            "$value",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A tappable quick action: a shaped icon over a label, squeezing on a spring while pressed. */
@Composable
private fun ActionTile(label: String, icon: ImageVector, shape: BadgeShape, tone: Tone, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.93f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "tilePress"
    )
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .width(104.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(MaterialTheme.shapes.large)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(
            Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShapedIcon(icon, shape, tone, size = 44.dp, iconSize = 22.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** A card for a message that needs attention, with an optional action. */
@Composable
private fun Notice(
    title: String,
    body: String,
    icon: ImageVector,
    tone: Tone,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = tone.container(),
        contentColor = tone.onContainer(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
                if (actionLabel != null && onAction != null) {
                    FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 10.dp)) { Text(actionLabel) }
                }
            }
        }
    }
}

/** A section title: a smaller shaped icon, a bold title and an optional count. */
@Composable
private fun SectionTitle(
    title: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    modifier: Modifier = Modifier,
    count: Int? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ShapedIcon(icon, shape, tone, size = 36.dp, iconSize = 20.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f, fill = false)
        )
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

@Composable
private fun EmptyBlock(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FlowStateIcon(icon)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** The extension's own logo when its repository published one, otherwise its first letter. */
@Composable
private fun SourceLogo(iconUrl: String?, name: String) {
    if (!iconUrl.isNullOrBlank()) {
        coil.compose.AsyncImage(
            model = iconUrl,
            contentDescription = null,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                name.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/**
 * One repository: its name and status, reload / remove, and (opened) the extensions it offers
 * with an Install button each. Long lists show a preview first.
 */
@Composable
private fun RepoCard(
    url: String,
    state: String?,
    plugins: List<ExtensionManager.RepoPlugin>,
    totalPlugins: Int,
    expanded: Boolean,
    showAll: Boolean,
    installing: Set<String>,
    onToggle: () -> Unit,
    onShowAll: () -> Unit,
    onReload: () -> Unit,
    onRemove: () -> Unit,
    onInstall: (ExtensionManager.RepoPlugin) -> Unit,
    modifier: Modifier = Modifier
) {
    val arrow by animateFloatAsState(
        if (expanded) 180f else 0f,
        spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "repoArrow"
    )
    val host = remember(url) { runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("raw.") ?: url }
    val failed = state?.startsWith("Failed") == true
    val loading = state == "Loading…"

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = totalPlugins > 0, onClick = onToggle)
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShapedIcon(
                    if (failed) Icons.Filled.Warning else Icons.Filled.Cloud,
                    BadgeShape.Cookie9,
                    if (failed) Tone.Error else Tone.Primary,
                    size = 44.dp,
                    iconSize = 22.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(host, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        state ?: url,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onReload) { Icon(Icons.Filled.Refresh, contentDescription = "Reload repository") }
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Remove repository") }
                if (totalPlugins > 0) {
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        modifier = Modifier.padding(end = 12.dp).rotate(arrow)
                    )
                }
            }
            if (loading) WavyProgress(null, Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))

            AnimatedVisibility(
                visible = expanded && totalPlugins > 0,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val shown = if (showAll) plugins else plugins.take(PLUGIN_PREVIEW)
                    shown.forEachIndexed { i, plugin ->
                        Surface(
                            shape = segmentShape(i, shown.size + if (plugins.size > shown.size) 1 else 0, outer = 20.dp, inner = 6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PluginRow(plugin, plugin.url in installing) { onInstall(plugin) }
                        }
                    }
                    if (plugins.size > shown.size) {
                        Surface(
                            shape = segmentShape(shown.size, shown.size + 1, outer = 20.dp, inner = 6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onShowAll)
                        ) {
                            Text(
                                "Show all ${plugins.size} extensions",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp)
                            )
                        }
                    }
                    if (plugins.isEmpty()) {
                        Text(
                            "No extension matches your search.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginRow(plugin: ExtensionManager.RepoPlugin, busy: Boolean, onInstall: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SourceLogo(plugin.iconUrl, plugin.name)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(plugin.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append("v${plugin.version}")
                    if (plugin.authors.isNotEmpty()) append("  •  ${plugin.authors.joinToString(", ")}")
                    if (plugin.language != null) append("  •  ${plugin.language}")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(enabled = !busy, onClick = onInstall) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Install")
        }
    }
}
