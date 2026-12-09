package com.primebox.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** What the little download pop-up shows; Downloader posts to it, the host below draws it. */
object DownloadToast {
    var title by mutableStateOf("")
    var poster by mutableStateOf<String?>(null)
    var status by mutableStateOf("")
    /** bumps on every post, so a new message restarts the 3 second timer */
    var token by mutableIntStateOf(0)
    /** set by MainActivity when a download notification was tapped */
    var openRequest by mutableStateOf(false)

    fun show(title: String, poster: String?, status: String) {
        this.title = title
        this.poster = poster
        this.status = status
        token++
    }
}

/**
 * Small card that rises from the bottom, stays about three seconds, then fades and slides back down.
 * Tapping it opens the Downloads page.
 */
@Composable
fun DownloadToastHost(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val token = DownloadToast.token
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(token) {
        if (token == 0) return@LaunchedEffect
        visible = true
        delay(3000)
        visible = false
    }
    val ease = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(tween(420, easing = ease)) { it } + fadeIn(tween(300)),
        exit = slideOutVertically(tween(380, easing = ease)) { it } + fadeOut(tween(300))
    ) {
        val shape = RoundedCornerShape(24.dp)
        Row(
            Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .shadow(14.dp, shape)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { visible = false; onClick() }
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                val p = DownloadToast.poster
                if (p != null) PosterArt(p, DownloadToast.title, Modifier.size(width = 64.dp, height = 40.dp), showTitleFallback = false)
                else Icon(Icons.Filled.Download, contentDescription = null)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    DownloadToast.status, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1
                )
                Text(
                    DownloadToast.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text("View", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}
