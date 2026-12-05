package com.primebox.compose

import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import com.primebox.data.Card as MediaCard
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.mutableFloatStateOf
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
import android.os.Build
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
    onOpenDetail: ((MediaCard) -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    // fullscreen = landscape; portraitFull = the video fills the portrait screen (for tall videos)
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var portraitFull by rememberSaveable { mutableStateOf(false) }
    var videoPortrait by rememberSaveable { mutableStateOf(false) }
    // the inline player is as tall as the video itself, so there is no black bar above or below it
    var videoAspect by rememberSaveable { mutableFloatStateOf(16f / 9f) }
    // the screen follows the video once, when its size is first known (the user can still rotate)
    var orientationApplied by rememberSaveable(url) { mutableStateOf(false) }
    // where the video sits on screen, so the system can animate it into the picture-in-picture popup
    val videoRect = remember { arrayOfNulls<android.graphics.Rect>(1) }
    // drag-down-to-close: the whole page follows the finger, then either settles back or leaves
    val dragScope = rememberCoroutineScope()
    val dragY = remember { Animatable(0f) }
    val density = LocalDensity.current
    // Crop / Fit / Stretch, like the reference player
    var resizeMode by rememberSaveable { mutableIntStateOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var seekHint by remember(url) { mutableStateOf<String?>(null) }
    var retryTick by remember(url) { mutableIntStateOf(0) }
    // automatic retries (the first one switches to software decoders)
    var autoRetries by remember(url) { mutableIntStateOf(0) }

    LaunchedEffect(url) {
        DevLog.log("PLAYER", "open \"$title\"")
        // file probing off the main thread, and not while the screen is still rising
        kotlinx.coroutines.delay(500)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { describeSource(url, type, referer, headers) }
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
                // keep the CPU / Wi-Fi awake while a video plays (the screen is kept on separately)
                setWakeMode(if (isLocalFile) androidx.media3.common.C.WAKE_MODE_LOCAL else androidx.media3.common.C.WAKE_MODE_NETWORK)
            }
    }

    // The film is loaded only after the screen has finished rising, and the file sniffing happens off
    // the main thread. Opening a big downloaded file used to read it, build the decoders and start
    // playback inside the very first frames of the animation, which is what made it stutter.
    LaunchedEffect(player) {
        val isLocalFile = url.startsWith("file://") || url.startsWith("/") || url.startsWith("content://")
        val uri = when {
            url.contains("://") -> Uri.parse(url)
            url.startsWith("/") -> Uri.fromFile(File(url))
            else -> Uri.parse(url)
        }
        if (retryTick == 0) kotlinx.coroutines.delay(480)
        val mime: String? = when {
            isLocalFile -> if (retryTick == 0) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { sniffMime(url) } else null
            type.equals("M3U8", true) -> MimeTypes.APPLICATION_M3U8
            type.equals("DASH", true) -> MimeTypes.APPLICATION_MPD
            else -> null
        }
        val builder = MediaItem.Builder().setUri(uri)
        if (mime != null) builder.setMimeType(mime)
        DevLog.log("PLAYER", "media item mime=${mime ?: "auto"}")
        player.setMediaItem(builder.build())
        val resumeFrom = com.primebox.data.Store.position(url)
        if (resumeFrom > 5000L) {
            player.seekTo(resumeFrom)
            DevLog.log("PLAYER", "resuming at ${resumeFrom / 1000}s")
        }
        player.prepare()
        player.playWhenReady = true
    }

    DisposableEffect(player) {
        val positionSaver = dragScope.launch {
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
                if (size.width > 0 && size.height > 0) {
                    videoAspect = (size.width * size.pixelWidthHeightRatio / size.height).coerceIn(1f, 2.6f)
                    val tall = size.width * size.pixelWidthHeightRatio < size.height
                    videoPortrait = tall
                    if (!orientationApplied) {
                        orientationApplied = true
                        // a wide video turns the phone to landscape, a tall one fills the portrait screen
                        if (tall) { portraitFull = true; fullscreen = false } else { fullscreen = true; portraitFull = false }
                        DevLog.log("PLAYER", "auto screen: ${if (tall) "portrait fullscreen" else "landscape fullscreen"}")
                    }
                }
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
            // remember where the user stopped so the next open resumes there
            runCatching {
                val pos = player.currentPosition
                val dur = player.duration
                if (pos > 5000L && dur > 0 && pos < dur - 15000L) {
                    com.primebox.data.Store.savePosition(url, pos)
                    DevLog.log("PLAYER", "saved position ${pos / 1000}s")
                } else if (dur > 0) {
                    com.primebox.data.Store.clearPosition(url)
                }
            }
            positionSaver.cancel()
            player.removeListener(listener)
            player.removeAnalyticsListener(analytics)
            player.release()
        }
    }

    // the screen must never dim or turn off in the middle of a movie
    DisposableEffect(activity) {
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        DevLog.log("PLAYER", "screen kept on while playing")
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun pipRatio(): android.util.Rational = runCatching {
        val size = player.videoSize
        if (size.width > 0 && size.height > 0) android.util.Rational(size.width, size.height)
        else android.util.Rational(16, 9)
    }.getOrDefault(android.util.Rational(16, 9))

    // stop playing when the app goes to the background
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_PAUSE) {
                val activity = context as? android.app.Activity
                val inPip = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
                    activity?.isInPictureInPictureMode == true
                // the mini player is a background state: pausing here killed the video
                if (!inPip) player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // orientation + system bars follow the fullscreen flag
    DisposableEffect(fullscreen, portraitFull) {
        activity?.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = false
            if (fullscreen || portraitFull) {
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
        val lightBefore = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars } ?: false
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                val c = WindowCompat.getInsetsController(window, window.decorView)
                c.show(WindowInsetsCompat.Type.systemBars())
                c.isAppearanceLightStatusBars = lightBefore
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
                        .setAspectRatio(pipRatio())
                        .apply { videoRect[0]?.let { setSourceRectHint(it) } }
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
                                .setAspectRatio(pipRatio())
                        .apply { videoRect[0]?.let { setSourceRectHint(it) } }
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
                                .setAspectRatio(pipRatio())
                        .apply { videoRect[0]?.let { setSourceRectHint(it) } }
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
        if (fullscreen) {
            fullscreen = false
            portraitFull = videoPortrait
            return@BackHandler
        }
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
                        .setAspectRatio(pipRatio())
                        .apply { videoRect[0]?.let { setSourceRectHint(it) } }
                        .build()
                )
            }
        } else {
            val activity = context as? android.app.Activity
            if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                runCatching {
                    activity.setPictureInPictureParams(
                        android.app.PictureInPictureParams.Builder()
                            .setAspectRatio(pipRatio())
                            .apply { videoRect[0]?.let { setSourceRectHint(it) } }
                            .setAutoEnterEnabled(false)
                            .build()
                    )
                }
            }
            onBack()
        }
    }

    val closePx = with(density) { 120.dp.toPx() }
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val d = dragY.value
                val f = (d / 900f).coerceIn(0f, 1f)
                translationY = d
                val sc = 1f - 0.1f * f
                scaleX = sc
                scaleY = sc
                alpha = 1f - 0.45f * f
                if (d > 1f) {
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp * f.coerceAtLeast(0.15f) * 4f)
                    clip = true
                }
            }
            .background(Color.Black)
            .pointerInput(fullscreen) {
                if (!fullscreen && !portraitFull) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, delta ->
                            change.consume()
                            dragScope.launch { dragY.snapTo((dragY.value + delta).coerceAtLeast(0f)) }
                        },
                        onDragEnd = {
                            dragScope.launch {
                                if (dragY.value > closePx) {
                                    DevLog.log("PLAYER", "closed by drag down")
                                    onBack()
                                } else {
                                    dragY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 420f))
                                }
                            }
                        },
                        onDragCancel = { dragScope.launch { dragY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 420f)) } }
                    )
                }
            }
            // no status-bar padding: the video starts at the very top and the controls make room for the bar
    ) {
        // Portrait, inline: the film sits under the status bar and its own colours spill into the
        // bands above and below it (a blurred, dimmed copy of the picture), so there are no black bars.
        val inlineMode = !fullscreen && !portraitFull
        var pvRef by remember { mutableStateOf<PlayerView?>(null) }
        Box(if (inlineMode) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
            if (inlineMode) {
                AmbientBackdrop(
                    pvRef,
                    topBand = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    bottomBand = 24.dp,
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                if (inlineMode) Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                else Modifier.fillMaxSize()
            ) {
            Box(
                (if (fullscreen || portraitFull) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    .onGloballyPositioned { c ->
                        val b = c.boundsInWindow()
                        if (b.width > 0f && b.height > 0f) {
                            videoRect[0] = android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                        }
                    }
            ) {
                val videoHaze = rememberGlassState()
                AndroidView(
                    factory = { ctx ->
                        // inflated so the surface is a TextureView, which Haze can blur (a SurfaceView can't be sampled)
                        (android.view.LayoutInflater.from(ctx).inflate(com.primebox.R.layout.player_view_texture, null) as PlayerView).apply {
                            // the controls are our own Material 3 ones (PlayerControls)
                            useController = false
                            keepScreenOn = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            pvRef = this
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = {
                        it.player = player
                        it.resizeMode = if (fullscreen) resizeMode else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    },
                    modifier = Modifier.fillMaxSize()
                        .glassSource(videoHaze)
                        // the picture dissolves into the shade around it at its top and bottom edge, so
                        // there is no line where the film stops and the page starts
                        .then(if (inlineMode) Modifier.edgeFeather(top = 14.dp, bottom = 40.dp) else Modifier)
                )

                if (error == null) {
                  androidx.compose.runtime.CompositionLocalProvider(
                    LocalVideoHaze provides videoHaze
                  ) {
                    PlayerControls(
                        player = player,
                        title = title,
                        fullscreen = fullscreen,
                        allowResize = fullscreen,
                        resizeMode = resizeMode,
                        onResizeMode = { resizeMode = it },
                        onBack = {
                            if (fullscreen) { fullscreen = false; portraitFull = videoPortrait } else onBack()
                        },
                        onToggleFullscreen = {
                            if (fullscreen) {
                                // leaving landscape: a tall video goes back to filling the portrait screen
                                fullscreen = false
                                portraitFull = videoPortrait
                            } else {
                                portraitFull = false
                                fullscreen = true
                            }
                        }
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

            if (inlineMode) Spacer(Modifier.height(24.dp))
            }
        }
        if (!fullscreen) {
            val shelves = remember { homeShelves() }
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (source.isNotBlank()) {
                            AssistChip(onClick = {}, label = { Text(source) }, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
                // the same shelves as Home (trending first): pick one to leave the film for its page
                if (onOpenDetail != null) {
                    items(shelves.size) { i ->
                        val row = shelves[i]
                        Column {
                            SectionHeader(row.name)
                            androidx.compose.foundation.lazy.LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(row.items) { card ->
                                    PosterCard(card, onClick = { onOpenDetail(card) }, showTitle = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Fades the top and bottom edge of a view to transparent, so what is behind it shows through. */
private fun Modifier.edgeFeather(top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp): Modifier =
    this
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val h = size.height
            if (h > 0f) {
                val t = (top.toPx() / h).coerceIn(0f, 0.45f)
                val b = (1f - bottom.toPx() / h).coerceIn(0.55f, 1f)
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0f),
                        t to Color.Black,
                        b to Color.Black,
                        1f to Color.Black.copy(alpha = 0f)
                    ),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                )
            }
        }
