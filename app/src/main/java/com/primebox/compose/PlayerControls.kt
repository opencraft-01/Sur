@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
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
//   - tap shows / hides them, double tap on a side seeks 10 s, "Tap to Lock" ignores touches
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
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()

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
    var showSpeed by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableIntStateOf(0) } // -1 / +1 for a moment after a double tap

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
    val busy = showSpeed || showTracks || dragging != null
    LaunchedEffect(visible, playWhenReady, touch, busy) {
        if (visible && playWhenReady && !busy && !locked) {
            delay(3500)
            visible = false
        }
    }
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
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = {
                        if (locked) lockHint = !lockHint else { visible = !visible; touch++ }
                    },
                    onDoubleTap = { at ->
                        if (!locked) {
                            val left = at.x < size.width / 2f
                            seekBy(if (left) -10_000L else 10_000L)
                            seekFeedback = if (left) -1 else 1
                        }
                    }
                )
            }
    ) {
        // ---- double tap feedback
        AnimatedVisibility(
            visible = seekFeedback != 0,
            enter = fadeIn(tween(80)) + scaleIn(spring(0.6f, 500f), initialScale = 0.6f),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(if (seekFeedback < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 56.dp)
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
            enter = fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.96f),
            exit = fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 0.98f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                // scrims keep the white controls readable on any picture
                Box(
                    Modifier.fillMaxWidth().height(110.dp).align(Alignment.TopCenter)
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
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                // left middle: tap to lock
                PillButton(
                    icon = Icons.Filled.LockOpen,
                    label = "Tap to Lock",
                    onClick = { locked = true; visible = false; lockHint = true; DevLog.log("PLAYER", "controls locked") },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
                        .padding(start = 12.dp, bottom = 120.dp)
                )

                // centre: back 10 / play-pause / forward 10
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    SeekButton(Icons.Filled.Replay10, "Back 10 seconds", -25f) { seekBy(-10_000L) }
                    PlayPauseButton(
                        playing = playWhenReady && state != Player.STATE_ENDED,
                        loading = state == Player.STATE_BUFFERING && playWhenReady,
                        onClick = { togglePlay() }
                    )
                    SeekButton(Icons.Filled.Forward10, "Forward 10 seconds", 25f) { seekBy(10_000L) }
                }

                // bottom: seek bar, then the option pills
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shown = dragging?.toLong() ?: position
                        Text(clock(shown), color = Color.White, style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = (dragging ?: position.toFloat()).coerceIn(0f, duration.coerceAtLeast(1L).toFloat()),
                            onValueChange = { dragging = it; touch++ },
                            onValueChangeFinished = {
                                dragging?.let { player.seekTo(it.toLong()); position = it.toLong() }
                                dragging = null
                            },
                            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(clock(duration), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val (rIcon, rName) = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> Icons.Filled.Crop to "Crop"
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> Icons.Filled.AspectRatio to "Stretch"
                            else -> Icons.Filled.FitScreen to "Fit"
                        }
                        PillButton(rIcon, rName, onClick = {
                            val next = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                            DevLog.log("PLAYER", "resize mode -> $next")
                            onResizeMode(next)
                            touch++
                        })
                        PillButton(Icons.Filled.Language, "Language", onClick = { showTracks = true })
                        PillButton(Icons.Filled.Speed, speedLabel(speed), onClick = { showSpeed = true })
                        PillButton(Icons.Filled.ScreenRotation, "Rotate", onClick = { onToggleFullscreen(); touch++ })
                    }
                }
            }
        }

        // ---- locked: a lone unlock button appears on tap
        AnimatedVisibility(
            visible = locked && lockHint,
            enter = fadeIn(tween(160)) + scaleIn(spring(0.7f, 500f), initialScale = 0.7f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.8f),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 20.dp)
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
            .background(OverlayTint, RoundedCornerShape(if (pressed) 22.dp else 15.dp))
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
            .background(OverlayTint, RoundedCornerShape(corner.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Back / forward 10 s. The arrow turns a little in its own direction when used. */
@Composable
private fun SeekButton(icon: ImageVector, description: String, nudge: Float, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(0.6f, 500f), label = "seekPress")
    val rotation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(60.dp)
            .pressCircle(press)
            .clickable(interactionSource = source, indication = null) {
                scope.launch {
                    rotation.animateTo(nudge, tween(90))
                    rotation.animateTo(0f, spring(0.35f, 380f))
                }
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = description, tint = Color.White,
            modifier = Modifier.size(38.dp).graphicsLayer { rotationZ = rotation.value }
        )
    }
}

/**
 * The big centre button. The glyph morphs between play and pause, the container is a rounded
 * square while paused and a circle while playing, and it squeezes while pressed.
 */
@Composable
private fun PlayPauseButton(playing: Boolean, loading: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.5f, 500f), label = "ppScale")
    val round by animateFloatAsState(
        if (pressed) 0.34f else if (playing) 1f else 0.62f,
        spring(0.65f, 450f), label = "ppRound"
    )
    val size = 76.dp
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(size / 2 * round))
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            LoadingIndicator(Modifier.size(46.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
        } else {
            PlayPauseGlyph(playing, MaterialTheme.colorScheme.onPrimaryContainer, 38.dp)
        }
    }
}

/** Play and pause share four corner points, so one value morphs the triangle into two bars. */
@Composable
private fun PlayPauseGlyph(playing: Boolean, color: Color, size: Dp) {
    val t by animateFloatAsState(if (playing) 1f else 0f, spring(0.75f, 520f), label = "glyph")
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun mix(a: Float, b: Float) = a + (b - a) * t
        fun pt(ax: Float, ay: Float, bx: Float, by: Float) = Offset(mix(ax, bx) * w, mix(ay, by) * h)

        val left = Path().apply {
            val p1 = pt(0.24f, 0.14f, 0.20f, 0.14f)
            val p2 = pt(0.54f, 0.32f, 0.42f, 0.14f)
            val p3 = pt(0.54f, 0.68f, 0.42f, 0.86f)
            val p4 = pt(0.24f, 0.86f, 0.20f, 0.86f)
            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
        }
        val right = Path().apply {
            val p1 = pt(0.54f, 0.32f, 0.58f, 0.14f)
            val p2 = pt(0.84f, 0.50f, 0.80f, 0.14f)
            val p3 = pt(0.84f, 0.50f, 0.80f, 0.86f)
            val p4 = pt(0.54f, 0.68f, 0.58f, 0.86f)
            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
        }
        val round = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(left, color, style = Fill)
        drawPath(left, color, style = round)
        drawPath(right, color, style = Fill)
        drawPath(right, color, style = round)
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
