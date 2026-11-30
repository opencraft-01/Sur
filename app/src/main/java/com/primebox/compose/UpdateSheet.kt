package com.primebox.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.primebox.BuildConfig
import com.primebox.data.Updater

/**
 * Update prompt.
 *
 * Deliberately an [AlertDialog] built from plain Material 3 — no bottom sheet, no
 * experimental shape APIs. Two earlier sheet implementations crashed the process the
 * moment an update appeared, so this path uses only the most stable components.
 */
@Composable
fun UpdateSheet(info: Updater.Info, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = Updater.state

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                when (state) {
                    is Updater.State.Ready -> "Ready to install"
                    is Updater.State.Downloading -> "Downloading update"
                    is Updater.State.Failed -> "Download failed"
                    else -> "Update available"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "PrimeBox ${BuildConfig.VERSION_NAME} → ${info.versionName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                when (state) {
                    is Updater.State.Downloading -> {
                        val p = state.progress
                        Text(
                            "${p.percent}%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { p.percent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${p.bytesPerSecond / 1024 / 1024} MB/s  •  " +
                                "${p.downloaded / 1024 / 1024} / ${p.total / 1024 / 1024} MB",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "You can close this and it keeps downloading.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is Updater.State.Ready -> Text(
                        "The update is downloaded. Tap Install to open the system installer.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    is Updater.State.Failed -> Text(
                        state.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )

                    else -> Text(
                        "A newer version of PrimeBox is available.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            when (state) {
                is Updater.State.Ready -> TextButton(onClick = {
                    Updater.install(context, state.file)
                    onDismiss()
                }) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Install")
                }

                is Updater.State.Downloading -> TextButton(onClick = onDismiss) { Text("Hide") }

                is Updater.State.Failed -> TextButton(onClick = {
                    Updater.startDownload(context, info)
                }) { Text("Retry") }

                else -> TextButton(onClick = {
                    Updater.startDownload(context, info)
                }) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
        }
    )
}
