package com.primebox.compose

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/**
 * The shade of the film behind the bands above and below the picture: a tiny live grab of the
 * video, stretched to fill, blurred and dimmed. Fades to the page colour at the bottom.
 */
@Composable
fun AmbientBackdrop(playerView: PlayerView?, modifier: Modifier = Modifier) {
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(playerView) {
        val tv = playerView?.videoSurfaceView as? TextureView ?: return@LaunchedEffect
        while (true) {
            if (tv.isAvailable && tv.width > 0 && tv.height > 0) {
                // 36 px wide is plenty under a heavy blur and costs next to nothing
                val w = 36
                val h = (w * tv.height / tv.width.toFloat()).toInt().coerceAtLeast(8)
                val bmp = runCatching { tv.getBitmap(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)) }.getOrNull()
                if (bmp != null) frame = bmp.asImageBitmap()
            }
            delay(140)
        }
    }

    Box(modifier.clipToBounds().background(Color.Black)) {
        frame?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize().blur(28.dp)
            )
        }
        // dim so the status-bar icons stay readable, then melt into the page below
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.40f),
                    0.7f to Color.Black.copy(alpha = 0.22f),
                    1f to Color.Black.copy(alpha = 0.55f)
                )
            )
        )
    }
}
