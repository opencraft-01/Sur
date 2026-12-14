@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.data.Card
import com.primebox.data.Net
import com.primebox.data.Store
import com.primebox.data.Updater
import com.lagradost.cloudstream3.MainAPI
import com.primebox.ext.ExtensionManager
import com.primebox.ext.ExtensionUpdates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.primebox.ext.Languages
import com.primebox.ext.Providers

sealed interface Route {
    data object Home : Route
    data object Library : Route
    data object Search : Route
    data object Extensions : Route
    data object Settings : Route
    data object Profile : Route
    data object Account : Route
    data class SeeAll(val name: String) : Route
    data object Log : Route
    data class Detail(
        val url: String,
        val name: String,
        val poster: String?,
        val api: String?,
        /** unique key of the poster that was tapped, so the shared element matches */
        val sharedKey: String
    ) : Route

    data class Player(
        val url: String,
        val referer: String?,
        val title: String,
        val source: String,
        val headers: Map<String, String>,
        /** ExtractorLinkType name (M3U8, DASH, VIDEO, ...) when known */
        val type: String? = null
    ) : Route
}

private data class Tab(val route: Route, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/** Bottom navigation: Home · Search · Downloads. Sources and Settings are pushed pages. */
private val tabs = listOf(
    Tab(Route.Home, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Route.Search, "Search", Icons.Outlined.Search, Icons.Filled.Search),
    Tab(Route.Library, "Downloads", Icons.Outlined.Download, Icons.Filled.Download)
)

@Composable
fun PrimeBoxRoot(
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    // one shared clock for every skeleton placeholder in the app (idle when none is on screen)
    SkeletonClockHost()
    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var showSwitcher by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<Updater.Info?>(null) }
    val snackbar = remember { SnackbarHostState() }

    // Scroll positions live above the navigation graph, so coming back from a detail
    // page restores exactly where the user was instead of jumping to the top.
    // not saveable on purpose: after the system restores a killed app the list must start at the top, not part-way down
    val homeListState = remember { LazyListState() }
    val libraryListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    val current = stack.last()
    val topLevel = tabs.any { it.route == current }
    // The page under any Detail stays composed (Detail floats above it), so closing a Detail no longer
    // rebuilds Home from scratch in the middle of the poster's flight.
    val base: Route = stack.lastOrNull { it !is Route.Detail } ?: Route.Home
    val detailTop: Route.Detail? = stack.last() as? Route.Detail
    val baseTopLevel = tabs.any { it.route == base }
    // the covered page reports "not visible" while a Detail is open, which is what lets its card and
    // the Detail's artwork match up as one shared element
    val coveredTransition = androidx.compose.animation.core.updateTransition(
        targetState = if (detailTop != null) androidx.compose.animation.EnterExitState.PostExit
        else androidx.compose.animation.EnterExitState.Visible,
        label = "covered"
    )

    // every page change shows up in the Developer log immediately
    LaunchedEffect(current) {
        val name = when (current) {
            is Route.Detail -> "Detail(${current.name})"
            is Route.Player -> "Player(${current.title})"
            else -> current.toString().substringBefore('(')
        }
        com.primebox.data.DevLog.screen = name
        com.primebox.data.DevLog.log("NAV", "screen -> $name  (stack ${stack.size})")
    }

    fun push(route: Route) {
        com.primebox.data.DevLog.log("NAV", "push ${route.toString().substringBefore('(')}")
        stack.add(route)
    }

    // A shared https link opens the title it points at, on a cold start as well.
    LaunchedEffect(Unit) {
        val id = com.primebox.data.DeepLink.pendingId ?: return@LaunchedEffect
        com.primebox.data.DeepLink.pendingId = null
        com.primebox.data.DevLog.log("LINK", "resolving id=$id")
        if (id.startsWith("http", true)) {
            push(Route.Detail(id, id.substringAfterLast('/'), null, null, "link|$id"))
            return@LaunchedEffect
        }
        val api = Providers.active()
        val hit = runCatching { api?.search(id)?.firstOrNull() }.getOrNull()
        if (hit != null) {
            push(Route.Detail(hit.url, hit.name, hit.posterUrl, api?.name, "link|" + hit.url))
            com.primebox.data.DevLog.log("LINK", "opened " + hit.name)
        } else {
            com.primebox.data.DevLog.log("LINK", "nothing found for id=$id")
        }
    }

    // The player is not a page in the stack: it floats above every page, so it can shrink into a mini
    // player (keeps playing while you browse) and into the system popup when the app is left.
    var playerRoute by remember { mutableStateOf<Route.Player?>(null) }
    var playerMini by remember { mutableStateOf(false) }
    val playerScope = androidx.compose.runtime.rememberCoroutineScope()

    fun openPlayer(route: Route.Player) {
        com.primebox.data.DevLog.log("NAV", "open player")
        playerRoute = route
        playerMini = false
    }

    fun pop() {
        com.primebox.data.DevLog.log("NAV", "back from ${com.primebox.data.DevLog.screen}")
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Opens Downloads on top of wherever the user is, so Back returns there instead of jumping to Home. */
    fun openDownloads() {
        com.primebox.data.DevLog.log("NAV", "open downloads on top of ${com.primebox.data.DevLog.screen}")
        if (stack.lastOrNull() != Route.Library) stack.add(Route.Library)
    }

    fun selectTab(index: Int) {
        com.primebox.data.DevLog.log("NAV", "tab ${tabs[index].label}")
        if (index == 0) {
            // Home is the root: going Home starts a clean history
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
        } else {
            // any other tab opens on top of where the user is, so Back returns to the screen they came from
            val route = tabs[index].route
            if (stack.lastOrNull() != route) {
                stack.remove(route)
                stack.add(route)
            }
        }
    }

    // A single back press never closes the app: it walks back through the stack,
    // then returns to Home, and only then does nothing (the app stays open).
    BackHandler(enabled = true) {
        when {
            stack.size > 1 -> pop()
            current != Route.Home -> selectTab(0)
            else -> com.primebox.data.DevLog.log("NAV", "back at Home: staying in the app")
        }
    }

    // Extension updates from the server: checked when the app opens, every time it comes back to the front, and
    // every 15 minutes while it stays open. A newer extension installs by itself and the app relaunches.
    run {
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        LaunchedEffect(Unit) {
            ExtensionManager.ready.first { it }
            // as soon as the extensions are loaded: every time the app is entered the repositories are read
            kotlinx.coroutines.delay(300)
            while (true) {
                ExtensionUpdates.checkAndInstall(context, force = true)
                kotlinx.coroutines.delay(5L * 60_000L)
            }
        }
        androidx.compose.runtime.DisposableEffect(owner) {
            val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                    scope.launch { if (ExtensionManager.ready.value) ExtensionUpdates.checkAndInstall(context, force = true) }
                }
            }
            owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs) }
        }
    }

    // the sign-in page is offered once, a little after the first run has finished (it can always be skipped)
    // Keyed on onboarded: the effect used to run only once at launch, while onboarding was
    // still on screen, so finishing onboarding never brought the sign-in page up.
    LaunchedEffect(Store.onboarded) {
        if (Store.onboarded && !Store.accountPrompted) {
            kotlinx.coroutines.delay(600)
            if (!Store.accountPrompted && com.primebox.remote.AccountManager.user.value == null) {
                Store.accountPrompted = true
                push(Route.Account)
            }
        }
    }

    // Firebase remote configuration: one listener while the app is in front, none while it is in the background
    run {
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        androidx.compose.runtime.DisposableEffect(owner) {
            val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_START -> com.primebox.remote.RemoteConfigSyncManager.start()
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> com.primebox.remote.RemoteConfigSyncManager.stop()
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(obs)
            if (owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) com.primebox.remote.RemoteConfigSyncManager.start()
            onDispose { owner.lifecycle.removeObserver(obs); com.primebox.remote.RemoteConfigSyncManager.stop() }
        }
    }

    // Silent update check, at most once a day and never on mobile data.
    LaunchedEffect(Unit) {
        // the popup must appear as soon as the app opens, on any connection
        Store.lastUpdateCheck = System.currentTimeMillis()
        Updater.pendingInfo?.let {
            updateInfo = it
            return@LaunchedEffect
        }
        // the check itself is a few kilobytes: always run it so the popup can appear
        kotlinx.coroutines.delay(1200)
        // one failed call used to leave the app silent: try a few times
        var found: Updater.Info? = null
        repeat(3) { attempt ->
            found = Updater.check()
            if (found != null) return@repeat
            kotlinx.coroutines.delay(2500L * (attempt + 1))
        }
        val info = found
        if (info == null) {
            com.primebox.data.DevLog.log("UPDATE", "update decision: check failed, no release read")
            return@LaunchedEffect
        }
        com.primebox.data.DevLog.log(
            "UPDATE",
            "update decision: release=${info.versionCode} installed=${Updater.currentCode()}"
        )
        if (info.versionCode <= Updater.currentCode()) return@LaunchedEffect
        Store.lastPromptedUpdate = info.versionCode
        updateInfo = info
        com.primebox.data.Updater.notifyUpdate(context, info)
    }

    val glass = LocalGlassMode.current != GlassMode.Off
    val glassState = rememberGlassState()
    val navInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val navStyle = NavPrefs.style
    val barInset = when {
        !baseTopLevel || base is Route.Search -> 0.dp
        navStyle == NavStyle.Docked -> DockedBarHeight + navInset
        else -> 88.dp + navInset
    }
    var navMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(current) { navMenuOpen = false }

    Scaffold(
        // the screens handle their own system-bar insets; the scaffold only reserves the nav bar
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { Box(Modifier.padding(bottom = barInset)) { SnackbarHost(snackbar) } }
    ) { inner ->
        androidx.compose.runtime.CompositionLocalProvider(LocalBarInset provides barInset) {
        Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(bottom = inner.calculateBottomPadding()).glassSource(glassState)) {
            // the page behind recedes on the same clocks as the container: the open spring going out,
            // the close ease coming back
            val recede by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (detailTop != null) 1f else 0f,
                animationSpec = if (detailTop != null) androidx.compose.animation.core.spring(
                    ContainerOpenDamping, ContainerOpenStiffness, 0.001f
                ) else tween(ContainerCloseMillis, easing = ContainerCloseEasing),
                label = "pageRecede"
            )
            SharedTransitionLayout {
                AnimatedContent(
                    modifier = Modifier.graphicsLayer {
                        val k = 1f - (1f - ContainerRecedeScale) * recede
                        scaleX = k; scaleY = k
                        alpha = 1f - (1f - ContainerRecedeAlpha) * recede
                    },
                    targetState = base,
                    label = "route",
                    transitionSpec = {
                        // the poster flies between screens (shared element); the page behind it eases in with a
                        // soft scale so open and close feel like one continuous motion
                        val settle = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
                        when {
                            // the player rises from the bottom like an expanding card while the page behind
                            // recedes; leaving it slides back down over the page that returns
                            targetState is Route.Player -> run {
                                val rise = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
                                (slideInVertically(tween(460, easing = rise)) { (it * 0.55f).toInt() } +
                                    fadeIn(tween(240)) +
                                    androidx.compose.animation.scaleIn(tween(460, easing = rise), initialScale = 0.9f)) togetherWith
                                    (fadeOut(tween(300)) +
                                        androidx.compose.animation.scaleOut(tween(400, easing = rise), targetScale = 0.94f))
                            }.apply { targetContentZIndex = 1f }

                            initialState is Route.Player -> run {
                                (fadeIn(tween(320)) +
                                    androidx.compose.animation.scaleIn(tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = 0.94f)) togetherWith
                                    (slideOutVertically(tween(340, easing = androidx.compose.animation.core.FastOutLinearInEasing)) { it } +
                                        fadeOut(tween(300, delayMillis = 60)) +
                                        androidx.compose.animation.scaleOut(tween(340), targetScale = 0.92f))
                            }.apply { targetContentZIndex = -1f }

                            // Settings grows out of the gear and shrinks back into it: the shape, the spring and the
                            // fade all run inside the page (settingsReveal); the page behind just stays put
                            // the exiting page must stay on screen while Settings grows over it (opening) and
                            // while it shrinks back into the gear (closing): a "no-op" fade that nevertheless
                            // lasts as long as the motion keeps the outgoing content alive
                            targetState is Route.Settings -> run {
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    fadeOut(tween(900), targetAlpha = 0.999f)
                            }.apply { targetContentZIndex = 1f }

                            initialState is Route.Settings -> run {
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    fadeOut(tween(520), targetAlpha = 0.999f)
                            }.apply { targetContentZIndex = 1f }

                            // See all grows out of the tapped pill like Settings out of the gear
                            targetState is Route.SeeAll -> run {
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    fadeOut(tween(900), targetAlpha = 0.999f)
                            }.apply { targetContentZIndex = 1f }

                            initialState is Route.SeeAll -> run {
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    fadeOut(tween(520), targetAlpha = 0.999f)
                            }.apply { targetContentZIndex = 1f }

                            // Detail opens ABOVE the page and that page stays fully opaque under it until the
                            // poster has landed (cross-fading both left a see-through dip mid-flight, and
                            // scaling the page moved the shared poster's target while it travelled)
                            targetState is Route.Detail -> run {
                                fadeIn(tween(200, easing = settle)) togetherWith
                                    androidx.compose.animation.ExitTransition.None
                            }.apply { targetContentZIndex = 1f }

                            // closing: Detail stays on top and dissolves, the page beneath is already
                            // there, so the poster flies home onto a card that is waiting for it
                            initialState is Route.Detail -> run {
                                androidx.compose.animation.EnterTransition.None togetherWith
                                    fadeOut(tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                            }.apply { targetContentZIndex = -1f }

                            else -> fadeIn(tween(220)) togetherWith fadeOut(tween(120))
                        }
                    }
                ) { route ->
                    val realScope: androidx.compose.animation.AnimatedVisibilityScope = this
                    val coveredScope = object : androidx.compose.animation.AnimatedVisibilityScope by realScope {
                        override val transition get() = coveredTransition
                    }
                    val ctx = SharedCtx(this@SharedTransitionLayout, coveredScope)
                    androidx.compose.runtime.CompositionLocalProvider(LocalPageCovered provides (detailTop != null)) {
                    Box(Modifier.fillMaxSize()) {
                        when (route) {
                            is Route.Home -> HomeScreen(
                                refreshKey = refreshKey,
                                listState = homeListState,
                                ctx = ctx,
                                snackbar = snackbar,
                                onOpenDetail = { card, key ->
                                    push(Route.Detail(card.url, card.name, card.poster, card.api, key))
                                },
                                onOpenExtensions = { push(Route.Extensions) },
                                onOpenSwitcher = { showSwitcher = true },
                                onOpenSettings = { push(Route.Settings) },
                                onOpenProfile = { push(Route.Profile) },
                                onOpenSeeAll = { row ->
                                    SeeAllSession.row = row
                                    push(Route.SeeAll(row.name))
                                }
                            )

                            is Route.Library -> LibraryScreen(
                                listState = libraryListState,
                                onOpenDetail = { url, name, poster, api ->
                                    push(Route.Detail(url, name, poster, api, "library|$url"))
                                },
                                onPlayUri = { uri, title ->
                                    PlayQueue.clear(); openPlayer(Route.Player(uri, null, title, "Device", emptyMap()))
                                },
                                onPlayLocal = { file, title ->
                                    PlayQueue.clear(); openPlayer(Route.Player(android.net.Uri.fromFile(file).toString(), null, title, "Downloaded", emptyMap()))
                                }
                            )

                            is Route.Search -> SearchScreen(
                                onOpenDetail = { card, key ->
                                    push(Route.Detail(card.url, card.name, card.poster, card.api, key))
                                },
                                onOpenExtensions = { push(Route.Extensions) },
                                onBack = { pop() }
                            )

                            is Route.Log -> LogScreen(onBack = { pop() })
                            is Route.Profile -> ProfileScreen(onBack = { pop() }, onOpenAccount = { push(Route.Account) })
                            is Route.Account -> AccountScreen(onClose = { pop() })

                            is Route.Extensions -> ExtensionsScreen(onBack = {
                                refreshKey++
                                pop()
                            })

                            is Route.Settings -> {
                                // 0 = the gear, 1 = the full page; spring out (a little overshoot), eased back in
                                val reveal by transition.animateFloat(
                                    label = "settingsReveal",
                                    transitionSpec = {
                                        if (targetState == androidx.compose.animation.EnterExitState.Visible)
                                            androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 360f)
                                        else tween(340, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
                                    }
                                ) { st -> if (st == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                                Box(Modifier.fillMaxSize().settingsReveal { reveal }) {
                                SettingsScreen(
                                    onOpenLog = { push(Route.Log) },
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    dynamicColor = dynamicColor,
                                    onDynamicColorChange = onDynamicColorChange,
                                    onShowUpdate = { updateInfo = it },
                                    onOpenExtensions = { push(Route.Extensions) },
                                    onBack = { pop() }
                                )
                                }
                            }

                            is Route.SeeAll -> {
                                val grow by transition.animateFloat(
                                    label = "seeAllReveal",
                                    transitionSpec = {
                                        if (targetState == androidx.compose.animation.EnterExitState.Visible)
                                            androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 380f)
                                        else tween(320, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
                                    }
                                ) { st -> if (st == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
                                Box(Modifier.fillMaxSize().seeAllReveal { grow }) {
                                    SeeAllScreen(
                                        ctx = ctx,
                                        onOpenDetail = { card, key ->
                                            push(Route.Detail(card.url, card.name, card.poster, card.api, key))
                                        },
                                        onBack = { pop() }
                                    )
                                }
                            }

                            is Route.Detail -> Unit
                            is Route.Player -> Unit
                        }
                    }
                    }
                }
                // Detail floats above the page that stays alive underneath
                AnimatedContent(
                    targetState = detailTop,
                    label = "detail",
                    modifier = if (detailTop != null) Modifier.fillMaxSize().clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { } else Modifier,
                    transitionSpec = {
                        // all the visible movement comes from the shared bounds; the route itself only fades in
                        // and, on the way back, shrinks and fades away like Mochy's pop transition
                        when {
                            initialState == null -> (fadeIn(tween(300)) togetherWith
                                androidx.compose.animation.ExitTransition.None).apply { targetContentZIndex = 1f }
                            targetState == null -> (androidx.compose.animation.EnterTransition.None togetherWith
                                (androidx.compose.animation.scaleOut(
                                    tween(260), targetScale = 0.82f,
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.22f)
                                ) + fadeOut(tween(180)))).apply { targetContentZIndex = 1f }
                            else -> fadeIn(tween(220)) togetherWith fadeOut(tween(120))
                        }
                    }
                ) { route ->
                    if (route != null) {
                        val ctx = SharedCtx(this@SharedTransitionLayout, this)
                        Box(Modifier.fillMaxSize()) {
                            DetailScreen(
                                url = route.url,
                                title = route.name,
                                poster = route.poster,
                                apiName = route.api,
                                sharedKey = route.sharedKey,
                                ctx = ctx,
                                onBack = { pop() },
                                onPlayLocal = { file, title ->
                                    PlayQueue.clear(); openPlayer(Route.Player(android.net.Uri.fromFile(file).toString(), null, title, "Downloaded", emptyMap()))
                                },
                                onPlay = { link, title ->
                                    openPlayer(
                                        Route.Player(
                                            url = link.url,
                                            referer = link.referer,
                                            title = title,
                                            source = "",
                                            headers = link.headers,
                                            type = link.type.name
                                        )
                                    )
                                }
                            )

                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = topLevel && current !is Route.Search,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            val navItems = tabs.map { NavBarItem(it.label, it.icon, it.selectedIcon) }
            val navSelected = tabs.indexOfFirst { it.route == current }.coerceAtLeast(0)
            when (navStyle) {
                NavStyle.Docked -> DockedNavBar(
                    items = navItems,
                    selectedIndex = navSelected,
                    onSelect = { selectTab(it) },
                    glassState = glassState
                )

                NavStyle.Floating -> FloatingNavBar(
                    items = navItems,
                    selectedIndex = navSelected,
                    onSelect = { selectTab(it) },
                    glassState = glassState
                )
            }
        }

        DownloadToastHost(
            onClick = { openDownloads() },
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                .padding(bottom = (if (topLevel) barInset else navInset) + 12.dp)
        )
        // a tap on a download notification lands here
        LaunchedEffect(DownloadToast.openRequest) {
            if (DownloadToast.openRequest) {
                DownloadToast.openRequest = false
                openDownloads()
            }
        }

        playerRoute?.let { pr ->
            androidx.compose.runtime.key(pr) {
                PlayerSheetHost(
                    pr = pr,
                    wantMini = playerMini,
                    onWantMini = { playerMini = it },
                    bottomPad = if (topLevel) barInset else navInset,
                    onClose = { playerRoute = null; playerMini = false },
                    onOpenDetail = { card ->
                        // the film keeps playing in the corner while the page opens
                        playerMini = true
                        push(Route.Detail(card.url, card.name, card.poster, card.api, "player|${card.url}"))
                    },
                    onEpisodeStep = { delta ->
                        val target = PlayQueue.index + delta
                        val name = PlayQueue.titleAt(target)
                        if (name != null) playerScope.launch {
                            val link = PlayQueue.linkFor(target)
                            if (link == null) {
                                android.widget.Toast.makeText(context, "No link found for that episode", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                PlayQueue.index = target
                                openPlayer(Route.Player(link.url, link.referer, name, "", link.headers, link.type.name))
                            }
                        }
                    }
                )
            }
        }
        }
        }
    }

    if (showSwitcher) {
        ModalBottomSheet(
            onDismissRequest = { showSwitcher = false },
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            GlassWindowBlur()
            ExtensionSwitcher(
                onPick = {
                    showSwitcher = false
                    refreshKey++
                },
                onManage = {
                    showSwitcher = false
                    push(Route.Extensions)
                }
            )
        }
    }

    updateInfo?.let { info ->
        UpdateSheet(info) { updateInfo = null }
    }
    ExtensionUpdatePopup()
}

@Composable
private fun ExtensionSwitcher(onPick: () -> Unit, onManage: () -> Unit) {
    val sheetContext = androidx.compose.ui.platform.LocalContext.current
    val revision by ExtensionManager.revision.collectAsStateWithLifecycle()
    val ready by ExtensionManager.ready.collectAsStateWithLifecycle()
    val providers = remember(revision) { Providers.all() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var switching by remember { mutableStateOf<String?>(null) }
    // installed extensions that are switched off: they load only when tapped
    val offPlugins = remember(revision) {
        val adult = com.primebox.data.Store.adultMode
        val onPaths = providers.mapNotNull { it.sourcePlugin }.map { java.io.File(it).name }.toSet()
        ExtensionManager.available(sheetContext)
            .filter { !it.loaded && it.file.name !in onPaths }
            .filter { Providers.looksAdult(it.label + " " + it.file.name) == adult }
    }
    var query by remember { mutableStateOf("") }
    val filtered = remember(providers, query) {
        if (query.isBlank()) providers
        else providers.filter { it.name.contains(query, true) || it.mainUrl.contains(query, true) }
    }
    val filteredOff = remember(offPlugins, query) {
        if (query.isBlank()) offPlugins else offPlugins.filter { it.label.contains(query, true) }
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Sources",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (ready) "${providers.size + offPlugins.size} installed" else "loading…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            "Only the selected extension is loaded — the others stay off until you pick them",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search extensions") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear") }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (filtered.isEmpty() && filteredOff.isEmpty()) {
            Text(
                if (ready) "No extension found. Open Extensions to add a repository or import a .cs3 file."
                else "Extensions are still loading…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        }

        Spacer(Modifier.height(10.dp))

        // a bounded height keeps every extension reachable inside the sheet
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp).padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(filtered) { index, api ->
                SourceRow(api = api, onClick = {
                    Providers.select(api)
                    onPick()
                })
            }
            itemsIndexed(filteredOff) { _, entry ->
                OffSourceRow(
                    entry = entry,
                    busy = switching == entry.file.name,
                    onClick = {
                        if (switching != null) return@OffSourceRow
                        switching = entry.file.name
                        scope.launch {
                            val ok = ExtensionManager.activate(sheetContext, entry)
                            switching = null
                            if (ok) onPick()
                        }
                    }
                )
            }
        }

        FilledTonalButton(
            onClick = onManage,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp)
        ) { Text("Manage extensions") }
    }
}

/** An installed extension that is switched off: tapping it loads it and makes it the selected source. */
@Composable
private fun OffSourceRow(entry: ExtensionManager.Available, busy: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(c.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (!entry.icon.isNullOrBlank()) {
                coil.compose.SubcomposeAsyncImage(
                    model = entry.icon,
                    contentDescription = entry.label,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { SourceMonogram(entry.label) },
                    error = { SourceMonogram(entry.label) }
                )
            } else {
                SourceMonogram(entry.label)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(entry.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(
                if (busy) "Loading…" else "Off — tap to turn on",
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant
            )
        }
    }
}

/** One extension row: logo (or monogram), name, host, language flag, selected ring. */
@Composable
private fun SourceRow(api: MainAPI, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val selected = Providers.isActive(api)
    val icon = remember(api) { ExtensionManager.iconFor(api) }
    val lang = remember(api) { ExtensionManager.langFor(api) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.primary.copy(alpha = 0.14f) else c.surfaceContainerHigh)
            .then(
                if (selected) Modifier.border(1.5.dp, c.primary, shape) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (!icon.isNullOrBlank()) {
                coil.compose.SubcomposeAsyncImage(
                    model = icon,
                    contentDescription = api.name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { SourceMonogram(api.name) },
                    error = { SourceMonogram(api.name) }
                )
            } else {
                SourceMonogram(api.name)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                api.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                api.mainUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Text(
            Languages.flag(lang),
            fontSize = 20.sp,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        if (selected) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = "Selected",
                tint = c.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SourceMonogram(name: String) {
    Text(
        name.split(" ").mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
}
