@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import com.primebox.BuildConfig
import com.primebox.data.HomeCache
import com.primebox.data.Store
import com.primebox.data.Updater
import com.primebox.ext.ExtensionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ───────────────────────────────────────────────────────────────── Mochy Music's settings page, for a
// movie and series app: a big header with the mark and a search field, bubble categories, and pages of
// grouped cards whose rows open out into their own sub-options. Colours follow the app's true dark / true
// light; the geometry, springs and timings are Mochy's.

private enum class SPage(val title: String) {
    Main("Settings"), Appearance("Appearance"), Playback("Playback"), Downloads("Downloads"), Data("Data & storage"), About("About & updates")
}

private object SM {
    val CardCorner = 36.dp
    val SubPillCorner = 30.dp
    val BubbleCorner = 32.dp
    val SubPillInset = 6.dp
    val RowH = 28.dp
    val RowV = 28.dp
    const val ExpandMillis = 300
    const val PillMillis = 300
    const val FlashMillis = 450
}

private class SPal(dark: Boolean, val accent: Color) {
    val bubble = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    val subPill = if (dark) Color(0xFF282830) else Color(0xFFE6E6EC)
    val iconBg = if (dark) Color(0xFF333338) else Color(0xFFE0E0E6)
    val iconTint = if (dark) Color.White else Color(0xFF111114)
    val text = if (dark) Color.White else Color(0xFF111114)
    val muted = text.copy(alpha = 0.55f)
    val hairline = text.copy(alpha = 0.10f)
}

private class SRow(
    val key: String,
    val title: String,
    val desc: String? = null,
    val icon: ImageVector? = null,
    val toggle: Boolean? = null,
    val onToggle: ((Boolean) -> Unit)? = null,
    val value: String? = null,
    val loading: Boolean = false,
    val checked: Boolean? = null,          // a sub-option that is the current choice
    val subs: List<SRow> = emptyList(),
    val onClick: (() -> Unit)? = null
)

