@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import com.primebox.BuildConfig
import com.primebox.data.HomeCache
import com.primebox.data.Store
import com.primebox.data.Updater
import com.primebox.ext.ExtensionManager
import com.primebox.ext.Languages
import com.primebox.ext.Providers
import kotlinx.coroutines.launch

private val TransparentRow = Color.Transparent

@Composable
fun SettingsScreen(
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    onShowUpdate: (Updater.Info) -> Unit,
    onOpenExtensions: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val glassState = rememberGlassState()
    val revision by ExtensionManager.revision.collectAsStateWithLifecycle()

    var checking by remember { mutableStateOf(false) }
    var dataSaver by remember { mutableStateOf(Store.dataSaver) }
    var providerMode by remember { mutableStateOf(Store.providerMode) }
    var pickerOpen by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }

    val providers = remember(revision) { Providers.all() }
    val extensionCount = remember(revision) { ExtensionManager.loaded().size }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Box(Modifier.glassBar(glassState)) {
                LargeTopAppBar(
                    title = { Text("Settings", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = glassBarColors(),
                    scrollBehavior = scrollBehavior
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .glassSource(glassState)
                .verticalScroll(rememberScrollState())
                .padding(
                    top = inner.calculateTopPadding() + 4.dp,
                    bottom = inner.calculateBottomPadding() + 24.dp + LocalBarInset.current,
                    start = 16.dp,
                    end = 16.dp
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppCard(Modifier.riseIn(0))

            // ------------------------------------------------------------------ Sources
            Category("Sources", Icons.Filled.Extension, BadgeShape.Cookie9, Tone.Primary, 1) {
                row {
                    ListItem(
                        headlineContent = { Text("Manage extensions") },
                        supportingContent = {
                            Text("$extensionCount installed  •  ${providers.size} sources. Add repositories, install or remove.")
                        },
                        leadingContent = { Icon(Icons.Filled.Extension, contentDescription = null) },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow),
                        modifier = Modifier.clickable(onClick = onOpenExtensions)
                    )
                }
                row {
                    Column {
                        val arrow by animateFloatAsState(
                            if (pickerOpen) 180f else 0f,
                            spring(dampingRatio = 0.7f, stiffness = 400f),
                            label = "pickerArrow"
                        )
                        ListItem(
                            headlineContent = { Text("Content source") },
                            supportingContent = {
                                Text(if (providerMode == "all") "All sources together" else providerMode)
                            },
                            leadingContent = { Icon(Icons.Filled.Layers, contentDescription = null) },
                            trailingContent = {
                                Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.rotate(arrow))
                            },
                            colors = ListItemDefaults.colors(containerColor = TransparentRow),
                            modifier = Modifier.clickable { pickerOpen = !pickerOpen }
                        )
                        AnimatedVisibility(
                            visible = pickerOpen,
                            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                SourceChoice(
                                    title = "All sources together",
                                    subtitle = "Home, search and details use every installed extension",
                                    selected = providerMode == "all",
                                    leading = {
                                        Icon(Icons.Filled.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                ) {
                                    Providers.setMode("all")
                                    providerMode = "all"
                                }
                                providers.forEach { api ->
                                    val icon = remember(api) { ExtensionManager.iconFor(api) }
                                    SourceChoice(
                                        title = api.name,
                                        subtitle = "Only this extension  •  ${Languages.chip(api.lang)}",
                                        selected = providerMode == api.name,
                                        leading = {
                                            if (!icon.isNullOrBlank()) {
                                                coil.compose.AsyncImage(
                                                    model = icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                                                )
                                            } else {
                                                Text(
                                                    api.name.take(1).uppercase(),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    ) {
                                        Providers.setMode(api.name)
                                        providerMode = api.name
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }

            // --------------------------------------------------------------- Appearance
            Category("Appearance", Icons.Filled.Palette, BadgeShape.Clover4, Tone.Tertiary, 2) {
                row {
                    ChoiceRow(
                        title = "Theme",
                        supporting = "Switch between light and dark, or follow the system",
                        icon = Icons.Filled.SettingsBrightness,
                        options = listOf(
                            FlowToggleOption(0, "System", Icons.Filled.SettingsBrightness),
                            FlowToggleOption(1, "Light", Icons.Filled.LightMode),
                            FlowToggleOption(2, "Dark", Icons.Filled.DarkMode)
                        ),
                        selected = themeMode,
                        onSelected = onThemeChange
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    row {
                        SwitchRow(
                            title = "Dynamic colour",
                            supporting = "Match the colours of your wallpaper (Material You)",
                            icon = Icons.Filled.ColorLens,
                            checked = dynamicColor,
                            onChange = onDynamicColorChange
                        )
                    }
                }
                row {
                    ChoiceRow(
                        title = "Navigation bar",
                        supporting = "Docked is a thin bar, floating is a pill, liquid adds a quick menu",
                        icon = Icons.Filled.LinearScale,
                        options = listOf(
                            FlowToggleOption(NavStyle.Docked, "Docked"),
                            FlowToggleOption(NavStyle.Floating, "Floating"),
                            FlowToggleOption(NavStyle.Liquid, "Liquid")
                        ),
                        selected = NavPrefs.style,
                        onSelected = { NavPrefs.set(it) }
                    )
                }
                row {
                    ChoiceRow(
                        title = "Glass effect",
                        supporting = when {
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
                                "Needs Android 12 or newer. This device shows a soft solid surface instead."
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
                                "Frosted blur is active. Liquid refraction needs Android 13 or newer."
                            else -> "Real backdrop blur on bars and image overlays; sheets blur the screen behind them."
                        },
                        icon = Icons.Filled.BlurOn,
                        options = listOf(
                            FlowToggleOption(GlassMode.Off, "Off"),
                            FlowToggleOption(GlassMode.Frosted, "Frosted"),
                            FlowToggleOption(GlassMode.Liquid, "Liquid")
                        ),
                        selected = GlassPrefs.mode,
                        onSelected = { GlassPrefs.set(it) }
                    )
                }
            }

            // ------------------------------------------------------------ Data & storage
            Category("Data & storage", Icons.Filled.Storage, BadgeShape.Cookie6, Tone.Secondary, 3) {
                row {
                    SwitchRow(
                        title = "Data saver",
                        supporting = "Skip update checks and prefetching on mobile data",
                        icon = Icons.Filled.Speed,
                        checked = dataSaver,
                        onChange = {
                            dataSaver = it
                            Store.dataSaver = it
                        }
                    )
                }
                row {
                    ActionRow(
                        title = "Clear image cache",
                        supporting = "Posters and artwork are downloaded again when needed",
                        icon = Icons.Filled.Image
                    ) {
                        // posters are loaded by Coil, that is the cache to clear
                        val loader = Coil.imageLoader(context)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                        say("Image cache cleared")
                    }
                }
                row {
                    ActionRow(
                        title = "Clear cached home",
                        supporting = "The home screen reloads from your sources",
                        icon = Icons.Filled.CleaningServices
                    ) {
                        HomeCache.clear(context)
                        say("Home cache cleared")
                    }
                }
                row {
                    ActionRow(
                        title = "Clear history",
                        supporting = "Watch history and recent searches",
                        icon = Icons.Filled.DeleteSweep
                    ) { confirmHistory = true }
                }
            }

            // ------------------------------------------------------------------ Updates
            Category("Updates", Icons.Filled.SystemUpdate, BadgeShape.Sunny, Tone.Primary, 4) {
                row {
                    ListItem(
                        headlineContent = { Text("Check for updates") },
                        supportingContent = { Text("Installed: ${Updater.currentName()} (build ${Updater.currentCode()})") },
                        leadingContent = { Icon(Icons.Filled.SystemUpdate, contentDescription = null) },
                        trailingContent = {
                            if (checking) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Filled.ChevronRight, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow),
                        modifier = Modifier.clickable(enabled = !checking) {
                            scope.launch {
                                checking = true
                                val info = Updater.check()
                                checking = false
                                when {
                                    info == null -> say("No release found")
                                    info.versionCode <= Updater.currentCode() -> say("You're up to date")
                                    else -> onShowUpdate(info)
                                }
                            }
                        }
                    )
                }
            }

            // -------------------------------------------------------------------- About
            Category("About", Icons.Filled.Info, BadgeShape.Flower, Tone.Tertiary, 5) {
                row {
                    ListItem(
                        headlineContent = { Text("PrimeBox ${BuildConfig.VERSION_NAME}") },
                        supportingContent = { Text("Build ${BuildConfig.VERSION_CODE}") },
                        leadingContent = { Icon(Icons.Filled.Verified, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow)
                    )
                }
                row {
                    ListItem(
                        headlineContent = { Text("Client only") },
                        supportingContent = {
                            Text("PrimeBox ships with no content and no providers. Everything comes from the extensions you add.")
                        },
                        leadingContent = { Icon(Icons.Filled.Extension, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow)
                    )
                }
                row {
                    ListItem(
                        headlineContent = { Text("Extensions are third-party code") },
                        supportingContent = { Text("Install only repositories you trust.") },
                        leadingContent = {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow)
                    )
                }
            }
        }
    }

    if (confirmHistory) {
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { confirmHistory = false },
            icon = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
            title = { GlassWindowBlur(); Text("Clear history?") },
            text = { Text("Your watch history and recent searches will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    Store.clearHistory()
                    Store.clearRecentSearches()
                    confirmHistory = false
                    say("History cleared")
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmHistory = false }) { Text("Cancel") } }
        )
    }
}

// ---------------------------------------------------------------------------- pieces

/** App summary at the top: the app mark on a cookie, name and version. */
@Composable
private fun AppCard(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie12Sided.toShape()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("PrimeBox", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Version ${BuildConfig.VERSION_NAME}  •  build ${BuildConfig.VERSION_CODE}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** One settings category: a big bold title with its shaped icon, then that category's settings. */
@Composable
private fun Category(
    title: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    index: Int,
    build: SegmentScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth().riseIn(index).padding(top = 12.dp)) {
        CategoryHeader(title, icon, shape, tone, index = index)
        SegmentedGroup(build = build)
    }
}

@Composable
private fun SwitchRow(
    title: String,
    supporting: String,
    icon: ImageVector,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(supporting) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                thumbContent = if (checked) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null
            )
        },
        colors = ListItemDefaults.colors(containerColor = TransparentRow),
        modifier = Modifier.clickable(role = Role.Switch) { onChange(!checked) }
    )
}

@Composable
private fun ActionRow(title: String, supporting: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(supporting) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = TransparentRow),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

/** A setting with a few options, shown as a connected toggle group under its title. */
@Composable
private fun <T> ChoiceRow(
    title: String,
    supporting: String,
    icon: ImageVector,
    options: List<FlowToggleOption<T>>,
    selected: T,
    onSelected: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowConnectedToggleGroup(options = options, selected = selected, onSelected = onSelected)
    }
}

/** A radio row inside the content source picker. */
@Composable
private fun SourceChoice(
    title: String,
    subtitle: String,
    selected: Boolean,
    leading: @Composable () -> Unit,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle, maxLines = 2) },
        leadingContent = { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { leading() } },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = TransparentRow),
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    )
}
