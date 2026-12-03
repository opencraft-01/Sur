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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.primebox.data.DevLog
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
    val file = runCatching { if (url.startsWith("/")) File(url) else File(java.net.URI(url)) }.getOrNull() ?: return MimeTypes.VIDEO_MP4
    val head = ByteArray(16)
    val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(-1)
    if (n < 8) return MimeTypes.VIDEO_MP4
    val text = String(head, Charsets.ISO_8859_1)
    return when {
        text.startsWith("#EXTM3U") -> MimeTypes.APPLICATION_M3U8
        head[0] == 0x47.toByte() -> MimeTypes.VIDEO_MP2T
        head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() -> MimeTypes.VIDEO_MATROSKA
        text.substring(4, 8) == "ftyp" -> MimeTypes.VIDEO_MP4
        text.startsWith("RIFF") -> MimeTypes.VIDEO_AVI
        else -> MimeTypes.VIDEO_MP4
    }
}

private fun hex(b: ByteArray, n: Int) = b.take(n).joinToString(" ") { "%02X".format(it) }

/** Everything the log needs to know about the thing we are about to play. */
private fun describeSource(url: String, type: String?, referer: String?, headers: Map<String, String>) {
    val local = url.startsWith("file://") || url.startsWith("/")
    if (local) {
        val f = runCatching { if (url.startsWith("/")) File(url) else File(java.net.URI(url)) }.getOrNull()
        if (f == null || !f.exists()) {
            DevLog.log("PLAYER", "local file MISSING: ${f?.absolutePath ?: url}")
        } else {
            val head = ByteArray(16)
            val n = runCatching { f.inputStream().use { it.read(head) } }.getOrDefault(-1)
            DevLog.log(
                "PLAYER",
                "local file ${f.name}  ${f.length() / 1048576} MB  canRead=${f.canRead()}  first bytes: ${if (n > 0) hex(head, n) else "unreadable"}  mime=${sniffMime(url)}"
            )
            DevLog.log("PLAYER", "free storage ${f.parentFile?.usableSpace?.div(1048576)} MB")
        }
    } else {
        val u = runCatching { Uri.parse(url) }.getOrNull()
        DevLog.log("PLAYER", "stream host=${u?.host} path=${u?.path?.take(80)} type=${type ?: "unknown"}")
        DevLog.log("PLAYER", "referer=${if (referer.isNullOrBlank()) "none" else Uri.parse(referer).host}  header keys=${headers.keys}")
    }
}

/** A readable explanation for the most common ExoPlayer error codes. */
private fun explain(e: PlaybackException): String {
    val cause = generateSequence<Throwable>(e) { it.cause }.toList()
    val http = cause.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val hint = when {
        http != null -> when (http.responseCode) {
            401, 403 -> "The server refused access (HTTP ${http.responseCode}). The link probably needs other headers or has expired — pick another source."
            404, 410 -> "The file was not found (HTTP ${http.responseCode}). The link has expired or was removed."
            416 -> "The server rejected the range request (HTTP 416) — usually a very large file the server cannot seek in."
            429 -> "Too many requests (HTTP 429). Wait a moment and retry."
            in 500..599 -> "The video server had an error (HTTP ${http.responseCode}). Try again or choose another source."
            else -> "HTTP ${http.responseCode} from the server."
        }
        e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Could not reach the video server (connection failed or timed out)."
        e.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The file does not exist any more."
        e.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "The app is not allowed to read this file."
        e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
            "This phone could not decode the video (codec / resolution too heavy, e.g. HEVC 10-bit, 4K or 8K)."
        e.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "The video format is not supported on this phone."
        e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            e.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
            "The file is damaged, incomplete or is not a video (a download that was cut short, or an HTML error page)."
        e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "The stream moved on; retry."
        else -> "The source may be offline or blocked."
    }
    val root = cause.last()
    val rootText = if (root !== e) "\n${root.javaClass.simpleName}: ${root.message?.take(160)}" else ""
    return "Playback failed\n${e.errorCodeName} (${e.errorCode})\n$hint$rootText"
}

