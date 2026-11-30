@file:OptIn(ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Extension
import androidx.compose.foundation.layout.Box
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Verified
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import com.primebox.BuildConfig
import com.primebox.data.HomeCache
import com.primebox.data.Store
import com.primebox.data.Updater
import com.primebox.ext.Providers
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    onShowUpdate: (Updater.Info) -> Unit,
    onOpenLog: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenLog: () -> Unit,
    onBack: () -> Unit
) {
    // Settings deliberately uses a compact type scale so the whole list fits
    val base = MaterialTheme.typography
    val compact = base.copy(
        displayMedium = base.displayMedium.copy(fontSize = 19.sp, lineHeight = 24.sp),
        headlineMedium = base.headlineMedium.copy(fontSize = 16.sp, lineHeight = 21.sp),
        headlineSmall = base.headlineSmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
        titleLarge = base.titleLarge.copy(fontSize = 13.sp, lineHeight = 17.sp),
        titleMedium = base.titleMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
        bodySmall = base.bodySmall.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
        labelLarge = base.labelLarge.copy(fontSize = 9.5.sp, letterSpacing = 0.7.sp),
        labelMedium = base.labelMedium.copy(fontSize = 9.sp),
        labelSmall = base.labelSmall.copy(fontSize = 8.5.sp)
    )
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = compact,
        shapes = MaterialTheme.shapes
    ) {
        SettingsScreenContent(
            themeMode = themeMode,
            onThemeChange = onThemeChange,
            dynamicColor = dynamicColor,
            onDynamicColorChange = onDynamicColorChange,
            onShowUpdate = onShowUpdate,
            onOpenExtensions = onOpenExtensions,
            onOpenLog = onOpenLog,
            onBack = onBack
        )
    }
}

