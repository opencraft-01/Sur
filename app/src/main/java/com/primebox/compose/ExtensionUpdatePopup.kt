package com.primebox.compose

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.ext.ExtensionUpdates

/**
 * "Server update": appears by itself when an extension is newer on the server, shows each one being
 * installed and then hands over to the app relaunch. It cannot be dismissed while it works, because
 * nothing needs deciding: the update installs on its own.
 */
@Composable
fun ExtensionUpdatePopup() {
    val live by ExtensionUpdates.state.collectAsStateWithLifecycle()
    val open = live.phase != ExtensionUpdates.Phase.Idle
    // the last real state stays on screen while the card animates out, so it never blinks away empty
    var shown by remember { mutableStateOf(live) }
    if (open) shown = live
    val state = shown

    // a short beat before it appears, so it never pops in the same frame as whatever caused it
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) { delay(280); armed = true } else armed = false
    }
    val scrim by animateFloatAsState(
        if (armed) 0.55f else 0f,
        animationSpec = tween(if (armed) 520 else 360, easing = FastOutSlowInEasing),
        label = "updateScrim"
    )
    if (scrim <= 0.001f && !armed) return

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = scrim))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center
    ) {
      AnimatedVisibility(
        visible = armed,
        enter = fadeIn(tween(480, easing = FastOutSlowInEasing)) +
            slideInVertically(spring(dampingRatio = 0.8f, stiffness = 170f)) { it / 6 } +
            scaleIn(spring(dampingRatio = 0.75f, stiffness = 200f), initialScale = 0.88f),
        exit = fadeOut(tween(300, easing = FastOutSlowInEasing)) +
            slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it / 8 } +
            scaleOut(tween(320, easing = FastOutSlowInEasing), targetScale = 0.94f)
      ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        when (state.phase) {
                            ExtensionUpdates.Phase.Failed -> Icons.Filled.ErrorOutline
                            ExtensionUpdates.Phase.Done -> Icons.Filled.CheckCircle
                            else -> Icons.Filled.SystemUpdate
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("Server update", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                state.items.take(6).forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("v${item.from}  →  v${item.to}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        when {
                            item.failed -> Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(22.dp))
                            item.done -> Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            state.phase == ExtensionUpdates.Phase.Installing -> CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
                            else -> Unit
                        }
                    }
                }
                if (state.items.size > 6) {
                    Text("+ ${state.items.size - 6} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.phase == ExtensionUpdates.Phase.Installing || state.phase == ExtensionUpdates.Phase.Found || state.phase == ExtensionUpdates.Phase.Done) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(
                        progress = {
                            val total = state.items.size.coerceAtLeast(1)
                            if (state.phase == ExtensionUpdates.Phase.Done) 1f else state.items.count { it.done } / total.toFloat()
                        },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                    )
                }
            }
        }
      }
    }
}