private class SSection(val title: String?, val rows: List<SRow>)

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
    val context = LocalContext.current
    GlassNotEligibleDialog()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // MaterialTheme may only be read in a composable scope, so capture the colour first
    val accent = MaterialTheme.colorScheme.primary
    val pal = remember(dark, accent) { SPal(dark, accent) }
    val revision by ExtensionManager.revision.collectAsStateWithLifecycle()
    val extensionCount = remember(revision) { ExtensionManager.loaded().size }

    var page by rememberSaveable { mutableStateOf(SPage.Main) }
    var query by rememberSaveable { mutableStateOf("") }
    var flash by remember { mutableStateOf<String?>(null) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var dataSaver by remember { mutableStateOf(Store.dataSaver) }
    var adult by remember { mutableStateOf(Store.adultMode) }
    var seekSec by remember { mutableIntStateOf(Store.seekSeconds) }
    var keepOn by remember { mutableStateOf(Store.keepScreenOn) }
    var resume by remember { mutableStateOf(Store.resumePlayback) }
    var heroAuto by remember { mutableStateOf(Store.heroAutoplay) }
    var wifiOnly by remember { mutableStateOf(Store.wifiOnlyDownloads) }
    var dlNotify by remember { mutableStateOf(Store.downloadNotifications) }
    var dlQuality by remember { mutableIntStateOf(Store.downloadQuality) }
    var speedDef by remember { mutableFloatStateOf(Store.defaultSpeed) }
    var glowOn by remember { mutableStateOf(Store.ambientGlow) }
    var hideMs by remember { mutableIntStateOf(Store.controlsHideMs) }
    var glowBlur by remember { mutableIntStateOf(Store.ambientBlur) }
    var pillA by remember { mutableFloatStateOf(Store.titlePillAlpha) }
    var haptics by remember { mutableStateOf(Store.playerHaptics) }
    var autoAdjust by remember { mutableStateOf(Store.autoAdjust) }
    var confirmHistory by remember { mutableStateOf(false) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }

    fun say(message: String) { scope.launch { snackbar.showSnackbar(message) } }

    val searching = query.isNotBlank()
    BackHandler(enabled = searching) { query = ""; focus.clearFocus() }
    BackHandler(enabled = !searching && page != SPage.Main) { page = SPage.Main }

    // ---- the whole page, as data -----------------------------------------------------------------------
    fun themeName(m: Int) = when (m) { 1 -> "Light"; 2 -> "Dark"; else -> "System" }
    val appearance = buildList {
        add(SSection(null, buildList {
            add(SRow("theme", "Theme", "Light, dark or follow the system", Icons.Filled.DarkMode, value = themeName(themeMode),
                subs = listOf(0, 1, 2).map { m ->
                    SRow("theme_$m", themeName(m), checked = themeMode == m, onClick = { onThemeChange(m) })
                }))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(SRow("dynamic", "Dynamic colour", "Match the colours of your wallpaper", Icons.Filled.ColorLens,
                    toggle = dynamicColor, onToggle = onDynamicColorChange))
            }
        }))
        add(SSection("Text", listOf(
            SRow("textsize", "Text size", "Makes every word in the app smaller or bigger", Icons.Filled.FormatSize,
                value = TextPrefs.name(TextPrefs.scale),
                subs = listOf(0.85f, 1f, 1.15f, 1.3f).map { s ->
                    SRow("textsize_$s", TextPrefs.name(s), checked = TextPrefs.name(TextPrefs.scale) == TextPrefs.name(s), onClick = { TextPrefs.set(s) })
                })
        )))
        add(SSection("Navigation & motion", listOf(
            SRow("nav", "Navigation bar", "Docked or floating", Icons.Filled.LinearScale,
                value = NavPrefs.style.name,
                subs = NavStyle.entries.map { s ->
                    SRow("nav_${s.name}", s.name, checked = NavPrefs.style == s, onClick = { NavPrefs.set(s) })
                }),
            SRow("refresh", "Ultra high refresh rate", "Whole app at 120 Hz, or your phone's highest rate", Icons.Filled.Speed,
                toggle = RefreshPrefs.enabled, onToggle = { RefreshPrefs.set(context as? android.app.Activity, it) }),
            SRow("heroauto", "Hero auto-play", "The big cards on Home change by themselves", Icons.Filled.Slideshow,
                toggle = heroAuto, onToggle = { heroAuto = it; Store.heroAutoplay = it })
        )))
        add(SSection("Glass", listOf(
            SRow("glass", "Glass effect",
                when {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "Needs Android 12 or newer"
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> "Frosted blur; liquid needs Android 13"
                    else -> "Real backdrop blur on bars, sheets and overlays"
                },
                Icons.Filled.BlurOn,
                value = GlassPrefs.mode.name,
                subs = GlassMode.entries.map { g ->
                    SRow("glass_${g.name}", g.name, checked = GlassPrefs.mode == g, onClick = {
                        if (g != GlassMode.Off && !GlassPrefs.supported) GlassNotice.show = true else GlassPrefs.set(g)
                    })
                }),
            SRow("smart", "Smart performance", "If the phone starts to lag, liquid glass drops to frosted automatically", Icons.Filled.Speed,
                toggle = AdaptivePerf.enabled, onToggle = { AdaptivePerf.set(it) })
        )))
    }
    fun qualityName(q: Int) = if (q <= 0) "Most episodes" else "${q}p"
    val playback = listOf(
        SSection("Controls", listOf(
            SRow("seek", "Skip step", "Double-tap the sides or use the skip buttons", Icons.Filled.FastForward,
                value = "$seekSec s",
                subs = listOf(5, 10, 15, 30).map { s ->
                    SRow("seek_$s", "$s seconds", checked = seekSec == s, onClick = { seekSec = s; Store.seekSeconds = s })
                }),
            SRow("hide", "Hide controls after", "How long the buttons stay once you stop touching", Icons.Filled.Speed,
                value = "${hideMs / 1000} s",
                subs = listOf(2000, 3500, 5000, 8000).map { ms ->
                    SRow("hide_$ms", "${ms / 1000.0} seconds".replace(".0 ", " "), checked = hideMs == ms, onClick = { hideMs = ms; Store.controlsHideMs = ms })
                }),
            SRow("haptic", "Haptic feedback", "A small tap on play, skip and seek", Icons.Filled.FastForward,
                toggle = haptics, onToggle = { haptics = it; Store.playerHaptics = it })
        )),
        SSection("Look", listOf(
            SRow("autoadjust", "Auto adjust", "Fill the frame when a film has black bars baked into the picture", Icons.Filled.BlurOn,
                toggle = autoAdjust, onToggle = { autoAdjust = it; Store.autoAdjust = it }),
            SRow("glowblur", "Glow softness", "How blurred the glow around the picture is", Icons.Filled.BlurOn,
                value = when { glowBlur <= 16 -> "Sharp"; glowBlur >= 40 -> "Dreamy"; else -> "Normal" },
                subs = listOf("Sharp" to 16, "Normal" to 28, "Dreamy" to 44).map { (n, v) ->
                    SRow("glowblur_$v", n, checked = glowBlur == v, onClick = { glowBlur = v; Store.ambientBlur = v })
                }),
            SRow("pill", "Title background", "How dark the highlight behind the title is", Icons.Filled.LightMode,
                value = when { pillA <= 0.2f -> "Light"; pillA >= 0.6f -> "Solid"; else -> "Normal" },
                subs = listOf("Light" to 0.2f, "Normal" to 0.4f, "Solid" to 0.65f).map { (n, v) ->
                    SRow("pill_$n", n, checked = pillA == v, onClick = { pillA = v; Store.titlePillAlpha = v })
                })
        )),
        SSection("Speed", listOf(
            SRow("speed", "Default speed", "How fast a film starts", Icons.Filled.Speed,
                value = if (speedDef == 1f) "Normal" else "${speedDef}x",
                subs = listOf(0.75f, 1f, 1.25f, 1.5f, 2f).map { s ->
                    SRow("speed_$s", if (s == 1f) "Normal" else "${s}x", checked = speedDef == s, onClick = { speedDef = s; Store.defaultSpeed = s })
                })
        )),
        SSection("While playing", listOf(
            SRow("glow", "Ambient glow", "A soft blurred copy of the picture around the player", Icons.Filled.BlurOn,
                toggle = glowOn, onToggle = { glowOn = it; Store.ambientGlow = it }),
            SRow("resume", "Resume where you left off", "Continue a title from the minute you stopped", Icons.Filled.History,
                toggle = resume, onToggle = { resume = it; Store.resumePlayback = it }),
            SRow("keepon", "Keep screen on", "The screen never dims in the middle of a film", Icons.Filled.LightMode,
                toggle = keepOn, onToggle = { keepOn = it; Store.keepScreenOn = it })
        ))
    )
    val downloads = listOf(
        SSection("Network", listOf(
            SRow("wifionly", "Wi-Fi only", "Downloads wait until you are off mobile data", Icons.Filled.Wifi,
                toggle = wifiOnly, onToggle = { wifiOnly = it; Store.wifiOnlyDownloads = it })
        )),
        SSection("Quality", listOf(
            SRow("dlq", "Preferred quality", "Preselected when you download a whole series", Icons.Filled.HighQuality,
                value = qualityName(dlQuality),
                subs = listOf(0, 1080, 720, 480, 360).map { q ->
                    SRow("dlq_$q", qualityName(q), checked = dlQuality == q, onClick = { dlQuality = q; Store.downloadQuality = q })
                })
        )),
        SSection("Alerts", listOf(
            SRow("dlnotify", "Finished / failed alerts", "A notification when a download ends", Icons.Filled.Notifications,
                toggle = dlNotify, onToggle = { dlNotify = it; Store.downloadNotifications = it })
        ))
    )
    val dlBytes = remember(dlNotify, wifiOnly) {
        runCatching { com.primebox.data.Downloader.dir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
    }
    val data = listOf(
        SSection("Content", listOf(
            SRow("adult", "Adult mode", "Off hides titles marked as adult on Home and in search", Icons.Filled.Shield,
                toggle = adult, onToggle = { adult = it; Store.adultMode = it }),
            SRow("saver", "Data saver", "Smaller posters, no background updates or prefetching on mobile data", Icons.Filled.Speed,
                toggle = dataSaver, onToggle = { dataSaver = it; Store.dataSaver = it })
        )),
        SSection("Storage", listOf(
            SRow("img", "Clear image cache", "Posters are downloaded again when needed", Icons.Filled.Image, onClick = {
                val loader = Coil.imageLoader(context)
                loader.memoryCache?.clear(); loader.diskCache?.clear()
                say("Image cache cleared")
            }),
            SRow("home", "Clear cached home", "Home reloads from your sources", Icons.Filled.CleaningServices, onClick = {
                HomeCache.clear(context); say("Home cache cleared")
            }),
            SRow("dlsize", "Downloads storage", "Space used by saved films and episodes", Icons.Filled.Storage,
                value = if (dlBytes >= 1_073_741_824L) "%.1f GB".format(dlBytes / 1_073_741_824.0) else "${dlBytes / 1_048_576L} MB"),
            SRow("hist", "Clear history", "Watch history and recent searches", Icons.Filled.DeleteSweep, onClick = { confirmHistory = true })
        ))
    )
    val about = listOf(
        SSection(null, listOf(
            SRow("update", "Check for updates", "Installed ${Updater.currentName()}", Icons.Filled.SystemUpdate,
                value = if (checking) "Checking…" else null, loading = checking, onClick = {
                    if (!checking) scope.launch {
                        checking = true
                        val info = Updater.check()
                        checking = false
                        when {
                            info == null -> say("No release found")
                            info.versionCode <= Updater.currentCode() -> say("You're up to date")
                            else -> onShowUpdate(info)
                        }
                    }
                }),
            SRow("version", "PrimeBox ${BuildConfig.VERSION_NAME}", "Build ${BuildConfig.VERSION_CODE}", Icons.Filled.Verified)
        ))
    )
    val pages = mapOf(SPage.Appearance to appearance, SPage.Playback to playback, SPage.Downloads to downloads, SPage.Data to data, SPage.About to about)

    // searchable: every row of every page (sub-options are reached through their parent)
    class Hit(val row: SRow, val page: SPage)
    val hits = remember(query, themeMode, dynamicColor, adult, dataSaver, checking, NavPrefs.style, GlassPrefs.mode, RefreshPrefs.enabled, TextPrefs.scale, speedDef, glowOn, seekSec, keepOn, resume, heroAuto, wifiOnly, dlNotify, dlQuality) {
        val q = query.trim()
        if (q.isEmpty()) emptyList() else pages.flatMap { (p, secs) ->
            secs.flatMap { it.rows }.filter {
                it.title.contains(q, true) || (it.desc?.contains(q, true) == true) || p.title.contains(q, true)
            }.map { Hit(it, p) }
        }
    }

    fun openPage(p: SPage, key: String? = null) {
        query = ""; focus.clearFocus()
        page = p
        openKey = key
        flash = key
    }
    LaunchedEffect(flash) {
        if (flash != null) { delay(2400); flash = null }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            targetState = page,
            label = "settingsPage",
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                (fadeIn(tween(260, 0, ease)) +
                    slideInHorizontally(tween(520, 0, ease)) { w -> if (forward) w / 5 else -w / 6 } +
                    scaleIn(tween(520, 0, ease), initialScale = 0.94f)) togetherWith
                    (fadeOut(tween(160, 70, ease)) +
                        slideOutHorizontally(tween(420, 0, ease)) { w -> if (forward) -w / 7 else w / 5 } +
                        scaleOut(tween(420, 0, ease), targetScale = 0.97f))
            }
        ) { pg ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility)
                    .padding(bottom = 32.dp + LocalBarInset.current + WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding())
            ) {
                // back
                Box(
                    Modifier.padding(start = 12.dp, top = 6.dp).size(44.dp).clip(CircleShape)
                        .clickable { if (pg != SPage.Main) page = SPage.Main else onBack() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = pal.text) }

                // header: the mark and the title (Mochy: 32dp mark over a 34sp bold title)
                Column(Modifier.padding(horizontal = 24.dp).heightIn(min = 88.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (pg == SPage.Main) androidx.compose.foundation.Image(
                        painter = painterResource(com.primebox.R.drawable.prime_logo),
                        contentDescription = "PrimeBox", modifier = Modifier.size(40.dp)
                    )
                    Text(pg.title, color = pal.text, fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.ExtraBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1)
                }

                if (pg == SPage.Main) {
                    SettingsSearch(query, { query = it }, pal)
                    Spacer(Modifier.height(18.dp))
                    if (searching) {
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (hits.isEmpty()) Text("No settings match “${query.trim()}”", color = pal.muted, fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp))
                            hits.forEach { h ->
                                Bubble(h.row.title, h.row.icon ?: Icons.Filled.Settings, pal, subtitle = h.page.title) {
                                    openPage(h.page, h.row.key)
                                }
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(0.8.dp).background(pal.hairline))
                        Spacer(Modifier.height(18.dp))
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Bubble("Appearance", Icons.Filled.Palette, pal) { page = SPage.Appearance }
                            Bubble("Playback", Icons.Filled.PlayCircle, pal) { page = SPage.Playback }
                            Bubble("Downloads", Icons.Filled.Download, pal) { page = SPage.Downloads }
                            Bubble("Data & storage", Icons.Filled.Storage, pal) { page = SPage.Data }
                            if (Store.isAdmin) Bubble("Sources", Icons.Filled.Extension, pal, subtitle = "$extensionCount installed") { onOpenExtensions() }
                            Bubble("About & updates", Icons.Filled.Info, pal) { page = SPage.About }
                            if (Store.isAdmin) Bubble("Developer log", Icons.Filled.BugReport, pal) { onOpenLog() }
                        }
                    }
                } else {
                    val secs = pages[pg].orEmpty()
                    secs.forEach { sec ->
                        SettingsGroup(sec, pal, openKey, flash) { k -> openKey = if (openKey == k) null else k }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
        androidx.compose.material3.SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp + LocalBarInset.current))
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
                    Store.clearHistory(); Store.clearRecentSearches()
                    confirmHistory = false; say("History cleared")
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmHistory = false }) { Text("Cancel") } }
        )
    }
}