@Composable
private fun SettingsScreenContent(
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    onShowUpdate: (Updater.Info) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenLog: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var checking by remember { mutableStateOf(false) }
    var providersRefresh by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var dataSaver by remember { mutableStateOf(Store.dataSaver) }
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    val glassState = rememberGlassState()

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Box(Modifier.glassBar(glassState)) {
                LargeTopAppBar(
                    title = { Text("Settings") },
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
        LazyColumn(
            Modifier.fillMaxSize().glassSource(glassState),
            contentPadding = PaddingValues(
                top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding() + 16.dp + LocalBarInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                val heroGlass = rememberGlassState()
                val heroTouch = rememberGlassTouch()
                FlowPopIn(0) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .liquidTouch(heroTouch, pressedScale = 1.03f)
                            .glassSurface(
                                state = heroGlass,
                                shape = RoundedCornerShape(28.dp),
                                fallback = MaterialTheme.colorScheme.surfaceContainer,
                                tint = MaterialTheme.colorScheme.surface,
                                rim = MaterialTheme.colorScheme.outlineVariant
                            )
                            .clip(RoundedCornerShape(28.dp))
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), flowArtistShape()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "PrimeBox",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Version ${BuildConfig.VERSION_NAME}  •  build ${BuildConfig.VERSION_CODE}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item { Header("Sources", Icons.Filled.Source) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("Sources") },
                        supportingContent = { Text("Add repositories and install or remove extensions") },
                        leadingContent = { Icon(Icons.Filled.Extension, contentDescription = null) },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                        colors = transparent,
                        modifier = Modifier.clickable(onClick = onOpenExtensions)
                    )
                }
            }

            item { Header("Providers", Icons.Filled.Source) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("Default — all providers together") },
                        supportingContent = { Text("Home, search and details use every installed extension") },
                        leadingContent = {
                            androidx.compose.material3.RadioButton(
                                selected = Store.providerMode == "all",
                                onClick = { Providers.setMode("all"); providersRefresh++ }
                            )
                        },
                        colors = transparent,
                        modifier = Modifier.clickable { Providers.setMode("all"); providersRefresh++ }
                    )
                    val providerList = remember(providersRefresh) { Providers.all() }
                    providerList.forEach { api ->
                        ListItem(
                            headlineContent = { Text(api.name) },
                            supportingContent = { Text("Only this extension") },
                            leadingContent = {
                                androidx.compose.material3.RadioButton(
                                    selected = Store.providerMode == api.name,
                                    onClick = { Providers.setMode(api.name); providersRefresh++ }
                                )
                            },
                            colors = transparent,
                            modifier = Modifier.clickable { Providers.setMode(api.name); providersRefresh++ }
                        )
                    }
                }
            }

            item { Header("Appearance", Icons.Filled.Palette) }
            item {
                SettingsGroup {
                    val options = listOf("System" to 0, "Light" to 1, "Dark" to 2)
                    FlowConnectedToggleGroup(
                        options = options.map { (label, value) -> FlowToggleOption(value, label) },
                        selected = themeMode,
                        onSelected = onThemeChange,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                    Text(
                        "Navigation bar",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    )
                    FlowConnectedToggleGroup(
                        options = listOf(
                            FlowToggleOption(NavStyle.Docked, "Docked"),
                            FlowToggleOption(NavStyle.Floating, "Floating"),
                            FlowToggleOption(NavStyle.Liquid, "Liquid")
                        ),
                        selected = NavPrefs.style,
                        onSelected = { NavPrefs.set(it) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    Text(
                        "Glass",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                    FlowConnectedToggleGroup(
                        options = listOf(
                            FlowToggleOption(GlassMode.Off, "Glass off"),
                            FlowToggleOption(GlassMode.Frosted, "Frosted"),
                            FlowToggleOption(GlassMode.Liquid, "Liquid glass")
                        ),
                        selected = GlassPrefs.mode,
                        onSelected = { GlassPrefs.set(it) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    Text(
                        when {
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "Glass needs Android 12 or newer. This device shows a soft solid surface instead."
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> "Frosted blur is active. The liquid lens refraction needs Android 13 or newer."
                            else -> "Real backdrop blur on the dock and image overlays; sheets blur the screen behind them."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ListItem(
                            headlineContent = { Text("Dynamic colour") },
                            supportingContent = { Text("Match the colours of your wallpaper (Material You)") },
                            trailingContent = { Switch(checked = dynamicColor, onCheckedChange = onDynamicColorChange) },
                            colors = transparent,
                            modifier = Modifier.clickable { onDynamicColorChange(!dynamicColor) }
                        )
                    }
                }
            }

            item { Header("Data", Icons.Filled.Storage) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("Data saver") },
                        supportingContent = { Text("Skip update checks and prefetching on mobile data") },
                        trailingContent = {
                            Switch(checked = dataSaver, onCheckedChange = { dataSaver = it; Store.dataSaver = it })
                        },
                        colors = transparent,
                        modifier = Modifier.clickable { dataSaver = !dataSaver; Store.dataSaver = dataSaver }
                    )
                    ListItem(
                        headlineContent = { Text("Clear image cache") },
                        leadingContent = { Icon(Icons.Filled.Image, contentDescription = null) },
                        colors = transparent,
                        modifier = Modifier.clickable {
                            // posters are loaded by Coil — that is the cache to clear
                            val loader = Coil.imageLoader(context)
                            loader.memoryCache?.clear()
                            loader.diskCache?.clear()
                            say("Image cache cleared")
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Clear cached home") },
                        leadingContent = { Icon(Icons.Filled.CleaningServices, contentDescription = null) },
                        colors = transparent,
                        modifier = Modifier.clickable {
                            HomeCache.clear(context)
                            say("Home cache cleared")
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Clear history") },
                        supportingContent = { Text("Watch history and recent searches") },
                        leadingContent = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
                        colors = transparent,
                        modifier = Modifier.clickable {
                            Store.clearHistory()
                            Store.clearRecentSearches()
                            say("History cleared")
                        }
                    )
                }
            }

            item { Header("Updates", Icons.Filled.CloudDownload) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("Check for updates") },
                        supportingContent = { Text("Installed: ${Updater.currentName()} (build ${Updater.currentCode()})") },
                        leadingContent = { Icon(Icons.Filled.SystemUpdate, contentDescription = null) },
                        trailingContent = {
                            if (checking) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        },
                        colors = transparent,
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

            item { Header("Developer", Icons.Filled.BugReport) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("Developer log") },
                        supportingContent = { Text("Live log of providers, sources, downloads and crashes") },
                        leadingContent = { Icon(Icons.Filled.BugReport, contentDescription = null) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        colors = transparent,
                        modifier = Modifier.clickable { onOpenLog() }
                    )
                }
            }

            item { Header("About", Icons.Filled.Verified) }
            item {
                SettingsGroup {
                    ListItem(
                        headlineContent = { Text("PrimeBox ${BuildConfig.VERSION_NAME}") },
                        supportingContent = {
                            Text("Extension-driven media centre. Extensions are third-party code — install only repositories you trust.")
                        },
                        leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
                        colors = transparent
                    )
                }
            }
        }
    }
}

/** Glass card that groups related settings rows, with a liquid press and a pop-in. */
@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    val glass = rememberGlassState()
    val touch = rememberGlassTouch()
    val shape = RoundedCornerShape(28.dp)
    FlowPopIn(0) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .liquidTouch(touch, pressedScale = 1.015f)
                .glassSurface(
                    state = glass,
                    shape = shape,
                    fallback = MaterialTheme.colorScheme.surfaceContainer,
                    tint = MaterialTheme.colorScheme.surface,
                    rim = MaterialTheme.colorScheme.outlineVariant
                )
                .clip(shape)
                .padding(vertical = 6.dp)
        ) { content() }
    }
}

@Composable
private fun Header(text: String, icon: ImageVector? = null) {
    Row(
        Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(22.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), flowActionShape()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
