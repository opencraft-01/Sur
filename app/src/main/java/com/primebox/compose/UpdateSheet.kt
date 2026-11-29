@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.primebox.compose

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.primebox.BuildConfig
import com.primebox.R
import com.primebox.data.Updater
import java.util.Locale

/**
 * Premium update sheet: the app logo sits in a Material cookie shape, an animated
 * Material arrow points from the installed version to the new one, and the
 * download button turns into a live M3 download indicator (percent, speed, size —
 * no progress line). Closing the sheet never stops the download.
 */
@Composable
fun UpdateSheet(info: Updater.Info, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = Updater.state

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- logo in a Material cookie + name and versions ----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(58.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher),
                        contentDescription = null,
                        modifier = Modifier.size(38.dp).clip(MaterialShapes.Cookie4Sided.toShape())
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "PrimeBox",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                VersionArrow(from = BuildConfig.VERSION_NAME, to = info.versionName)
            }

            Spacer(Modifier.height(18.dp))
            Text(
                if (state is Updater.State.Ready) "Update downloaded" else "A new version is ready",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "PrimeBox ${info.versionName} brings fixes and faster sources.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            when (state) {
                is Updater.State.Downloading -> {
                    DownloadingBlock(state.progress.percent, state.progress.bytesPerSecond, state.progress.downloaded, state.progress.total)
                }

                is Updater.State.Ready -> {
                    Button(
                        onClick = {
                            Updater.install(context, state.file)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = MaterialShapes.Cookie12Sided.toShape()
                    ) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Install app", fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "The downloaded file is kept until you install it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                is Updater.State.Failed -> {
                    Text(
                        state.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    Button(
                        onClick = { Updater.startDownload(context, info) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = MaterialShapes.Cookie12Sided.toShape()
                    ) { Text("Try again", fontWeight = FontWeight.SemiBold) }
                }

                else -> {
                    Button(
                        onClick = { Updater.startDownload(context, info) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = MaterialShapes.Cookie12Sided.toShape()
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download update", fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Keeps downloading if you close this sheet.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50)
            ) { Text(if (state is Updater.State.Downloading) "Hide" else "Later") }
        }
    }
}

/** "1.2.3 → 1.3.0" with a Material arrow that keeps sliding towards the new version. */
@Composable
private fun VersionArrow(from: String, to: String) {
    val transition = rememberInfiniteTransition(label = "arrow")
    val shift by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "shift"
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(
            Icons.AutoMirrored.Filled.TrendingFlat,
            contentDescription = "Upgrade to $to",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(22.dp)
                .graphicsLayer { translationX = shift }
        )
        Text(to, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

/** Live download state drawn with Material shapes: percent ring, speed and size. */
@Composable
private fun DownloadingBlock(percent: Int, speed: Long, downloaded: Long, total: Long) {
    val transition = rememberInfiniteTransition(label = "download")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(84.dp)
                    .rotate(spin)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            )
            Box(
                Modifier
                    .size(58.dp)
                    .clip(MaterialShapes.Cookie7Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text("$percent%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("${speed / 1024 / 1024} MB/s")
            StatChip("${downloaded / 1024 / 1024} / ${total / 1024 / 1024} MB")
        }
    }
}

@Composable
private fun StatChip(text: String) {
    Surface(
        shape = MaterialShapes.Cookie4Sided.toShape(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
