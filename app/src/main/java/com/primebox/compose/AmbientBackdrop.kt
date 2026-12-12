package com.primebox.compose

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/**
 * The film's own colours spilling into the bands around the picture, so the picture, the status bar
 * above it and the title below it are one seamless surface.
 *
 * A tiny live grab of the video is stretched under the picture, and mirrored upwards into the [topBand]
 * and downwards into the [bottomBand]: at the picture's edge the colours are exactly the edge's own,
 * so there is no seam. All of it is blurred, then the bottom band melts into the page colour.
 */
@Composable
fun AmbientBackdrop(playerView: PlayerView?, topBand: Dp, bottomBand: Dp, modifier: Modifier = Modifier) {
    // One small bitmap, refreshed on the display's own frame clock (about 30 times a second) and redrawn through a
    // tick, so the glow follows the film frame by frame instead of stepping a few times a second.
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(playerView) {
        val tv = playerView?.videoSurfaceView as? TextureView ?: return@LaunchedEffect
        var bmp: Bitmap? = null
        var skip = false
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            skip = !skip
            if (skip) continue
            if (tv.isAvailable && tv.width > 0 && tv.height > 0) {
                val w = 64
                val h = (w * tv.height / tv.width.toFloat()).toInt().coerceAtLeast(8)
                val target = bmp?.takeIf { it.width == w && it.height == h }
                    ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                        bmp = it
                        frame = it.asImageBitmap()
                    }
                if (runCatching { tv.getBitmap(target) }.isSuccess) tick++
            }
        }
    }

    val surface = MaterialTheme.colorScheme.surface
    Box(modifier.clipToBounds().background(Color.Black)) {
        val img = frame
        if (img != null) {
            Canvas(Modifier.fillMaxSize().blur(com.primebox.data.Store.ambientBlur.dp)) {
                tick // redraw on every new frame
                val w = size.width
                val top = topBand.toPx()
                val bottom = bottomBand.toPx()
                val videoH = size.height - top - bottom
                if (videoH <= 0f) return@Canvas
                val dstSize = IntSize(w.toInt() + 1, videoH.toInt() + 1)
                // the picture itself, once
                drawImage(
                    img, dstOffset = IntOffset(0, top.toInt()), dstSize = dstSize, filterQuality = FilterQuality.High
                )
                // The bands are NOT a mirror of the picture (a mirrored face or sky reads as a ghost, "waves"):
                // only the picture's outermost rows are stretched outwards, so the glow is the edge's own colour
                // flowing away from it, then blurred smooth.
                val slice = (img.height * 0.07f).toInt().coerceIn(2, img.height)
                if (top > 0f) {
                    clipRect(0f, 0f, w, top + 1f) {
                        scale(1f, -1f, pivot = Offset(w / 2f, top / 2f)) {
                            drawImage(
                                img, srcOffset = IntOffset(0, 0), srcSize = IntSize(img.width, slice),
                                dstOffset = IntOffset(0, 0), dstSize = IntSize(w.toInt() + 1, top.toInt() + 1),
                                filterQuality = FilterQuality.High
                            )
                        }
                    }
                }
                if (bottom > 0f) {
                    clipRect(0f, top + videoH - 1f, w, size.height) {
                        scale(1f, -1f, pivot = Offset(w / 2f, top + videoH + bottom / 2f)) {
                            drawImage(
                                img, srcOffset = IntOffset(0, img.height - slice), srcSize = IntSize(img.width, slice),
                                dstOffset = IntOffset(0, (top + videoH).toInt()), dstSize = IntSize(w.toInt() + 1, bottom.toInt() + 1),
                                filterQuality = FilterQuality.High
                            )
                        }
                    }
                }
            }
        }
        // a little shade so the status bar icons stay readable
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.25f to Color.Black.copy(alpha = 0.10f),
                    1f to Color.Transparent
                )
            )
        )
        // the band under the picture melts into the page, where the title sits
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomBand).background(
                Brush.verticalGradient(0f to Color.Transparent, 1f to surface)
            )
        )
    }
}
