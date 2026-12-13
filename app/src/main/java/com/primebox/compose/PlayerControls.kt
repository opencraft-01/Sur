@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.BrightnessMedium
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Canvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.ui.AspectRatioFrameLayout
import com.primebox.data.DevLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

// ---------------------------------------------------------------------------
// The player controls, drawn with Material 3 shapes on top of the video.
//   - tap shows / hides them, double tap on a side seeks 10 s, the three-dot menu holds Crop / Language / Speed / Lock
//   - play / pause is one glyph that morphs, and its container changes shape while pressed
//   - every button shows a soft press circle and the 10 s buttons nudge when used
//   - Crop / Fit / Stretch, audio + subtitle language, speed and rotate sit under the seek bar
// ---------------------------------------------------------------------------

private val OverlayTint = Color.White.copy(alpha = 0.16f)

@Composable
fun PlayerControls(
    player: Player,
    title: String,
    fullscreen: Boolean,
    allowResize: Boolean = true,
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    /** inline portrait: the controls' box starts this far above the picture, on the blurred band; the top row sits there */
    bandTop: androidx.compose.ui.unit.Dp = 0.dp,
    /** Previous (-1) / next (+1) episode; null when this is not an episode of a series */
    onEpisodeStep: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current

    var playWhenReady by remember { mutableStateOf(player.playWhenReady) }
    var state by remember { mutableIntStateOf(player.playbackState) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var duration by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var buffered by remember { mutableLongStateOf(player.bufferedPosition) }

    var visible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var lockHint by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    // the small inline player (portrait) gets smaller centre buttons so nothing overlaps
    var boxHeightPx by remember { mutableIntStateOf(0) }
    val compact = boxHeightPx > 0 && boxHeightPx < with(androidx.compose.ui.platform.LocalDensity.current) { 260.dp.roundToPx() }
    var showSpeed by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableIntStateOf(0) } // -1 / +1 for a moment after a double tap
    // press and hold anywhere plays at 2x until the finger lifts
    var boosting by remember { mutableStateOf(false) }
    // brightness (left edge) / volume (right edge) swipes: which one, how much (0..1), and a counter that restarts the hide timer
    var levelKind by remember { mutableIntStateOf(0) }
    var levelValue by remember { mutableFloatStateOf(0f) }
    var levelTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(levelTick) {
        if (levelTick > 0) { delay(800); levelKind = 0 }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayWhenReadyChanged(p: Boolean, reason: Int) { playWhenReady = p }
            override fun onPlaybackStateChanged(s: Int) { state = s; duration = player.duration.coerceAtLeast(0L) }
            override fun onPlaybackParametersChanged(pp: androidx.media3.common.PlaybackParameters) { speed = pp.speed }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    // keep position / duration fresh while the controls are on screen
    LaunchedEffect(player, visible) {
        while (visible) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            buffered = player.bufferedPosition
            delay(250)
        }
    }

    // hide the controls a few seconds after the last touch, but only while playing
    val busy = showSpeed || showTracks || menuOpen || dragging != null
    LaunchedEffect(visible, playWhenReady, touch, busy) {
        if (visible && playWhenReady && !busy && !locked) {
            delay(com.primebox.data.Store.controlsHideMs.toLong())
            visible = false
        }
    }
    LaunchedEffect(visible) { if (!visible) menuOpen = false }
    LaunchedEffect(lockHint) {
        if (lockHint) { delay(2200); lockHint = false }
    }
    LaunchedEffect(seekFeedback) {
        if (seekFeedback != 0) { delay(650); seekFeedback = 0 }
    }

    fun seekBy(ms: Long) {
        val end = if (player.duration > 0) player.duration else Long.MAX_VALUE
        player.seekTo((player.currentPosition + ms).coerceIn(0L, end))
        position = player.currentPosition
        touch++
    }

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause() else player.play()
        DevLog.log("PLAYER", if (player.playWhenReady) "user: play" else "user: pause")
        touch++
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { boxHeightPx = it.height }
            .pointerInput(locked) {
                // The controls react on the finger-up of the FIRST tap (detectTapGestures would wait
                // for a possible second tap). A second tap on the same side within 280 ms is a seek.
                var lastTapAt = 0L
                var lastTapLeft = false
                var visibleBefore = true
                var speedBefore = 1f
                var held = false
                detectTapGestures(
                    onLongPress = {
                        if (!locked && player.isPlaying) {
                            held = true
                            speedBefore = player.playbackParameters.speed
                            player.setPlaybackSpeed(2f)
                            boosting = true
                        }
                    },
                    onPress = { at ->
                        val released = tryAwaitRelease()
                        if (held) {
                            // the finger lifted after a long press: back to the normal speed, and it is not a tap
                            held = false
                            boosting = false
                            player.setPlaybackSpeed(speedBefore)
                        } else if (released) {
                            val now = System.currentTimeMillis()
                            val left = at.x < size.width / 2f
                            if (!locked && now - lastTapAt < 280L && left == lastTapLeft) {
                                visible = visibleBefore
                                seekBy(if (left) -seekStep() else seekStep())
                                seekFeedback = if (left) -1 else 1
                                lastTapAt = 0L
                            } else {
                                visibleBefore = visible
                                if (locked) lockHint = !lockHint
                                else if (menuOpen) menuOpen = false
                                else { visible = !visible; touch++ }
                                lastTapAt = now
                                lastTapLeft = left
                            }
                        }
                    }
                )
            }
            .pointerInput(fullscreen, locked) {
                if (!fullscreen) return@pointerInput
                // Left edge: up = brighter, down = darker. Right edge: up = louder, down = quieter.
                // Only the outer zones (left of Previous, right of Next) react; the middle stays free.
                var zone = 0
                var value = 0f
                val audio = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
                val act = run {
                    var c: android.content.Context? = ctx
                    while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                    c as? android.app.Activity
                }
                detectVerticalDragGestures(
                    onDragStart = { at ->
                        zone = when {
                            locked -> 0
                            at.x < size.width * 0.24f -> 1
                            at.x > size.width * 0.76f -> 2
                            else -> 0
                        }
                        if (zone == 1 && act != null) {
                            val now = act.window.attributes.screenBrightness
                            value = if (now >= 0f) now else runCatching {
                                android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
                            }.getOrDefault(0.5f)
                        } else if (zone == 2) {
                            val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            value = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / max.toFloat()
                        }
                    },
                    onDragEnd = { zone = 0 },
                    onDragCancel = { zone = 0 },
                    onVerticalDrag = { change, dy ->
                        if (zone != 0) {
                            change.consume()
                            // one full height of the picture = the whole range; up is positive
                            value = (value - dy / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            if (zone == 1 && act != null) {
                                val lp = act.window.attributes
                                lp.screenBrightness = value.coerceAtLeast(0.01f)
                                act.window.attributes = lp
                            } else if (zone == 2) {
                                val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (value * max).roundToInt(), 0)
                            }
                            levelKind = zone
                            levelValue = value
                            levelTick++
                        }
                    }
                )
            }
    ) {
        // ---- brightness / volume level
        AnimatedVisibility(
            visible = levelKind != 0,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(260)),
            modifier = Modifier.align(if (levelKind == 1) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 28.dp)
        ) {
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    if (levelKind == 1) androidx.compose.material.icons.Icons.Filled.BrightnessMedium
                    else if (levelValue <= 0.001f) androidx.compose.material.icons.Icons.Filled.VolumeOff
                    else androidx.compose.material.icons.Icons.Filled.VolumeUp,
                    null, tint = Color.White, modifier = Modifier.size(24.dp)
                )
                Box(Modifier.width(6.dp).height(110.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(levelValue.coerceIn(0f, 1f)).align(Alignment.BottomCenter).background(Color.White))
                }
                Text("${(levelValue * 100).roundToInt()}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        // ---- 2x while holding
        AnimatedVisibility(
            visible = boosting,
            enter = fadeIn(tween(120)) + scaleIn(spring(0.7f, 500f), initialScale = 0.8f),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp + bandTop)
        ) {
            Text(
                "2×  Fast forward",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
        // ---- double tap feedback
        AnimatedVisibility(
            visible = seekFeedback != 0,
            enter = fadeIn(tween(80)) + scaleIn(spring(0.6f, 500f), initialScale = 0.6f),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(if (seekFeedback < 0) Alignment.CenterStart else Alignment.CenterEnd).offset(y = bandTop / 2).padding(horizontal = 56.dp)
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f)) {
                Text(
                    if (seekFeedback < 0) "−10 s" else "+10 s",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }

        // ---- the controls
        AnimatedVisibility(
            visible = visible && !locked,
            enter = fadeIn(tween(110)) + scaleIn(tween(150), initialScale = 0.985f),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.99f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                // scrims keep the white controls readable on any picture
                Box(
                    Modifier.fillMaxWidth().padding(top = bandTop).height(110.dp).align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                )
                Box(
                    Modifier.fillMaxWidth().height(170.dp).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                )

                // top: back + title + rotate
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        // the video runs under the status bar, so the buttons start below it
                        .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
                    Spacer(Modifier.width(12.dp))
                    // the title sits on its own frosted pill, like the two buttons beside it
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Text(
                            title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.Black.copy(alpha = com.primebox.data.Store.titlePillAlpha))
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                    // room for the three-dot button, which sits at this end of the row
                    Spacer(Modifier.width(52.dp))
                }

                // centre: BitChord's transport row. Previous / next are the previous / next EPISODE and are
                // hidden when there is none (a film has no queue).
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                TransportRow(
                    isPlaying = playWhenReady && state != Player.STATE_ENDED,
                    previousEnabled = onEpisodeStep != null && PlayQueue.hasPrevious,
                    nextEnabled = onEpisodeStep != null && PlayQueue.hasNext,
                    isLoading = state == Player.STATE_BUFFERING && playWhenReady,
                    onPrevious = { onEpisodeStep?.invoke(-1) },
                    onPlayPause = { togglePlay() },
                    onNext = { onEpisodeStep?.invoke(1) },
                    compact = compact,
                    reduceMotion = LocalReduceMotion.current,
                    onHaptic = { if (com.primebox.data.Store.playerHaptics) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = bandTop / 2)
                        .offset(y = if (compact) (-14).dp else 0.dp)
                        .fillMaxWidth(if (compact) 0.7f else 0.62f)
                        .widthIn(max = 420.dp)
                )

                // bottom: a thin seek bar with the fullscreen button at its end (like YouTube)
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shown = dragging?.toLong() ?: position
                        Text(clock(shown), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        ThinSeekBar(
                            value = (dragging ?: position.toFloat()),
                            max = duration.coerceAtLeast(1L).toFloat(),
                            buffered = buffered.toFloat(),
                            onChange = { dragging = it; touch++ },
                            onFinish = {
                                dragging?.let { player.seekTo(it.toLong()); position = it.toLong() }
                                dragging = null
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                        )
                        Text(clock(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.width(4.dp))
                        PlainIconButton(
                            if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            if (fullscreen) "Exit fullscreen" else "Fullscreen"
                        ) { onToggleFullscreen(); touch++ }
                    }
                }

                val resizeName = when (resizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Crop"
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                    else -> "Fit"
                }
                val resizeIcon = when (resizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> Icons.Filled.Crop
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> Icons.Filled.AspectRatio
                    else -> Icons.Filled.FitScreen
                }
                MoreMenu(
                    open = menuOpen,
                    onToggle = { menuOpen = !menuOpen; touch++ },
                    resizeIcon = resizeIcon,
                    resizeName = resizeName,
                    speedText = speedLabel(speed),
                    onResize = {
                        val next = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        DevLog.log("PLAYER", "resize mode -> $next")
                        onResizeMode(next)
                        touch++
                    },
                    onLanguage = { showTracks = true },
                    onSpeed = { showSpeed = true },
                    onLock = {
                        menuOpen = false
                        locked = true; visible = false; lockHint = true
                        DevLog.log("PLAYER", "controls locked")
                    },
                    showResize = allowResize,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .padding(end = 12.dp, top = 8.dp)
                )
            }
        }

        // ---- locked: a lone unlock button appears on tap
        AnimatedVisibility(
            visible = locked && lockHint,
            enter = fadeIn(tween(160)) + scaleIn(spring(0.7f, 500f), initialScale = 0.7f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.8f),
            modifier = Modifier.align(Alignment.CenterStart).offset(y = bandTop / 2).padding(start = 20.dp)
        ) {
            PillButton(Icons.Filled.Lock, "Tap to Unlock", onClick = {
                locked = false; visible = true; lockHint = false; touch++
                DevLog.log("PLAYER", "controls unlocked")
            })
        }
    }

    if (showSpeed) SpeedDialog(speed, onPick = { player.setPlaybackSpeed(it); showSpeed = false }, onDismiss = { showSpeed = false })
    if (showTracks) TracksDialog(player, onDismiss = { showTracks = false })
}

