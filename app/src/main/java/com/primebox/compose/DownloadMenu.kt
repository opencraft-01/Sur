@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.primebox.data.DevLog
import com.primebox.data.Downloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where "Save to gallery" stands. */
private sealed interface SaveState {
    data object Idle : SaveState
    data class Saving(val percent: Int) : SaveState
    data class Saved(val where: String) : SaveState
    data class Failed(val reason: String) : SaveState
}

/**
 * The popup of a download (long press): a Material 3 card with a poster, the title and status,
 * and the actions as a segmented group of shaped rows. Everything eases in with a spring.
 */
@Composable
fun DownloadActionsDialog(
    item: Downloader.Item,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(item.filePath) { item.filePath?.let { File(it) } }
    val ready = item.state == Downloader.State.DONE && file != null && file.exists()
    var save by remember { mutableStateOf<SaveState>(SaveState.Idle) }
    val saving = save is SaveState.Saving

    // the card rises and settles with a spring
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f)) }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !saving, dismissOnClickOutside = !saving)
    ) {
        Surface(
            shape = RoundedCornerShape(36.dp),
            color = glassSheetColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val t = enter.value
                    alpha = t.coerceIn(0f, 1f)
                    scaleX = 0.88f + 0.12f * t
                    scaleY = 0.88f + 0.12f * t
                    translationY = (1f - t) * 60f
                }
        ) {
            GlassWindowBlur()
            Column(Modifier.padding(20.dp).animateContentSize(spring(stiffness = 500f))) {
                // ---- header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PosterArt(
                        item.poster, item.title,
                        Modifier.size(width = 64.dp, height = 92.dp).clip(RoundedCornerShape(20.dp)),
                        showTitleFallback = false
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            InfoPill(qualityLabel(item.quality))
                            if (ready) InfoPill(sizeLabel(file!!.length()))
                            else InfoPill(
                                when (item.state) {
                                    Downloader.State.FAILED -> "Failed"
                                    Downloader.State.DONE -> "File missing"
                                    else -> "${item.progress}%"
                                }
                            )
                        }
                    }
                }

                // ---- live download: the number counts up, the wave moves, speed and time left update
                AnimatedVisibility(
                    visible = item.state == Downloader.State.RUNNING || item.state == Downloader.State.QUEUED,
                    enter = expandVertically(spring(0.85f, 400f)) + fadeIn(tween(250)),
                    exit = shrinkVertically(tween(250)) + fadeOut(tween(150))
                ) {
                    LiveDownloadPanel(item)
                }
                if (item.state == Downloader.State.FAILED && !item.error.isNullOrBlank()) {
                    Text(
                        item.error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                Spacer(Modifier.height(18.dp))

                // ---- actions
                val actions = buildList<ActionSpec> {
                    add(
                        ActionSpec(
                            if (item.state == Downloader.State.FAILED) "Retry download" else "Play",
                            if (item.state == Downloader.State.FAILED) "Start the download again" else "Watch in the player",
                            if (item.state == Downloader.State.FAILED) Icons.Filled.Refresh else Icons.Filled.PlayArrow,
                            BadgeShape.Cookie9, Tone.Primary, enabled = ready || item.state == Downloader.State.FAILED
                        ) {
                            onPlay()
                        }
                    )
                    add(
                        ActionSpec(
                            "Save to gallery",
                            "Copy to Movies/PrimeBox on this device",
                            Icons.Filled.SaveAlt,
                            BadgeShape.Clover4, Tone.Tertiary, enabled = ready && !saving
                        ) {
                            val src = file ?: return@ActionSpec
                            save = SaveState.Saving(0)
                            DevLog.log("DL", "save to gallery: \"${item.title}\" ${src.length() / 1048576} MB")
                            scope.launch {
                                save = try {
                                    val where = withContext(Dispatchers.IO) {
                                        saveToGallery(context, src, item.title) { p -> save = SaveState.Saving(p) }
                                    }
                                    DevLog.log("DL", "saved to gallery: $where")
                                    SaveState.Saved(where)
                                } catch (t: Throwable) {
                                    DevLog.logError("DL", "save to gallery failed", t)
                                    SaveState.Failed(t.message ?: t.javaClass.simpleName)
                                }
                            }
                        }
                    )
                    add(
                        ActionSpec(
                            "Share", "Send the file to another app", Icons.Filled.Share,
                            BadgeShape.Flower, Tone.Secondary, enabled = ready && !saving
                        ) {
                            val src = file ?: return@ActionSpec
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", src)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, item.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                onDismiss()
                            }.onFailure {
                                Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    add(
                        ActionSpec(
                            "Delete", "Remove it from this device", Icons.Filled.Delete,
                            BadgeShape.SoftBurst, Tone.Error, enabled = !saving
                        ) { onDelete() }
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    actions.forEachIndexed { i, a -> ActionRow(a, i, actions.size) }
                }

                // ---- save status
                AnimatedContent(
                    targetState = save,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                    label = "saveState"
                ) { st ->
                    when (st) {
                        SaveState.Idle -> Spacer(Modifier.height(0.dp))
                        is SaveState.Saving -> Column(Modifier.padding(top = 14.dp)) {
                            Text("Saving to your gallery… ${st.percent}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { st.percent / 100f },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                        }
                        is SaveState.Saved -> Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Saved to ${st.where}", style = MaterialTheme.typography.bodyMedium)
                        }
                        is SaveState.Failed -> Text(
                            "Could not save: ${st.reason}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 14.dp)
                        )
                    }
                }

                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, enabled = !saving) { Text("Close") }
                }
            }
        }
    }
}

