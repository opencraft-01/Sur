@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.primebox.compose

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.ui.draw.blur
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.layout.onSizeChanged
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.combinedClickable
import android.widget.Toast
import androidx.compose.material.icons.filled.VideoLibrary
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.data.Downloader
import com.primebox.data.Store
import java.io.File

@Composable
fun LibraryScreen(
    listState: LazyListState = rememberLazyListState(),
    onOpenDetail: (url: String, name: String, poster: String?, api: String?) -> Unit,
    onPlayLocal: (File, String) -> Unit,
    onPlayUri: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val downloads by Downloader.items.collectAsStateWithLifecycle()
    var history by remember { mutableStateOf(Store.history()) }
    var tab by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<Downloader.Item?>(null) }
    var menuFor by remember { mutableStateOf<Downloader.Item?>(null) }
    var deviceVideos by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var deviceAsked by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf<String?>(null) }
    val deviceScope = androidx.compose.runtime.rememberCoroutineScope()
    // any downloaded title whose thumbnail was never saved (it was offline) gets it now
    val posterUrls = downloads.map { it.poster }
    LaunchedEffect(posterUrls) { com.primebox.data.PosterStore.ensureAll(context, posterUrls) }

    fun loadDeviceVideos() {
        deviceVideos = com.primebox.data.LocalVideos.scan(context)
    }

    val videoPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { loadDeviceVideos() }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDeleteGroup by remember { mutableStateOf<DlEntry.Series?>(null) }
    var legacyGroup by remember { mutableStateOf<DlEntry.Series?>(null) }

    val glassState = rememberGlassState()
    var headerPx by remember { mutableIntStateOf(0) }
    val headerDp = with(androidx.compose.ui.platform.LocalDensity.current) { headerPx.toDp() }
    Box(Modifier.fillMaxSize()) {
GlassPage(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().glassSource(glassState)) {
        if (tab == 2) {
            LaunchedEffect(Unit) {
                if (!deviceAsked) {
                    deviceAsked = true
                    val needed = if (android.os.Build.VERSION.SDK_INT >= 33)
                        arrayOf(android.Manifest.permission.READ_MEDIA_VIDEO)
                    else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    val granted = needed.all {
                        androidx.core.content.ContextCompat.checkSelfPermission(context, it) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    }
                    if (granted) loadDeviceVideos() else videoPermission.launch(needed)
                }
            }
            if (deviceVideos.isEmpty()) {
                EmptyState(
                    modifier = Modifier.padding(top = headerDp),
                    icon = Icons.Filled.VideoLibrary,
                    title = "No videos found",
                    body = "Allow storage access to list videos saved on this phone"
                )
            } else {
                LazyColumn(
                    state = rememberLazyListState(),
                    contentPadding = PaddingValues(top = headerDp, bottom = 16.dp + LocalBarInset.current)
                ) {
                    items(deviceVideos) { (uri, name) ->
                        androidx.compose.material3.ListItem(
                            headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(if (preparing == name) "Preparing…" else "Tap to play")
                            },
                            leadingContent = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable {
                                if (preparing != null) return@clickable
                                preparing = name
                                deviceScope.launch {
                                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        com.primebox.data.LocalVideos.materialize(context, uri, name)
                                    }
                                    preparing = null
                                    if (file != null) onPlayLocal(file, name) else onPlayUri(uri, name)
                                }
                            }
                        )
                    }
                }
            }
        }
        if (tab == 0) {
            if (downloads.isEmpty()) {
                EmptyState(
                    modifier = Modifier.padding(top = headerDp),
                    icon = Icons.Filled.Download,
                    title = "Nothing downloaded yet",
                    body = "Open a title, load its sources and tap the download icon."
                )
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(top = headerDp, bottom = 16.dp + LocalBarInset.current)) {
                    // downloading episodes are rows; finished episodes of one series are one card
                    // sorol list: je je download kora hoyeche, protita alada row
                    itemsIndexed(downloads) { _, item ->
                        Column(Modifier.animateItem()) {
                        DownloadRow(
                            item = item,
                            onClick = {
                                val path = item.filePath
                                if (path != null && File(path).exists()) {
                                    // play what is on the disk, whatever the stored state says
                                    onPlayLocal(File(path), item.title)
                                } else if (item.state == Downloader.State.DONE) {
                                    com.primebox.data.DevLog.log("DL", "file missing for ${item.title}: $path")
                                } else if (item.state == Downloader.State.FAILED) {
                                    Downloader.start(context, item)
                                }
                            },
                            onDelete = { pendingDelete = item },
                            onLongPress = { menuFor = item },
                            onTogglePause = {
                                if (item.state == Downloader.State.PAUSED) Downloader.start(context, item)
                                else Downloader.pause(item)
                            }
                        )
                        }
                    }
                }
            }
        } else {
            if (history.isEmpty()) {
                EmptyState(
                    modifier = Modifier.padding(top = headerDp),
                    icon = Icons.Filled.History,
                    title = "No history",
                    body = "Watch something and it shows up here."
                )
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(top = headerDp, bottom = 16.dp + LocalBarInset.current)) {
                    items(history) { entry ->
                        Row(
                            Modifier.padding(horizontal = 24.dp, vertical = 6.dp).fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { onOpenDetail(entry.url, entry.title, entry.poster, entry.provider) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PosterArt(
                                entry.poster, entry.title,
                                Modifier.size(width = 56.dp, height = 80.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
                                showTitleFallback = false
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    fontSize = 16.sp, lineHeight = 20.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                )
                                Text(
                                    DateUtils.getRelativeTimeSpanString(entry.time).toString(),
                                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
    Column(
        Modifier.align(androidx.compose.ui.Alignment.TopStart).fillMaxWidth()
            .onSizeChanged { headerPx = it.height }
            .glassBar(glassState)
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBarsIgnoringVisibility)
                .padding(start = 24.dp, end = 16.dp, top = 18.dp)
                .height(62.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(
                "Library",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    fontSize = 34.sp
                ),
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            if (tab == 1 && history.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear history")
                }
            }
        }
        FlowConnectedToggleGroup(
            options = listOf(
                FlowToggleOption(0, "Downloads (${downloads.size})", Icons.Filled.Download),
                FlowToggleOption(1, "History (${history.size})", Icons.Filled.History),
                FlowToggleOption(2, "Device", Icons.Filled.VideoLibrary)
            ),
            selected = tab,
            onSelected = { tab = it },
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
        )

    }
    }

    // long press on a download: play, save to gallery, share, delete
    menuFor?.let { opened ->
        // the popup shows the live state of the download, not the snapshot taken at the long press
        val item = downloads.firstOrNull { it.id == opened.id } ?: opened
        DownloadActionsDialog(
            item = item,
            onDismiss = { menuFor = null },
            onPlay = {
                menuFor = null
                val path = item.filePath
                if (item.state == Downloader.State.DONE && path != null && File(path).exists()) {
                    onPlayLocal(File(path), item.title)
                } else if (item.state == Downloader.State.FAILED) {
                    Downloader.start(context, item)
                }
            },
            onDelete = {
                menuFor = null
                pendingDelete = item
            }
        )
    }

    // an older download set (no series information saved): its episodes as a list right here
    legacyGroup?.let { group ->
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { legacyGroup = null },
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            GlassWindowBlur()
            Text(
                group.title, fontSize = 22.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 24.dp)) {
                group.items.forEach { stale ->
                    val live = downloads.firstOrNull { it.id == stale.id } ?: return@forEach
                    DownloadRow(
                        item = live,
                        onClick = {
                            val path = live.filePath
                            if (live.state == Downloader.State.DONE && path != null && File(path).exists()) {
                                legacyGroup = null
                                onPlayLocal(File(path), live.title)
                            } else if (live.state == Downloader.State.FAILED) Downloader.start(context, live)
                        },
                        onDelete = { pendingDelete = live },
                        onLongPress = { menuFor = live },
                        onTogglePause = {
                            if (live.state == Downloader.State.PAUSED) Downloader.start(context, live)
                            else Downloader.pause(live)
                        }
                    )
                }
            }
        }
    }

    pendingDeleteGroup?.let { group ->
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { pendingDeleteGroup = null },
            title = { GlassWindowBlur(); Text("Delete all episodes?") },
            text = { Text("All ${group.items.size} downloaded episodes of “${group.title}” will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    group.items.forEach { Downloader.delete(it) }
                    pendingDeleteGroup = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteGroup = null }) { Text("Cancel") } }
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { pendingDelete = null },
            title = { GlassWindowBlur(); Text("Delete download?") },
            text = { Text("“${item.title}” will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    Downloader.delete(item)
                    pendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            containerColor = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            onDismissRequest = { confirmClear = false },
            title = { GlassWindowBlur(); Text("Clear watch history?") },
            confirmButton = {
                TextButton(onClick = {
                    Store.clearHistory()
                    history = Store.history()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Thumb(poster: String?, title: String, landscape: Boolean = false) {
    PosterArt(
        poster, title,
        Modifier.size(width = if (landscape) 118.dp else 52.dp, height = if (landscape) 66.dp else 78.dp)
            .clip(MaterialTheme.shapes.medium),
        showTitleFallback = false
    )
}

@Composable
private fun DownloadRow(
    item: Downloader.Item,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onLongPress: () -> Unit,
    onTogglePause: () -> Unit
) {
    val running = item.state == Downloader.State.RUNNING || item.state == Downloader.State.QUEUED
    val paused = item.state == Downloader.State.PAUSED
    val inProgress = running || paused
    val unknown = item.indeterminate || item.totalBytes <= 0
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    val statusColor = when (item.state) {
        Downloader.State.DONE -> MaterialTheme.colorScheme.primary
        Downloader.State.FAILED -> MaterialTheme.colorScheme.error
        Downloader.State.PAUSED -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .graphicsLayer { scaleX = press.value; scaleY = press.value }
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                interactionSource = interaction, indication = null,
                onClick = onClick, onLongClick = onLongPress
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Tap the picture to stop / carry on. While it downloads the picture sharpens from blurred to clear.
        val sharpness = if (inProgress) (item.progress / 100f).coerceIn(0f, 1f) else 1f
        val blurRadius by androidx.compose.animation.core.animateDpAsState(
            (18f * (1f - sharpness)).dp, androidx.compose.animation.core.tween(600), label = "dlBlur"
        )
        Box(
            Modifier.size(width = 112.dp, height = 68.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .clickable(enabled = inProgress || item.state == Downloader.State.DONE) {
                    // while it downloads the picture stops / carries on; once it is done the picture plays it
                    if (inProgress) onTogglePause() else onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            PosterArt(
                item.poster, item.title,
                Modifier.fillMaxSize().then(
                    if (blurRadius > 0.5.dp && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
                        Modifier.blur(blurRadius, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle)
                    else Modifier
                ),
                showTitleFallback = false
            )
            if (item.state == Downloader.State.DONE) {
                Box(
                    Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
            if (paused) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Stop, contentDescription = "Stopped, tap to resume", tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 16.sp, lineHeight = 20.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Text(
                when (item.state) {
                    Downloader.State.DONE -> buildString {
                        append("Ready to play")
                        if (item.quality > 0) append("  •  ${item.quality}p")
                        val size = item.filePath?.let { File(it).length() } ?: 0L
                        if (size > 0) append("  •  ${bytesLabel(size)}")
                    }
                    Downloader.State.RUNNING ->
                        if (unknown && item.type != "M3U8") "Downloading…" else "Downloading… ${item.progress}%"
                    Downloader.State.FAILED -> "Failed — tap to retry"
                    Downloader.State.QUEUED -> "Queued"
                    Downloader.State.PAUSED -> "Stopped  •  ${item.progress}%  •  tap the picture to continue"
                },
                color = statusColor, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
            if (inProgress) {
                WavyProgress(
                    progress = if (item.state == Downloader.State.QUEUED || (unknown && item.type != "M3U8" && !paused)) null
                    else item.progress / 100f,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    buildString {
                        append(bytesLabel(item.bytes))
                        if (item.totalBytes > 0) append(" / ${bytesLabel(item.totalBytes)}")
                        append("  •  ")
                        append(if (item.speed > 0) bytesLabel(item.speed) + "/s" else "—")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}


/** What the Downloads list shows: a single file, or one card standing for every downloaded episode of a series. */
sealed interface DlEntry {
    val key: String

    data class Single(val item: Downloader.Item) : DlEntry {
        override val key: String get() = item.id
    }

    data class Series(
        val contentUrl: String,
        val title: String,
        val poster: String?,
        val provider: String,
        val items: List<Downloader.Item>,
        /** downloaded by an older build that did not remember the series: grouped by name, opened as a list here */
        val legacy: Boolean = false
    ) : DlEntry {
        override val key: String get() = "series|$contentUrl"
    }
}

/**
 * Episodes with the same detail page fold into one [DlEntry.Series], placed where the first of them sat.
 * Downloads made by older builds carry no series information, so two or more with the same base title
 * (everything before " · ", or the very same title) are folded together by name instead.
 */
private fun groupDownloads(all: List<Downloader.Item>): List<DlEntry> {
    val groups = LinkedHashMap<String, MutableList<Downloader.Item>>()
    val order = ArrayList<Any>()
    val legacyCount = all.filter { it.state == Downloader.State.DONE && (it.contentUrl == null || it.episode == null) }
        .groupingBy { legacyKey(it) }.eachCount()
    val history = Store.history()
    for (item in all) {
        // while an episode is still downloading (or stopped / failed) it stays a row of its own with its progress;
        // once it is on the phone it folds into the series card
        if (item.state != Downloader.State.DONE) { order.add(item); continue }
        val cu = item.contentUrl
        val key: String? = when {
            cu != null && item.episode != null -> cu
            (legacyCount[legacyKey(item)] ?: 0) >= 2 -> "legacy|" + legacyKey(item)
            else -> null
        }
        if (key != null) {
            groups.getOrPut(key) { ArrayList<Downloader.Item>().also { order.add(key) } }.add(item)
        } else order.add(item)
    }
    return order.map { o ->
        if (o is Downloader.Item) DlEntry.Single(o)
        else {
            val list = groups.getValue(o as String)
            val first = list.first()
            val legacy = o.startsWith("legacy|")
            val base = first.contentTitle ?: first.title.substringBefore(" · ")
            // an old download can still reopen its page when the title is in the watch history
            val known = if (legacy) history.firstOrNull { it.title == base && it.provider == first.provider }?.url else null
            DlEntry.Series(
                contentUrl = known ?: o,
                title = base,
                poster = list.firstNotNullOfOrNull { it.poster },
                provider = first.provider,
                items = list.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }, { it.title })),
                legacy = legacy && known == null
            )
        }
    }
}

private fun legacyKey(item: Downloader.Item): String = item.title.substringBefore(" · ").trim().lowercase() + "|" + item.provider

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SeriesGroupRow(group: DlEntry.Series, onClick: () -> Unit, onLongPress: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    val ready = group.items.count { it.state == Downloader.State.DONE }
    val busy = group.items.filter {
        it.state == Downloader.State.RUNNING || it.state == Downloader.State.QUEUED
    }
    val stopped = group.items.count { it.state == Downloader.State.PAUSED }
    val failed = group.items.count { it.state == Downloader.State.FAILED }
    val totalSize = group.items.sumOf { it.filePath?.let { p -> File(p).length() } ?: 0L }
    Row(
        Modifier
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .graphicsLayer { scaleX = press.value; scaleY = press.value }
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongPress)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 112.dp, height = 68.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))) {
            PosterArt(group.poster, group.title, Modifier.fillMaxSize(), showTitleFallback = false)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
            Text(
                "${group.items.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                group.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 16.sp, lineHeight = 20.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Text(
                "${group.items.size} part${if (group.items.size == 1) "" else "s"} downloaded",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
            if (busy.isNotEmpty()) {
                // episodes go one at a time: the one on the wire now, and how many wait behind it
                val running = busy.firstOrNull { it.state == Downloader.State.RUNNING }
                val waiting = busy.count { it.state == Downloader.State.QUEUED }
                Text(
                    "Now: " + (running?.title?.substringAfter(" \u00b7 ", running.title) ?: "starting") +
                        (running?.let { " \u00b7 ${it.progress}%" } ?: "") +
                        (if (waiting > 0) "  \u2022  $waiting waiting" else ""),
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp)
                )
                WavyProgress(
                    progress = (running?.progress ?: 0) / 100f,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Text(
                (if (group.legacy) "Tap to see the episodes" else "Tap to open the full page") + if (totalSize > 0) "  •  ${bytesLabel(totalSize)}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