private fun speedLabel(s: Float): String =
    if (s == s.toInt().toFloat()) "${s.toInt()}x" else "${"%.2f".format(s).trimEnd('0').trimEnd('.')}x"

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

// ----------------------------------------------------------------------------- buttons

/** A soft circle that grows behind a button while it is pressed. */
private fun Modifier.pressCircle(pressed: Float): Modifier = drawBehind {
    if (pressed > 0.01f) {
        drawCircle(
            Color.White.copy(alpha = 0.24f * pressed),
            radius = size.minDimension / 2f * (0.7f + 0.3f * pressed)
        )
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.55f, 600f), label = "iconScale")
    Box(
        Modifier
            .size(44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .videoGlass(LocalVideoHaze.current, RoundedCornerShape(if (pressed) 22.dp else 15.dp),
                tint = Color(0xFF1C1C1E).copy(alpha = 0.35f), flat = OverlayTint)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Color.White)
    }
}

/** Rounded pill with an icon and a label (Crop, Language, 1x, Rotate, Tap to Lock). */
@Composable
private fun PillButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, spring(0.55f, 600f), label = "pillScale")
    val corner by animateFloatAsState(if (pressed) 22f else 14f, spring(0.7f, 700f), label = "pillCorner")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .videoGlass(LocalVideoHaze.current, RoundedCornerShape(corner.dp),
                tint = Color(0xFF1C1C1E).copy(alpha = 0.35f), flat = OverlayTint)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Plain white icon with a small press squeeze (YouTube's fullscreen button). */
@Composable
private fun PlainIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else 1f, spring(0.5f, 600f), label = "plainScale")
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