/** The running download as a living card: counting percent, moving wave, pulsing speed dot. */
@Composable
private fun LiveDownloadPanel(item: Downloader.Item) {
    val unknown = item.indeterminate || item.totalBytes <= 0L
    val target = if (unknown) 0f else (item.bytes.toFloat() / item.totalBytes).coerceIn(0f, 1f)
    // the bar and the number glide to each new value instead of jumping
    val shown by animateFloatAsState(target, tween(600, easing = LinearEasing), label = "liveProgress")
    val bytesShown by animateFloatAsState(item.bytes.toFloat(), tween(600, easing = LinearEasing), label = "liveBytes")
    val queued = item.state == Downloader.State.QUEUED

    val pulse = rememberInfiniteTransition(label = "pulse")
    val dot by pulse.animateFloat(
        0.35f, 1f,
        infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dot"
    )

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (queued) "Waiting…" else if (unknown) "Downloading" else "${(shown * 100f).toInt()}%",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(9.dp).graphicsLayer { alpha = dot; scaleX = 0.8f + 0.4f * dot; scaleY = 0.8f + 0.4f * dot }
                        .background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (item.speed > 0) "${sizeLabel(item.speed)}/s" else "—",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(12.dp))
            WavyProgress(if (queued || unknown) null else shown)
            Spacer(Modifier.height(10.dp))
            Row {
                Text(
                    buildString {
                        append(sizeLabel(bytesShown.toLong()))
                        if (!unknown) append(" / ${sizeLabel(item.totalBytes)}")
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.weight(1f))
                if (!unknown && item.speed > 0) {
                    val left = ((item.totalBytes - item.bytes) / item.speed).coerceAtLeast(0)
                    Text(
                        "${etaLabel(left)} left",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

private fun etaLabel(seconds: Long): String = when {
    seconds >= 3600 -> "%dh %02dm".format(seconds / 3600, (seconds % 3600) / 60)
    seconds >= 60 -> "%dm %02ds".format(seconds / 60, seconds % 60)
    else -> "${seconds}s"
}

private class ActionSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val shape: BadgeShape,
    val tone: Tone,
    val enabled: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun InfoPill(text: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun ActionRow(a: ActionSpec, index: Int, count: Int) {
    // each row slides in a little after the one above it
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L + index * 55L)
        appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f))
    }
    val shape = segmentShape(index, count, outer = 26.dp, inner = 6.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear.value.coerceIn(0f, 1f)
                translationY = (1f - appear.value) * 40f
            }
            .clip(shape)
            .clickable(enabled = a.enabled, onClick = a.onClick)
    ) {
        Row(
            Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .graphicsLayer { alpha = if (a.enabled) 1f else 0.38f },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp).background(a.tone.container(), a.shape.asShape()),
                contentAlignment = Alignment.Center
            ) {
                Icon(a.icon, contentDescription = null, tint = a.tone.onContainer(), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(a.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun sizeLabel(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1L shl 20 -> "%d MB".format(bytes / (1024 * 1024))
    else -> "%d KB".format(bytes / 1024)
}

/**
 * Copies a finished download into the public Movies/PrimeBox folder so the gallery and other apps
 * see it. Returns a short description of where it went. Runs on an IO thread.
 */
private fun saveToGallery(context: Context, src: File, title: String, onProgress: (Int) -> Unit): String {
    val ext = src.extension.ifBlank { "mp4" }
    val safe = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(90).ifBlank { "PrimeBox video" }
    val name = "$safe.$ext"
    val mime = when (ext.lowercase()) {
        "ts" -> "video/mp2t"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        else -> "video/mp4"
    }
    val total = src.length().coerceAtLeast(1L)

    fun copy(out: java.io.OutputStream) {
        src.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            var done = 0L
            var last = -1
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                done += n
                val p = (done * 100 / total).toInt()
                if (p != last) { last = p; onProgress(p) }
            }
            out.flush()
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/PrimeBox")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw java.io.IOException("the gallery refused the new file")
        try {
            resolver.openOutputStream(uri)?.use { copy(it) } ?: throw java.io.IOException("could not open the gallery file")
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return "Movies/PrimeBox"
    }

    @Suppress("DEPRECATION")
    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "PrimeBox")
    if (!dir.exists() && !dir.mkdirs()) throw java.io.IOException("cannot create ${dir.absolutePath}")
    var target = File(dir, name)
    var i = 1
    while (target.exists()) { target = File(dir, "$safe ($i).$ext"); i++ }
    target.outputStream().use { copy(it) }
    android.media.MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
    return "Movies/PrimeBox"
}
