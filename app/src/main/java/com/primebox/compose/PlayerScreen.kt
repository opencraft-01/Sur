package com.primebox.compose

import androidx.compose.foundation.border
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.io.File

private const val UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Inline player (YouTube style): opens at the top, the chrome stays visible and
 * fullscreen always has an exit control (plus system back).
 */

/** A downloaded file can carry the wrong extension; read its magic bytes instead. */
private fun sniffMime(url: String): String {
    if (!url.startsWith("file://") && !url.startsWith("/")) return MimeTypes.VIDEO_MP4
    val file = runCatching { java.io.File(java.net.URI(url)) }.getOrNull() ?: return MimeTypes.VIDEO_MP4
    val head = ByteArray(16)
    runCatching { file.inputStream().use { it.read(head) } }
    val text = String(head, Charsets.ISO_8859_1)
    return when {
        text.startsWith("#EXTM3U") -> MimeTypes.APPLICATION_M3U8
        head[0] == 0x47.toByte() -> MimeTypes.VIDEO_MP2T
        head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() -> MimeTypes.VIDEO_MATROSKA
        text.length >= 8 && text.substring(4, 8) == "ftyp" -> MimeTypes.VIDEO_MP4
        else -> MimeTypes.VIDEO_MP4
    }
}

@Composable
fun PlayerScreen(
    url: String,
    referer: String?,
    title: String,
    source: String,
    headers: Map<String, String>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var retryTick by remember(url) { mutableIntStateOf(0) }

    val player = remember(url, retryTick) {
        // a downloaded file must be opened as a plain local file: network headers on a
        // file:// uri make ExoPlayer fail with ERROR_CODE_IO_UNSPECIFIED
        val isLocalFile = url.startsWith("file://") || url.startsWith("/")
        val requestHeaders = HashMap(if (isLocalFile) emptyMap() else headers)
        if (!referer.isNullOrBlank()) requestHeaders["Referer"] = referer
        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(UA)
            .setDefaultRequestProperties(requestHeaders)
            .setAllowCrossProtocolRedirects(true)
        // downloaded files arrive as plain paths
        val uri = when {
            url.contains("://") -> Uri.parse(url)
            url.startsWith("/") -> Uri.fromFile(File(url))
            else -> Uri.parse(url)
        }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .apply {
                // downloaded HLS is one concatenated MPEG-TS file: tell ExoPlayer so it does not have to sniff
                val item = if (uri.toString().endsWith(".ts", ignoreCase = true)) {
                    MediaItem.Builder().setUri(uri).setMimeType(sniffMime(url)).build()
                } else {
                    MediaItem.fromUri(uri)
                }
                setMediaItem(item)
                val resumeFrom = com.primebox.data.Store.position(url)
                if (resumeFrom > 5000L) {
                    // continue where the user left off last time
                    seekTo(resumeFrom)
                    DevLog.log("PLAYER", "resuming at ${resumeFrom / 1000}s")
                }
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        val saver = dragScope.launch {
            while (true) {
                kotlinx.coroutines.delay(5000)
                runCatching {
                    if (player.isPlaying && player.currentPosition > 5000L) {
                        com.primebox.data.Store.savePosition(url, player.currentPosition)
                    }
                }
            }
        }
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "Playback failed (${e.errorCodeName}). The source may be offline or blocked."
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching {
                if (player.currentPosition > 5000L && player.duration > 0 &&
                    player.currentPosition < player.duration - 15000L
                ) {
                    com.primebox.data.Store.savePosition(url, player.currentPosition)
                } else if (player.duration > 0) {
                    // finished (or nearly): start fresh next time
                    com.primebox.data.Store.clearPosition(url)
                }
            }
            saver.cancel()
            player.removeListener(listener)
            player.release()
        }
    }

    // stop playing when the app goes to the background
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // orientation + system bars follow the fullscreen flag
    DisposableEffect(fullscreen) {
        activity?.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    // leaving the player must give the rest of the app its normal orientation and bars back
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // system back exits fullscreen first
    BackHandler {
        val activity = context as? android.app.Activity
        val pip = activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
        if (pip) {
            runCatching {
                activity!!.enterPictureInPictureMode(
                    android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(android.util.Rational(16, 9))
                        .build()
                )
            }
        } else {
            onBack()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (fullscreen) Modifier else Modifier.statusBarsPadding())
    ) {
        Box(if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )

            // always-visible chrome: back + title + fullscreen toggle
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val chip = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                val glassChip = if (LocalGlassMode.current != GlassMode.Off) {
                    Modifier
                        .background(Color.White.copy(alpha = 0.14f), androidx.compose.foundation.shape.CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.32f), androidx.compose.foundation.shape.CircleShape)
                } else Modifier
                IconButton(onClick = { if (fullscreen) fullscreen = false else onBack() }, colors = chip, modifier = glassChip) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { fullscreen = !fullscreen }, colors = chip, modifier = glassChip) {
                    Icon(
                        if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = if (fullscreen) "Exit fullscreen" else "Fullscreen"
                    )
                }
            }

            error?.let { message ->
                Surface(
                    color = Color.Black.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(message, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { error = null; retryTick++ }) { Text("Retry") }
                            OutlinedButton(onClick = { if (fullscreen) fullscreen = false; onBack() }) { Text("Choose another source") }
                        }
                    }
                }
            }
        }

        if (!fullscreen) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp)
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (source.isNotBlank()) {
                    AssistChip(onClick = {}, label = { Text(source) }, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}