/** A thin seek bar: buffered part, played part and a small thumb that grows while dragging. */
@Composable
private fun ThinSeekBar(
    value: Float,
    max: Float,
    buffered: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val grow by animateFloatAsState(if (dragging) 1f else 0f, spring(0.6f, 600f), label = "seekGrow")
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(max) {
                detectTapGestures(onTap = { o ->
                    onChange((o.x / widthPx).coerceIn(0f, 1f) * max)
                    onFinish()
                })
            }
            .pointerInput(max) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; onChange((o.x / widthPx).coerceIn(0f, 1f) * max) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onChange((change.position.x / widthPx).coerceIn(0f, 1f) * max)
                    },
                    onDragEnd = { dragging = false; onFinish() },
                    onDragCancel = { dragging = false; onFinish() }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val trackH = (3f + 2f * grow).dp.toPx()
            val r = trackH / 2f
            val w = size.width
            val played = (value / max).coerceIn(0f, 1f) * w
            val buf = (buffered / max).coerceIn(0f, 1f) * w
            fun bar(to: Float, color: Color) {
                if (to > 0f) drawRoundRect(
                    color,
                    topLeft = Offset(0f, cy - r),
                    size = androidx.compose.ui.geometry.Size(to, trackH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                )
            }
            bar(w, Color.White.copy(alpha = 0.26f))
            bar(buf, Color.White.copy(alpha = 0.42f))
            bar(played, accent)
            drawCircle(accent, radius = (5f + 4f * grow).dp.toPx(), center = Offset(played.coerceIn(0f, w), cy))
        }
    }
}

