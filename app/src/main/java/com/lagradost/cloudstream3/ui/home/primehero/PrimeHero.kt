package com.lagradost.cloudstream3.ui.home.primehero

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.USER_AGENT
import kotlinx.coroutines.delay
import kotlin.math.abs

internal val HERO_HEIGHT = 450.dp
private val HERO_FILTER_ROOM = 60.dp

/** Page kept across header re-creation, so coming back lands on the same card. */
private var heroPageMemory = 0

/** PrimeBox's home hero: artwork, scrim, blur strips, title, pills, WATCH, dots and type chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrimeHero(
    items: List<LoadResponse>,
    types: List<String>,
    selectedType: String?,
    onSelectType: (String?) -> Unit,
    onPage: (Int) -> Unit,
    onOpen: (Int, LoadResponse) -> Unit,
    onPlay: (Int, LoadResponse) -> Unit,
) {
    if (items.isEmpty()) {
        // the chosen type has no hero title: keep the chips reachable
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 60.dp, bottom = 6.dp)) {
            FilterChips(types, selectedType, onSelectType)
        }
        return
    }
    val pager = rememberPagerState(
        initialPage = heroPageMemory.coerceIn(0, items.lastIndex)
    ) { items.size }
    val pageChanged by rememberUpdatedState(onPage)
    LaunchedEffect(pager, items.size) {
        snapshotFlow { pager.settledPage }.collect {
            heroPageMemory = it
            pageChanged(it)
        }
    }
    LaunchedEffect(items.map { it.url }) {
        if (pager.currentPage > items.lastIndex) pager.scrollToPage(items.lastIndex)
    }
    // auto advance pauses while a dialog or sheet covers the page
    val focused = LocalWindowInfo.current.isWindowFocused
    val surface = MaterialTheme.colorScheme.surface
    val currentItems by rememberUpdatedState(items)
    val open by rememberUpdatedState(onOpen)

    Box(
        Modifier.fillMaxWidth().height(HERO_HEIGHT + HERO_FILTER_ROOM)
            .pointerInput(Unit) {
                detectTapGestures {
                    val page = pager.currentPage
                    currentItems.getOrNull(page)?.let { open(page, it) }
                }
            }
    ) {
        HeroPageChange(
            pager = pager,
            pageCount = items.size,
            autoAdvance = items.size > 1 && focused,
            beyondViewportPageCount = 1,
            key = { page -> items.getOrNull(page)?.url ?: "hero-page-$page" }
        ) { page, pageOffset ->
            val item = items.getOrNull(page) ?: return@HeroPageChange
            val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
            val live by remember { derivedStateOf { abs(pageOffset()) < 0.999f || pager.isScrollInProgress } }
            val offsetNow by rememberUpdatedState(pageOffset)
            val showing by remember { derivedStateOf { abs(offsetNow()) < 0.5f } }
            var pagePos by remember { mutableStateOf(Offset.Zero) }
            var pageSize by remember { mutableStateOf(IntSize.Zero) }

            Box(Modifier.fillMaxSize().onSizeChanged { pageSize = it }.onGloballyPositioned { pagePos = it.positionInRoot() }) {
                Box(Modifier.fillMaxSize().heroMediaDrift(pageOffset)) {
                    Poster(item, Modifier.fillMaxSize(), crossfadeMillis = 500)
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to surface.copy(alpha = 0.96f),
                                0.10f to surface.copy(alpha = 0.78f),
                                0.22f to surface.copy(alpha = 0.34f),
                                0.34f to Color.Transparent,
                                0.55f to Color.Transparent,
                                0.68f to surface.copy(alpha = 0.22f),
                                0.86f to surface.copy(alpha = 0.45f),
                                0.96f to surface.copy(alpha = 0.78f),
                                1f to surface
                            )
                        )
                    )
                }
                var blurReady by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(450); blurReady = true }
                val blurAlpha by animateFloatAsState(
                    if (blurReady) 1f else 0f, tween(if (blurReady) 280 else 0), label = "heroBlurIn"
                )
                if (blurReady && live && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val topPx = with(LocalDensity.current) { (statusTop + 130.dp).toPx() }
                    val botPx = with(LocalDensity.current) { 300.dp.toPx() }
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                alpha = blurAlpha
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                val h = size.height
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Black,
                                        (topPx / h).coerceIn(0f, 0.45f) to Color.Transparent,
                                        ((h - botPx) / h).coerceIn(0.5f, 1f) to Color.Transparent,
                                        1f to Color.Black
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                            .heroMediaDrift(pageOffset)
                    ) {
                        Poster(
                            item,
                            Modifier.fillMaxSize().blur(24.dp, BlurredEdgeTreatment.Unbounded),
                            alignment = Alignment.Center
                        )
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp).background(
                        Brush.verticalGradient(0f to Color.Transparent, 0.55f to surface.copy(alpha = 0.7f), 1f to surface)
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(start = 24.dp, end = 24.dp, bottom = 34.dp + HERO_FILTER_ROOM)
                        .heroTextDrift(pageOffset),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val tags = remember(item.name) {
                        Regex("\\[([^\\]]+)\\]").findAll(item.name).map { it.groupValues[1].trim() }.toList()
                    }
                    val cleanName = remember(item.name) {
                        item.name.replace(Regex("\\[[^\\]]*\\]"), " ")
                            .replace(Regex("\\s{2,}"), " ").trim().ifBlank { item.name }
                    }
                    Text(
                        cleanName,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp,
                            shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 4f), 18f)
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val chips = listOf(item.type.name) + tags
                    Row(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        chips.take(4).forEach { t ->
                            Text(
                                t,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                                    .border(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f), CircleShape)
                                    .padding(horizontal = 11.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Box(Modifier.padding(top = 16.dp)) {
                        WatchPill(item, pagePos, pageSize, enabled = showing) { onPlay(page, item) }
                    }
                }
            }
        }

        if (items.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp + HERO_FILTER_ROOM),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(items.size) { i ->
                    val active = pager.currentPage == i
                    val width by animateDpAsState(if (active) 20.dp else 6.dp, label = "dot")
                    Box(
                        Modifier.height(4.dp).width(width).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.95f else 0.35f))
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 6.dp)) {
            FilterChips(types, selectedType, onSelectType)
        }
    }
}

/** Frosted glass pill with PrimeBox's press swell. */
@Composable
private fun WatchPill(item: LoadResponse, pagePos: Offset, pageSize: IntSize, enabled: Boolean, onClick: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    val press by animateFloatAsState(
        if (down) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "glassPress"
    )
    var pillPos by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.height(40.dp).width(132.dp)
            .graphicsLayer {
                val s = 1f + 0.12f * press
                scaleX = s
                scaleY = 1f + (s - 1f) * 0.85f
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        down = false
                    }
                }
            }
            .onGloballyPositioned { pillPos = it.positionInRoot() }
            .clip(CircleShape)
            .background(Color(0xFF4A4340).copy(alpha = 0.40f))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pageSize.width > 0) {
            val dx = (pagePos.x - pillPos.x).toInt()
            val dy = (pagePos.y - pillPos.y).toInt()
            val widthDp = with(LocalDensity.current) { pageSize.width.toDp() }
            val heightDp = with(LocalDensity.current) { pageSize.height.toDp() }
            Poster(
                item,
                Modifier.wrapContentSize(unbounded = true, align = Alignment.TopStart)
                    .requiredSize(widthDp, heightDp)
                    .offset { IntOffset(dx, dy) }
                    .blur(20.dp, BlurredEdgeTreatment.Unbounded)
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.20f),
                    0.5f to Color.White.copy(alpha = 0.04f),
                    1f to Color.Black.copy(alpha = 0.16f)
                )
            )
        )
        Box(Modifier.matchParentSize().border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape))
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Image(
                painterResource(R.drawable.ic_baseline_play_arrow_24),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("WATCH", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)
        }
    }
}