@Composable
fun PlayerScreen(
    url: String,
    referer: String?,
    title: String,
    source: String,
    headers: Map<String, String>,
    type: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var retryTick by remember(url) { mutableIntStateOf(0) }
    // automatic retries (the first one switches to software decoders)
    var autoRetries by remember(url) { mutableIntStateOf(0) }

    LaunchedEffect(url) {
        DevLog.log("PLAYER", "open \"$title\" from $source")
        describeSource(url, type, referer, headers)
    }

    val player = remember(url, retryTick) {
        // a downloaded file must be opened as a plain local file: network headers on a
        // file:// uri make ExoPlayer fail with ERROR_CODE_IO_UNSPECIFIED
        val isLocalFile = url.startsWith("file://") || url.startsWith("/") || url.startsWith("content://")
        val requestHeaders = HashMap(if (isLocalFile) emptyMap() else headers)
        if (!referer.isNullOrBlank()) requestHeaders["Referer"] = referer
        // an HTTP-only source cannot open a file:// uri, so downloaded files use the
        // default source that understands files, content:// and assets
        val factory: androidx.media3.datasource.DataSource.Factory =
            if (isLocalFile) {
                androidx.media3.datasource.DefaultDataSource.Factory(context)
            } else {
                DefaultHttpDataSource.Factory()
                    .setUserAgent(UA)
                    .setDefaultRequestProperties(requestHeaders)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(30_000)
                    .setReadTimeoutMs(30_000)
            }
        // downloaded files arrive as plain paths
        val uri = when {
            url.contains("://") -> Uri.parse(url)
            url.startsWith("/") -> Uri.fromFile(File(url))
            else -> Uri.parse(url)
        }
        // from the second attempt on prefer software decoders: they play HEVC / 10-bit that
        // a weak hardware decoder refuses
        val software = retryTick > 0
        val selector = MediaCodecSelector { mime, secure, tunneling ->
            val all = MediaCodecUtil.getDecoderInfos(mime, secure, tunneling)
            if (software) all.sortedBy { if (it.softwareOnly) 0 else 1 } else all
        }
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(selector)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        // a big file must not be buffered whole: bounded buffers, no time-over-size priority
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 120_000, 2_500, 5_000)
            .build()
        DevLog.log("PLAYER", "building player (attempt ${retryTick + 1}, ${if (software) "software-first decoders" else "default decoders"})")
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                val builder = MediaItem.Builder().setUri(uri)
                val mime: String? = when {
                    isLocalFile -> if (retryTick == 0) sniffMime(url) else null
                    type.equals("M3U8", true) -> MimeTypes.APPLICATION_M3U8
                    type.equals("DASH", true) -> MimeTypes.APPLICATION_MPD
                    else -> null
                }
                if (mime != null) builder.setMimeType(mime)
                DevLog.log("PLAYER", "media item mime=${mime ?: "auto"}")
                setMediaItem(builder.build())
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                DevLog.logError("PLAYER", "ERROR ${e.errorCodeName} (${e.errorCode})", e)
                if (autoRetries < 2) {
                    autoRetries++
                    DevLog.log("PLAYER", "auto retry $autoRetries/2")
                    retryTick++
                } else {
                    error = explain(e)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                val name = when (state) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "?"
                }
                DevLog.log("PLAYER", "state $name  pos=${player.currentPosition / 1000}s  dur=${if (player.duration > 0) "${player.duration / 1000}s" else "unknown"}")
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                DevLog.log("PLAYER", if (isPlaying) "playing" else "paused / stopped")
            }

            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                DevLog.log("PLAYER", "video size ${size.width}x${size.height}")
            }
        }
        val analytics = object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) {
                DevLog.log("PLAYER", "video decoder $decoderName (${initializationDurationMs} ms)")
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) {
                DevLog.log("PLAYER", "audio decoder $decoderName")
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime, format: androidx.media3.common.Format, decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                DevLog.log("PLAYER", "video format ${format.sampleMimeType} ${format.width}x${format.height} codecs=${format.codecs} ${format.bitrate / 1000} kbps")
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime, format: androidx.media3.common.Format, decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                DevLog.log("PLAYER", "audio format ${format.sampleMimeType} ${format.channelCount}ch ${format.sampleRate} Hz")
            }

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                DevLog.log("PLAYER", "load error on ${loadEventInfo.uri.host}${loadEventInfo.uri.path?.takeLast(40)}: ${error.javaClass.simpleName} ${error.message?.take(120)}")
            }

            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                if (droppedFrames > 20) DevLog.log("PLAYER", "dropped $droppedFrames frames in ${elapsedMs} ms (decoder too slow)")
            }
        }
        player.addListener(listener)
        player.addAnalyticsListener(analytics)
        onDispose {
            DevLog.log("PLAYER", "release player")
            player.removeListener(listener)
            player.removeAnalyticsListener(analytics)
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

    // keep picture in picture armed while the video is playing, so leaving the app
    // (home button or back) shrinks it to the mini player
    LaunchedEffect(player) {
        val activity = context as? android.app.Activity ?: return@LaunchedEffect
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            runCatching {
                activity.setPictureInPictureParams(
                    android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(android.util.Rational(16, 9))
                        .build()
                )
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val listener = object : androidx.media3.common.Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    runCatching {
                        val reallyPlaying = isPlaying &&
                            player.playerError == null && player.duration > 0
                        activity.setPictureInPictureParams(
                            android.app.PictureInPictureParams.Builder()
                                .setAspectRatio(android.util.Rational(16, 9))
                                .setAutoEnterEnabled(reallyPlaying)
                                .build()
                        )
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    // a broken file must not leave picture in picture armed
                    runCatching {
                        activity.setPictureInPictureParams(
                            android.app.PictureInPictureParams.Builder()
                                .setAspectRatio(android.util.Rational(16, 9))
                                .setAutoEnterEnabled(false)
                                .build()
                        )
                    }
                }
            }
            player.addListener(listener)
        }
    }

    // system back exits fullscreen first
    BackHandler {
        val activity = context as? android.app.Activity
        val playing = runCatching {
            // only a video that is actually running may shrink into the mini player;
            // a failed or empty stream must simply close
            player.playerError == null &&
                player.isPlaying &&
                player.playbackState == androidx.media3.common.Player.STATE_READY &&
                player.duration > 0
        }.getOrDefault(false)
        val pip = activity != null && playing && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
        if (pip) {
            runCatching {
                activity!!.enterPictureInPictureMode(
                    android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(android.util.Rational(16, 9))
                        .build()
                )
            }
        } else {
            val activity = context as? android.app.Activity
            if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                runCatching {
                    activity.setPictureInPictureParams(
                        android.app.PictureInPictureParams.Builder()
                            .setAspectRatio(android.util.Rational(16, 9))
                            .setAutoEnterEnabled(false)
                            .build()
                    )
                }
            }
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
                        Text("Full details: Settings → Developer log", color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { DevLog.log("PLAYER", "manual retry"); error = null; autoRetries = 0; retryTick++ }) { Text("Retry") }
                            OutlinedButton(onClick = { if (fullscreen) fullscreen = false; onBack() }) { Text("Choose another source") }
                            // some phone files are in a container the built-in player cannot parse;
                            // hand them to the system player instead of leaving a dead screen
                            val localFile = url.startsWith("file://") || url.startsWith("/") || url.startsWith("content://")
                            if (localFile) {
                                OutlinedButton(onClick = {
                                    runCatching {
                                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                            setDataAndType(Uri.parse(url), "video/*")
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    }
                                }) { Text("Open with…") }
                            }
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