// ───────────────────────────────────────────────────────────────── search field + category bubble

@Composable
private fun SettingsSearch(value: String, onChange: (String) -> Unit, pal: SPal) {
    Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(52.dp)
            .clip(RoundedCornerShape(26.dp)).background(pal.bubble).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, tint = pal.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search settings", color = pal.muted, fontSize = 16.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = pal.text, fontSize = 16.sp),
                cursorBrush = SolidColor(pal.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) Icon(
            Icons.Filled.Close, "Clear", tint = pal.muted,
            modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onChange("") }
        )
    }
}

@Composable
private fun Bubble(title: String, icon: ImageVector, pal: SPal, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(SM.BubbleCorner))
            .background(pal.bubble).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(pal.iconBg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = pal.iconTint, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = pal.muted, fontSize = 16.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

// ───────────────────────────────────────────────────────────────── a group of rows

@Composable
private fun SettingsGroup(section: SSection, pal: SPal, openKey: String?, flashKey: String?, onToggleOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        section.title?.let {
            Text(it.uppercase(), color = pal.muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(SM.CardCorner)).background(pal.bubble).padding(vertical = 6.dp)) {
            section.rows.forEach { row -> RowCluster(row, pal, openKey == row.key, flashKey, { onToggleOpen(row.key) }) }
        }
    }
}

