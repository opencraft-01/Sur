package com.lagradost.cloudstream3.ui.home.primehero

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.recyclerview.widget.RecyclerView
import coil3.compose.AsyncImage
import com.lagradost.cloudstream3.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun barBlur(px: Float): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val step = (px / 3f).toInt() * 3
    return if (step < 1) null else BlurEffect(step.toFloat(), step.toFloat())
}

/** How far the hero (the header row of [recycler]) has scrolled away: 0 at rest, 1 gone. */
@Composable
private fun rememberHeroProgress(recycler: RecyclerView, collapsePx: Float): State<Float> {
    val progress = remember { mutableFloatStateOf(0f) }
    DisposableEffect(recycler, collapsePx) {
        fun update() {
            val header = recycler.findViewHolderForAdapterPosition(0)?.itemView
            progress.floatValue = when {
                header != null -> (-header.top / collapsePx).coerceIn(0f, 1f)
                (recycler.adapter?.itemCount ?: 0) == 0 -> 0f
                else -> 1f
            }
        }
        val scroll = object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = update()
        }
        recycler.addOnScrollListener(scroll)
        update()
        onDispose { recycler.removeOnScrollListener(scroll) }
    }
    return progress
}

/** PrimeBox's home top bar: brand over the hero, "Home" once scrolled, avatar with its pop-out menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrimeTopBar(
    recycler: RecyclerView,
    hasHero: Boolean,
    avatar: Any?,
    name: String,
    onAccount: () -> Unit,
    onSettings: () -> Unit,
    onSources: () -> Unit,
) {
    val collapsePx = with(LocalDensity.current) { (HERO_HEIGHT - 140.dp).toPx() }
    val scroll by rememberHeroProgress(recycler, collapsePx)
    val heroProgress = if (hasHero) scroll else 1f
    val isScrolled = heroProgress > 0.5f
    val topBarProgress by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(600, easing = FastOutSlowInEasing),
        label = "topBarProgress"
    )
    val surface = MaterialTheme.colorScheme.surface
    val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()

    // status bar icons: light over the artwork, follow the theme once the bar is solid
    val view = LocalView.current
    val darkTheme = surface.luminance() < 0.5f
    DisposableEffect(isScrolled, darkTheme) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = isScrolled && !darkTheme
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var menuVisible by remember { mutableStateOf(false) }
    var avatarBounds by remember { mutableStateOf(Rect.Zero) }

    Box(Modifier.fillMaxSize()) {
        if (heroProgress > 0.01f) {
            Box(
                Modifier.fillMaxWidth().height(statusTop + 74.dp)
                    .graphicsLayer { alpha = heroProgress }
                    .background(
                        Brush.verticalGradient(
                            0f to surface.copy(alpha = 0.94f),
                            0.6f to surface.copy(alpha = 0.9f),
                            1f to Color.Transparent
                        )
                    )
            )
        }
        Row(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(start = 18.dp, end = 12.dp).height(52.dp)
                .offset(y = (-8).dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.CenterStart) {
                Row(
                    Modifier.graphicsLayer {
                        val a = 1f - topBarProgress
                        alpha = a
                        val sc = 1f - topBarProgress * 0.25f
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        renderEffect = if (a > 0.001f) barBlur(topBarProgress * 15f) else null
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(painterResource(R.drawable.prime_logo), "PrimeBox", Modifier.size(30.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "PrimeBox",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontStyle = FontStyle.Italic,
                        letterSpacing = (-0.4).sp,
                        color = Color.White
                    )
                }
                Text(
                    "Home",
                    maxLines = 1,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.9).sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.graphicsLayer {
                        alpha = topBarProgress
                        renderEffect = if (topBarProgress > 0.001f) barBlur((1f - topBarProgress) * 15f) else null
                    }
                )
            }
            Spacer(Modifier.weight(1f))
            Avatar(
                avatar,
                Modifier
                    .graphicsLayer {
                        val sc = 1f - topBarProgress * 0.1f
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        alpha = if (menuVisible) 0f else 1f
                    }
                    .onGloballyPositioned { avatarBounds = it.boundsInRoot() }
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable {
                        menuVisible = true
                        menuOpen = true
                    }
            )
        }
        if (menuVisible) {
            ProfilePopup(
                open = menuOpen,
                anchor = avatarBounds,
                photo = avatar,
                name = name,
                onDismiss = { menuOpen = false },
                onProfile = { menuOpen = false; onAccount() },
                onSettings = { menuOpen = false; onSettings() },
                onSources = { menuOpen = false; onSources() },
                onClosed = { menuVisible = false },
            )
        }
    }
}

@Composable
private fun Avatar(photo: Any?, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (photo != null) {
            AsyncImage(photo, "Profile", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(R.drawable.ic_outline_account_circle_24, MaterialTheme.colorScheme.onSurface, 24)
        }
    }
}

@Composable
private fun Icon(drawable: Int, tint: Color, size: Int) {
    Image(painterResource(drawable), null, Modifier.size(size.dp), colorFilter = ColorFilter.tint(tint))
}

/** The menu that grows out of the profile photo. */
@Composable
private fun ProfilePopup(
    open: Boolean,
    anchor: Rect,
    photo: Any?,
    name: String,
    onDismiss: () -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    onSources: () -> Unit,
    onClosed: () -> Unit,
) {
    val p = remember { Animatable(0f) }
    val q = remember { Animatable(0f) }
    val r = remember { List(3) { Animatable(0f) } }
    LaunchedEffect(open) {
        if (open) {
            coroutineScope {
                launch { p.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 300f)) }
                launch { delay(90); q.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
                r.forEachIndexed { i, a ->
                    launch { delay(170L + i * 70L); a.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 300f)) }
                }
            }
        } else {
            coroutineScope {
                r.forEachIndexed { i, a ->
                    launch { delay((2 - i) * 40L); a.animateTo(0f, tween(130, easing = FastOutSlowInEasing)) }
                }
                launch { delay(70); q.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
                launch { delay(170); p.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 380f)) }
            }
            p.snapTo(0f)
            onClosed()
        }
    }
    BackHandler(open) { onDismiss() }

    val density = LocalDensity.current
    val cardW = 292.dp
    val cardH = (12 + 64 + 8 + 56 * 3 + 12).dp
    val avatarDp = 44.dp
    val pc = p.value.coerceAtLeast(0f)

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = pc.coerceAtMost(1f) * 0.38f }
                .background(Color.Black)
                .then(
                    if (open) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() } else Modifier
                )
        )
        val x = (anchor.right - with(density) { cardW.toPx() }).toInt()
        val y = anchor.top.toInt()
        Box(Modifier.offset { IntOffset(x, y) }.size(cardW, cardH)) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        scaleX = lerp(avatarDp.toPx() / cardW.toPx(), 1f, pc)
                        scaleY = lerp(avatarDp.toPx() / cardH.toPx(), 1f, pc)
                        transformOrigin = TransformOrigin(1f, 0f)
                        alpha = (pc * 3f).coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(lerp(60f, 28f, pc.coerceIn(0f, 1f)).dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )
            val qv = q.value
            Avatar(
                photo,
                Modifier
                    .offset(lerp((cardW - avatarDp).value, 12f, qv).dp, lerp(0f, 12f, qv).dp)
                    .size(lerp(avatarDp.value, 52f, qv).dp)
                    .clip(CircleShape)
            )
            Box(
                Modifier.offset(78.dp, 12.dp).height(52.dp).width(cardW - 92.dp)
                    .graphicsLayer {
                        alpha = qv.coerceIn(0f, 1f) * pc.coerceIn(0f, 1f)
                        translationX = (1f - qv) * 90.dp.toPx()
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    name.ifBlank { "PrimeBox" },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            val rows = listOf(
                Triple(R.drawable.ic_outline_account_circle_24, "Profile", onProfile),
                Triple(R.drawable.ic_outline_settings_24, "Settings", onSettings),
                Triple(R.drawable.ic_baseline_extension_24, "Sources", onSources),
            )
            rows.forEachIndexed { index, (icon, label, action) ->
                val rv = r[index].value
                Row(
                    Modifier.offset(8.dp, (84 + 56 * index).dp).width(cardW - 16.dp).height(56.dp)
                        .graphicsLayer {
                            alpha = rv.coerceIn(0f, 1f) * pc.coerceIn(0f, 1f)
                            translationY = (1f - rv) * 16.dp.toPx()
                            val s = 0.94f + 0.06f * rv.coerceAtMost(1.1f)
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = open) { action() }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, MaterialTheme.colorScheme.onPrimaryContainer, 20) }
                    Text(
                        label, modifier = Modifier.weight(1f).padding(start = 14.dp),
                        fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(R.drawable.ic_baseline_arrow_forward_24, MaterialTheme.colorScheme.onSurfaceVariant, 20)
                }
            }
        }
    }
}