/** The artwork, loaded with the extension's own headers. */
@Composable
private fun Poster(
    item: LoadResponse,
    modifier: Modifier,
    crossfadeMillis: Int = 0,
    alignment: Alignment = Alignment.TopCenter,
) {
    val context = LocalContext.current
    val url = item.backgroundPosterUrl ?: item.posterUrl
    val request = remember(url, item.posterHeaders, crossfadeMillis) {
        ImageRequest.Builder(context)
            .data(url)
            .httpHeaders(
                NetworkHeaders.Builder().also { builder ->
                    builder["User-Agent"] = USER_AGENT
                    item.posterHeaders?.forEach { (key, value) -> builder[key] = value }
                }.build()
            )
            .crossfade(crossfadeMillis)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = item.name,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    )
}

@Composable
private fun FilterChips(types: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (types.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = scheme.surfaceContainerHigh.copy(alpha = 0.5f),
        labelColor = scheme.onSurface,
        selectedContainerColor = scheme.secondaryContainer,
        selectedLabelColor = scheme.onSecondaryContainer,
        selectedLeadingIconColor = scheme.onSecondaryContainer
    )
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        (listOf<String?>(null) + types).forEach { type ->
            val isSelected = type == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(type) },
                label = { Text(type ?: "All") },
                leadingIcon = if (isSelected) {
                    {
                        Image(
                            painterResource(R.drawable.ic_baseline_check_24),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(scheme.onSecondaryContainer),
                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                        )
                    }
                } else null,
                shape = CircleShape,
                colors = chipColors
            )
        }
    }
}