@Composable
private fun RowCluster(row: SRow, pal: SPal, isOpen: Boolean, flashKey: String?, onToggleOpen: () -> Unit) {
    val hasSubs = row.subs.isNotEmpty()
    val visibleSubs = hasSubs && isOpen
    // the sub-menu pill fades in and insets at the same time: the group opens out of the card
    val pillAlpha by animateFloatAsState(if (visibleSubs) 1f else 0f, tween(SM.PillMillis), label = "pillAlpha")
    val pillInset by animateDpAsState(if (visibleSubs) SM.SubPillInset else 0.dp, tween(SM.PillMillis), label = "pillInset")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = pillInset, vertical = pillInset / 2)
            .clip(RoundedCornerShape(SM.SubPillCorner)).background(pal.subPill.copy(alpha = pillAlpha))
    ) {
        Column {
            RowItem(row, pal, flashKey == row.key, hasSubs, isOpen) {
                when {
                    row.toggle != null -> row.onToggle?.invoke(!row.toggle)
                    hasSubs -> onToggleOpen()
                    else -> row.onClick?.invoke()
                }
            }
            row.subs.forEach { sub ->
                AnimatedVisibility(
                    visible = visibleSubs,
                    enter = expandVertically(tween(SM.ExpandMillis)) + fadeIn(tween(SM.ExpandMillis)),
                    exit = shrinkVertically(tween(SM.ExpandMillis)) + fadeOut(tween(SM.ExpandMillis))
                ) {
                    RowItem(sub, pal, false, false, false, indented = true) { sub.onClick?.invoke() }
                }
            }
        }
    }
}