// ----------------------------------------------------------------------------- three-dot menu

/**
 * The three-dot button that grows into the settings panel and shrinks back into the button, the
 * way the liquid navigation bar morphs: one container that changes size, corner and colour from
 * a single spring value. The dots turn into a cross while it opens, and back when it closes.
 */
@Composable
private fun MoreMenu(
    open: Boolean,
    onToggle: () -> Unit,
    resizeIcon: ImageVector,
    resizeName: String,
    speedText: String,
    onResize: () -> Unit,
    onLanguage: () -> Unit,
    onSpeed: () -> Unit,
    onLock: () -> Unit,
    showResize: Boolean = true,
    modifier: Modifier = Modifier
) {
    val e by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 380f), label = "menuMorph")
    // the button is at the top; the tiles open downwards under it. Crop / Fit / Stretch is a
    // landscape thing, so in portrait there is one tile fewer.
    val panelW = if (showResize) 318.dp else 248.dp
    val panelH = 142.dp
    val btn = 44.dp
    val width = (btn + (panelW - btn) * e).coerceAtLeast(btn)
    val height = (btn + (panelH - btn) * e).coerceAtLeast(btn)
    val corner = (22.dp + 8.dp * e)
    val fill = lerp(OverlayTint, MenuFrostDark.copy(alpha = GLASS_FLAT_ALPHA), e.coerceIn(0f, 1f))
    val shape = RoundedCornerShape(corner)

    // BitChord's glass: charcoal slab + a hairline rim that is brighter along the top edge
    Box(
        modifier
            .size(width, height)
            .videoGlass(LocalVideoHaze.current, shape,
                tint = MenuFrostDark.copy(alpha = 0.30f + 0.45f * e.coerceIn(0f, 1f)), flat = fill)
            .glassRim(shape)
    ) {
        if (e > 0.04f) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .requiredSize(panelW, panelH)
                    .graphicsLayer { alpha = ((e - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                    .padding(start = 12.dp, end = 12.dp, top = btn + 6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (showResize) MenuTile(resizeIcon, resizeName, "Screen", onResize)
                    MenuTile(Icons.Filled.Language, "Language", "Audio · Subs", onLanguage)
                    MenuTile(Icons.Filled.Speed, speedText, "Speed", onSpeed)
                    MenuTile(Icons.Filled.LockOpen, "Lock", "Controls", onLock)
                }
            }
        }
        // the dots and the cross are the same button: they swap by turning
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .size(btn)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.MoreVert, contentDescription = "More",
                tint = Color.White,
                modifier = Modifier.size(24.dp).graphicsLayer {
                    alpha = (1f - e * 1.6f).coerceIn(0f, 1f)
                    rotationZ = 90f * e
                }
            )
            Icon(
                Icons.Filled.Close, contentDescription = "Close",
                tint = Color.White,
                modifier = Modifier.size(24.dp).graphicsLayer {
                    alpha = ((e - 0.35f) * 1.6f).coerceIn(0f, 1f)
                    rotationZ = -90f * (1f - e)
                }
            )
        }
    }
}

