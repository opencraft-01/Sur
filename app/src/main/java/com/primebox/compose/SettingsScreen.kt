@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BugReport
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
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** Shape + tone of the category being built, so each row's icon badge matches its category title. */
private data class CategoryStyle(val shape: BadgeShape, val tone: Tone)

private val LocalCategoryStyle = androidx.compose.runtime.compositionLocalOf { CategoryStyle(BadgeShape.Cookie9, Tone.Primary) }

/** A row's leading icon: a small Material 3 shape in the category's colour. */
@Composable
private fun RowBadge(icon: ImageVector, tone: Tone? = null) {
    val style = LocalCategoryStyle.current
    ShapedIcon(icon, style.shape, tone ?: style.tone, size = 40.dp, iconSize = 22.dp)
}

@Composable
fun SettingsScreen(
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    onShowUpdate: (Updater.Info) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenLog: () -> Unit,
    onBack: () -> Unit
) {
    // Settings keeps the compact type scale from 6.1.0 so the whole list fits; the category
    // titles and the top card set their own larger sizes explicitly.
    val base = MaterialTheme.typography
    val compact = base.copy(
        titleLarge = base.titleLarge.copy(fontSize = 13.sp, lineHeight = 17.sp),
        titleMedium = base.titleMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
        bodySmall = base.bodySmall.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
        labelLarge = base.labelLarge.copy(fontSize = 9.5.sp, letterSpacing = 0.7.sp),
        labelMedium = base.labelMedium.copy(fontSize = 9.sp),
        labelSmall = base.labelSmall.copy(fontSize = 8.5.sp)
    )
    MaterialTheme(colorScheme = settingsScheme(MaterialTheme.colorScheme), typography = compact, shapes = MaterialTheme.shapes) {
        SettingsScreenContent(
            themeMode, onThemeChange, dynamicColor, onDynamicColorChange,
            onShowUpdate, onOpenExtensions, onOpenLog, onBack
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
    val glassState = rememberGlassState()
    val revision by ExtensionManager.revision.collectAsStateWithLifecycle()

    // 0 = main list, 1 = Appearance page, 2 = Data & storage page
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    androidx.activity.compose.BackHandler(enabled = page != 0) { page = 0 }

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
                    title = {
                        androidx.compose.animation.AnimatedContent(
                            targetState = page,
                            label = "settingsTitle",
                            transitionSpec = {
                                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, 80)) +
                                    androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(320)) { it / 3 }) togetherWith
                                    (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                                        androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(240)) { -it / 3 })
                            }
                        ) { pg ->
                            Text(
                                when (pg) { 1 -> "Appearance"; 2 -> "Data & storage"; else -> "Settings" },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { if (page != 0) page = 0 else onBack() }) {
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
        // sub-pages glide in like a shared axis: the new page eases in from the side with a soft scale,
        // the old one drifts away and fades, all on one long, calm curve
        androidx.compose.animation.AnimatedContent(
            targetState = page,
            label = "settingsPage",
            transitionSpec = {
                val forward = targetState > initialState
                val ease = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, 0, ease)) +
                    androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(520, 0, ease)) { w -> if (forward) w / 5 else -w / 6 } +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(520, 0, ease), initialScale = 0.94f)) togetherWith
                    (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160, 70, ease)) +
                        androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(420, 0, ease)) { w -> if (forward) -w / 7 else w / 5 } +
                        androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(420, 0, ease), targetScale = 0.97f))
            }
        ) { pageIndex ->
        val pageScroll = rememberScrollState()
GlassPage(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .glassSource(glassState)
                .verticalScroll(pageScroll)
                .padding(
                    top = inner.calculateTopPadding() + 4.dp,
                    bottom = inner.calculateBottomPadding() + 24.dp + LocalBarInset.current,
                    start = 16.dp,
                    end = 16.dp
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // a normal user never sees how many extensions are installed
            if (pageIndex == 0) HeroCard(
                if (Store.isAdmin) extensionCount else 0,
                if (Store.isAdmin) providers.size else 0,
                themeMode,
                Modifier.riseIn(0),
                showSources = Store.isAdmin
            )

            if (pageIndex == 0) Row(Modifier.fillMaxWidth().riseIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickTile(
                    label = "Theme",
                    value = when (themeMode) { 1 -> "Light"; 2 -> "Dark"; else -> "System" },
                    icon = when (themeMode) {
                        1 -> Icons.Filled.LightMode
                        2 -> Icons.Filled.DarkMode
                        else -> Icons.Filled.SettingsBrightness
                    },
                    shape = BadgeShape.Sunny, tone = Tone.Primary, active = themeMode != 0,
                    modifier = Modifier.weight(1f)
                ) { onThemeChange((themeMode + 1) % 3) }
                if (Store.isAdmin) {
                    QuickTile(
                        label = "Sources", value = "$extensionCount installed", icon = Icons.Filled.Extension,
                        shape = BadgeShape.Cookie9, tone = Tone.Tertiary, active = false,
                        modifier = Modifier.weight(1f), onClick = onOpenExtensions
                    )
                }
                QuickTile(
                    label = "Glass",
                    value = when (GlassPrefs.mode) { GlassMode.Off -> "Off"; GlassMode.Frosted -> "Frosted"; else -> "Liquid" },
                    icon = Icons.Filled.BlurOn,
                    shape = BadgeShape.Clover4, tone = Tone.Secondary, active = GlassPrefs.mode != GlassMode.Off,
                    modifier = Modifier.weight(1f)
                ) {
                    GlassPrefs.set(
                        when (GlassPrefs.mode) {
                            GlassMode.Off -> GlassMode.Frosted
                            GlassMode.Frosted -> GlassMode.Liquid
                            else -> GlassMode.Off
                        }
                    )
                }
            }

            if (pageIndex == 0) SectionLabel("Personalise", Modifier.riseIn(2))
            // --------------------------------------------------------------- Appearance
            if (pageIndex == 0) CategoryLink(
                "Appearance", "Theme, colours, navigation bar and glass", Icons.Filled.Palette,
                BadgeShape.Clover4, Tone.Tertiary, 2
            ) { page = 1 }
            if (pageIndex == 1) Category("Appearance", Icons.Filled.Palette, BadgeShape.Clover4, Tone.Tertiary, 2) {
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
                    val activity = LocalContext.current as? android.app.Activity
                    SwitchRow(
                        title = "Ultra high refresh rate",
                        supporting = "Runs the whole app at 120 Hz. Phones without 120 Hz use their highest refresh rate.",
                        icon = Icons.Filled.Speed,
                        checked = RefreshPrefs.enabled,
                        onChange = { RefreshPrefs.set(activity, it) }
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
            if (pageIndex == 0) CategoryLink(
                "Data & storage", "Adult mode, data saver, caches and history", Icons.Filled.Storage,
                BadgeShape.Cookie6, Tone.Secondary, 3
            ) { page = 2 }
            if (pageIndex == 2) Category("Data & storage", Icons.Filled.Storage, BadgeShape.Cookie6, Tone.Secondary, 3) {
                row {
                    var adult by remember { mutableStateOf(Store.adultMode) }
                    SwitchRow(
                        title = "Adult mode",
                        supporting = "Off hides titles marked as adult content on Home and in search",
                        icon = Icons.Filled.Shield,
                        checked = adult,
                        onChange = {
                            adult = it
                            Store.adultMode = it
                        }
                    )
                }
                row {
                    SwitchRow(
                        title = "Data saver",
                        supporting = "On mobile data: smaller posters, no background updates, no source prefetching",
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
            if (pageIndex == 0) SectionLabel("App", Modifier.riseIn(4))
            if (pageIndex == 0) Category("Updates", Icons.Filled.SystemUpdate, BadgeShape.Sunny, Tone.Primary, 4) {
                row {
                    ListItem(
                        headlineContent = { Text("Check for updates") },
                        supportingContent = { Text("Installed: ${Updater.currentName()} (build ${Updater.currentCode()})") },
                        leadingContent = { RowBadge(Icons.Filled.SystemUpdate) },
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

            // ---------------------------------------------------------------- Developer
            if (page == 0 && Store.isAdmin) Category("Developer", Icons.Filled.BugReport, BadgeShape.Pentagon, Tone.Secondary, 5) {
                row {
                    ListItem(
                        headlineContent = { Text("Developer log") },
                        supportingContent = { Text("Live log of providers, sources, downloads and crashes") },
                        leadingContent = { RowBadge(Icons.Filled.BugReport) },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow),
                        modifier = Modifier.clickable(onClick = onOpenLog)
                    )
                }
            }

            // -------------------------------------------------------------------- About
            if (pageIndex == 0) Category("About", Icons.Filled.Info, BadgeShape.Flower, Tone.Tertiary, 6) {
                row {
                    ListItem(
                        headlineContent = { Text("PrimeBox ${BuildConfig.VERSION_NAME}") },
                        supportingContent = { Text("Build ${BuildConfig.VERSION_CODE}") },
                        leadingContent = { RowBadge(Icons.Filled.Verified) },
                        colors = ListItemDefaults.colors(containerColor = TransparentRow)
                    )
                }
            }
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

/** App summary: a big cookie mark over soft decorative shapes, name, version and three counters. */
@Composable
private fun HeroCard(
    extensions: Int,
    sources: Int,
    themeMode: Int,
    modifier: Modifier = Modifier,
    showSources: Boolean = true
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(Modifier.clip(MaterialTheme.shapes.extraLarge)) {
            // decorative M3 shapes, tonal and quiet
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 46.dp, y = (-46).dp)
                    .size(170.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), MaterialShapes.Cookie12Sided.toShape())
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-70).dp, y = 70.dp)
                    .size(54.dp)
                    .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f), MaterialShapes.Clover4Leaf.toShape())
            )
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // the app logo itself, no background plate
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(com.primebox.R.drawable.prime_logo),
                        contentDescription = "PrimeBox",
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "PrimeBox",
                            style = MaterialTheme.typography.headlineMedium,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Version ${BuildConfig.VERSION_NAME}  \u2022  build ${BuildConfig.VERSION_CODE}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (Store.isAdmin) {
                        HeroStat("$extensions", "Extensions", Icons.Filled.Extension, BadgeShape.Cookie6, Tone.Secondary, 0, Modifier.weight(1f))
                    }
                    if (showSources) {
                        HeroStat("$sources", "Sources", Icons.Filled.Layers, BadgeShape.Clover4, Tone.Tertiary, 1, Modifier.weight(1f))
                    }
                    HeroStat(
                        when (themeMode) { 1 -> "Light"; 2 -> "Dark"; else -> "Auto" }, "Theme",
                        Icons.Filled.Palette, BadgeShape.Sunny, Tone.Primary, 2, Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStat(
    value: String,
    label: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    position: Int,
    modifier: Modifier = Modifier
) {
    val big = 22.dp
    val small = 6.dp
    val cornerShape = when (position) {
        0 -> RoundedCornerShape(big, small, small, big)
        2 -> RoundedCornerShape(small, big, big, small)
        else -> RoundedCornerShape(small)
    }
    Column(
        modifier
            .clip(cornerShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ShapedIcon(icon, shape, tone, size = 34.dp, iconSize = 18.dp, index = position + 2)
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A quick setting: a shaped icon, its name and its current value. An active tile fills with the
 * secondary container. It squeezes on a spring while pressed.
 */
@Composable
private fun QuickTile(
    label: String,
    value: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "quickPress")
    val container by androidx.compose.animation.animateColorAsState(
        if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "quickContainer"
    )
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp)) {
            ShapedIcon(icon, shape, tone, size = 46.dp, iconSize = 24.dp)
            Spacer(Modifier.height(22.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

/** A category on the main list: tapping it opens that category's own page. */
@Composable
private fun CategoryLink(
    title: String,
    summary: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    index: Int,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().riseIn(index).padding(top = 6.dp)
    ) {
        Row(Modifier.padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CategoryHeader(
                    title, icon, shape, tone,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                    index = index, titleSize = 24.sp
                )
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 82.dp, end = 8.dp, bottom = 18.dp).offset(y = (-8).dp)
                )
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * One settings category as a single card: the big bold title with its shaped icon on top, then that
 * category's settings under it, separated by thin inset dividers.
 */
@Composable
private fun Category(
    title: String,
    icon: ImageVector,
    shape: BadgeShape,
    tone: Tone,
    index: Int,
    build: SegmentScope.() -> Unit
) {
    val rows = SegmentScope().apply(build).rows
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().riseIn(index).padding(top = 6.dp)
    ) {
        Column(Modifier.padding(bottom = 8.dp).animateContentSize(spring(dampingRatio = 0.85f, stiffness = 500f))) {
            CategoryHeader(
                title, icon, shape, tone,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                index = index, titleSize = 24.sp
            )
            androidx.compose.runtime.CompositionLocalProvider(LocalCategoryStyle provides CategoryStyle(shape, tone)) {
                rows.forEachIndexed { i, row ->
                    if (i > 0) {
                        HorizontalDivider(
                            Modifier.padding(start = 70.dp, end = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    }
                    row()
                }
            }
        }
    }
}

/**
 * The settings page uses a deeper, slightly blue-violet dark palette (near-black page, raised cards).
 * Light mode is left alone. The blend follows the theme switch, so it cross-fades with the rest.
 */
@Composable
private fun settingsScheme(base: androidx.compose.material3.ColorScheme): androidx.compose.material3.ColorScheme {
    val dark = base.background.luminance() < 0.5f
    val t by animateFloatAsState(
        if (dark) 1f else 0f,
        androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "settingsDark"
    )
    fun mix(from: Color, to: Long) = androidx.compose.ui.graphics.lerp(from, Color(to), t)
    return base.copy(
        background = mix(base.background, 0xFF15151D),
        surface = mix(base.surface, 0xFF15151D),
        surfaceContainerLowest = mix(base.surfaceContainerLowest, 0xFF101016),
        surfaceContainerLow = mix(base.surfaceContainerLow, 0xFF1A1A22),
        surfaceContainer = mix(base.surfaceContainer, 0xFF1F1F29),
        surfaceContainerHigh = mix(base.surfaceContainerHigh, 0xFF282833),
        surfaceContainerHighest = mix(base.surfaceContainerHighest, 0xFF32323F)
    )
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
        leadingContent = { RowBadge(icon) },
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
        leadingContent = { RowBadge(icon) },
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
            RowBadge(icon)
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

/** A quiet label that groups the cards under it. */
@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 20.dp, top = 18.dp, bottom = 2.dp)
    )
}