@Composable
private fun RowItem(row: SRow, pal: SPal, flashing: Boolean, hasSubs: Boolean, isOpen: Boolean, indented: Boolean = false, onClick: () -> Unit) {
    val flash by animateFloatAsState(if (flashing) 1f else 0f, tween(SM.FlashMillis), label = "flash")
    val turn by animateFloatAsState(if (isOpen) 90f else 0f, spring(dampingRatio = 0.8f, stiffness = 400f), label = "chevron")
    Row(
        Modifier.fillMaxWidth()
            .drawBehind { if (flash > 0.01f) drawRect(pal.accent.copy(alpha = 0.22f * flash)) }
            .clickable(onClick = onClick)
            .padding(start = SM.RowH + if (indented) 16.dp else 0.dp, end = SM.RowH, top = SM.RowV, bottom = SM.RowV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        row.icon?.let {
            Box(Modifier.size(58.dp).clip(CircleShape).background(pal.iconBg), contentAlignment = Alignment.Center) {
                Icon(it, null, tint = pal.iconTint, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(row.title, color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
            row.desc?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, color = pal.muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            row.loading -> { Spacer(Modifier.width(8.dp)); CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = pal.accent) }
            row.toggle != null -> {
                Spacer(Modifier.width(8.dp))
                Switch(
                    modifier = Modifier.graphicsLayer { scaleX = 1.2f; scaleY = 1.2f },
                    checked = row.toggle, onCheckedChange = { row.onToggle?.invoke(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White, checkedTrackColor = pal.accent,
                        uncheckedThumbColor = pal.text.copy(alpha = 0.8f), uncheckedTrackColor = pal.text.copy(alpha = 0.15f),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            row.checked == true -> { Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.Check, null, tint = pal.accent, modifier = Modifier.size(26.dp)) }
            row.value != null -> { Spacer(Modifier.width(8.dp)); Text(row.value, color = pal.muted, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) }
        }
        if (hasSubs) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.ChevronRight, null, tint = pal.muted,
                modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = turn; transformOrigin = TransformOrigin(0.5f, 0.5f) })
        }
    }
}
