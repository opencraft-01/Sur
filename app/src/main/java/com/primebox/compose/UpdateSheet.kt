@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.primebox.compose

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.primebox.BuildConfig
import com.primebox.data.Updater
import kotlinx.coroutines.launch

/**
 * Update prompt: a Material 3 sheet that rises from the bottom of the screen and sinks back down.
 *
 * It is a plain [Dialog] laid out against the bottom edge (no ModalBottomSheet and no
 * experimental sheet APIs: earlier sheet implementations crashed the moment an update appeared),
 * animated by hand with a spring on the way in and a short tween on the way out.
 */
@Composable
fun UpdateSheet(info: Updater.Info, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) } // 0 = below the screen, 1 = in place
    val screenHeightPx = with(LocalDensity.current) { 900.dp.toPx() }

    LaunchedEffect(Unit) { shown.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 330f)) }

    fun close() {
        scope.launch {
            shown.animateTo(0f, tween(240))
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f * shown.value.coerceIn(0f, 1f)))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = (1f - shown.value) * screenHeightPx * 0.6f }
                    // swallow taps so touching the sheet itself does not close it
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Column(
                    Modifier
                        .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBarsIgnoringVisibility)
                        .padding(horizontal = 22.dp)
                        .padding(top = 10.dp, bottom = 20.dp)
                ) {
                    // grab handle
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp).height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )
                    Spacer(Modifier.height(18.dp))
                    SheetBody(info, onClose = { close() }, onInstall = { file ->
                        Updater.install(context, file)
                        close()
                    })
                }
            }
        }
    }
}

private fun kindOf(state: Updater.State): Int = when (state) {
    is Updater.State.Ready -> 2
    is Updater.State.Downloading -> 1
    is Updater.State.Failed -> 3
    else -> 0
}

@Composable
private fun SheetBody(info: Updater.Info, onClose: () -> Unit, onInstall: (java.io.File) -> Unit) {
    val context = LocalContext.current
    val kind = kindOf(Updater.state)

    // header: shaped badge + title + version pill
    Row(verticalAlignment = Alignment.CenterVertically) {
        SpinningBadge(
            if (kind == 3) Icons.Filled.ErrorOutline else Icons.Filled.SystemUpdate,
            BadgeShape.Cookie9,
            if (kind == 3) Tone.Error else Tone.Primary,
            spin = kind == 1,
            size = 56.dp,
            iconSize = 28.dp
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            AnimatedContent(kind, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "updTitle") { k ->
                Text(
                    when (k) {
                        2 -> "Ready to install"
                        1 -> "Downloading update"
                        3 -> "Download failed"
                        else -> "Update available"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "PrimeBox ${BuildConfig.VERSION_NAME} → ${info.versionName}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Spacer(Modifier.height(18.dp))

    AnimatedContent(
        targetState = kind,
        transitionSpec = { (fadeIn(tween(260)) togetherWith fadeOut(tween(140))) },
        label = "updBody"
    ) { k ->
        Column(Modifier.fillMaxWidth()) {
            when (k) {
                1 -> {
                    val s = Updater.state as? Updater.State.Downloading
                    val p = s?.progress
                    // percent and bar glide between ticks
                    val frac by animateFloatAsState((p?.percent ?: 0) / 100f, tween(500, easing = LinearEasing), label = "updProgress")
                    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "${(frac * 100f).toInt()}%",
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.height(12.dp))
                            WavyProgress(frac)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (p != null) "${p.bytesPerSecond / 1024 / 1024} MB/s  •  ${p.downloaded / 1024 / 1024} / ${p.total / 1024 / 1024} MB" else "Starting…",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "You can hide this and it keeps downloading.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onClose) { Text("Hide") }
                    }
                }

                2 -> {
                    val file = (Updater.state as? Updater.State.Ready)?.file
                    Text(
                        "The update is downloaded. Tap Install to open the system installer.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        TextButton(onClick = onClose) { Text("Later") }
                        Button(onClick = { file?.let(onInstall) }, enabled = file != null, shape = RoundedCornerShape(20.dp)) {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install")
                        }
                    }
                }

                3 -> {
                    val reason = (Updater.state as? Updater.State.Failed)?.reason ?: "Something went wrong."
                    Text(reason, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        TextButton(onClick = onClose) { Text("Later") }
                        Button(onClick = { Updater.startDownload(context, info) }, shape = RoundedCornerShape(20.dp)) { Text("Retry") }
                    }
                }

                else -> {
                    Text("A newer version of PrimeBox is available.", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        TextButton(onClick = onClose) { Text("Later") }
                        Button(onClick = { Updater.startDownload(context, info) }, shape = RoundedCornerShape(20.dp)) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}