@Composable
private fun MenuTile(icon: ImageVector, title: String, caption: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.5f, 600f), label = "tileScale")
    Column(
        Modifier
            .width(70.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(if (pressed) 24.dp else 18.dp))
            .background(Color.White.copy(alpha = if (pressed) 0.2f else 0.1f))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(caption, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

// ----------------------------------------------------------------------------- dialogs

@Composable
private fun PlayerDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val enter = remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.78f, 400f)) }
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().graphicsLayer {
                alpha = enter.value.coerceIn(0f, 1f)
                scaleX = 0.9f + 0.1f * enter.value
                scaleY = 0.9f + 0.1f * enter.value
            }
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                content()
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, index: Int, count: Int, onClick: () -> Unit) {
    val shape = segmentShape(index, count, outer = 22.dp, inner = 6.dp)
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp).clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onClick)
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SpeedDialog(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    PlayerDialog("Playback speed", onDismiss) {
        Column {
            options.forEachIndexed { i, v ->
                ChoiceRow(if (v == 1f) "Normal (1x)" else speedLabel(v), v == current, i, options.size) { onPick(v) }
            }
        }
    }
}

private fun trackName(format: androidx.media3.common.Format, index: Int): String {
    val lang = format.language?.takeIf { it.isNotBlank() && it != "und" }
        ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH).ifBlank { it } }
    val label = format.label?.takeIf { it.isNotBlank() }
    return when {
        lang != null && label != null && !label.equals(lang, true) -> "$lang · $label"
        lang != null -> lang
        label != null -> label
        else -> "Track ${index + 1}"
    }
}

@Composable
private fun TracksDialog(player: Player, onDismiss: () -> Unit) {
    var tracks by remember { mutableStateOf(player.currentTracks) }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t; tick++ }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val textOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
        text.none { g -> (0 until g.length).any { g.isTrackSelected(it) } }

    fun select(group: Tracks.Group, index: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
        DevLog.log("PLAYER", "track selected: type=${group.type} ${trackName(group.getTrackFormat(index), index)}")
        tick++
    }

    PlayerDialog("Language", onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScrollCompat()) {
            Text("Audio", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 6.dp))
            val audioRows = audio.flatMap { g -> (0 until g.length).map { g to it } }
            if (audioRows.isEmpty()) Text("No audio choices in this video", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            audioRows.forEachIndexed { i, (g, idx) ->
                ChoiceRow(trackName(g.getTrackFormat(idx), idx), g.isTrackSelected(idx), i, audioRows.size) { select(g, idx) }
            }

            Spacer(Modifier.height(14.dp))
            Text("Subtitles", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 6.dp))
            val textRows = text.flatMap { g -> (0 until g.length).map { g to it } }
            val total = textRows.size + 1
            ChoiceRow("Off", textOff, 0, total) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                DevLog.log("PLAYER", "subtitles off")
                tick++
            }
            textRows.forEachIndexed { i, (g, idx) ->
                ChoiceRow(trackName(g.getTrackFormat(idx), idx), !textOff && g.isTrackSelected(idx), i + 1, total) { select(g, idx) }
            }
        }
    }
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier =
    this.then(Modifier.verticalScroll(rememberScrollState()))


private fun seekStep(): Long = com.primebox.data.Store.seekSeconds * 1000L
