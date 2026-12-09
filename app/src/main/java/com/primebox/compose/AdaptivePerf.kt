package com.primebox.compose

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.primebox.data.Store

/**
 * Smart performance: watches how long real frames take and, if the phone cannot keep up with liquid glass
 * (lens shader + backdrop blur), quietly drops to frosted glass for the rest of the session. The saved setting
 * is never touched, and frosted is still real backdrop blur.
 */
object AdaptivePerf {
    var enabled by mutableStateOf(Store.smartPerf)
        private set
    /** set when the phone was seen struggling; caps liquid at frosted until the app restarts */
    var capped by mutableStateOf(false)
        private set

    fun set(value: Boolean) {
        Store.smartPerf = value
        enabled = value
        if (!value) capped = false
    }

    internal fun cap() { capped = true }
}

@Composable
fun rememberAdaptiveGlassMode(requested: GlassMode): GlassMode {
    val context = LocalContext.current
    DisposableEffect(context, AdaptivePerf.enabled, requested) {
        val window: Window? = (context as? Activity)?.window
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
            !AdaptivePerf.enabled || requested != GlassMode.Liquid
        ) return@DisposableEffect onDispose { }

        val handler = Handler(Looper.getMainLooper())
        val startedAt = System.nanoTime()
        var frames = 0
        var slow = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            // app start (splash flight, first loads) is always heavy; judge the phone after it has settled
            if (System.nanoTime() - startedAt < 6_000_000_000L) return@OnFrameMetricsAvailableListener
            val ms = metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000L
            if (ms > 250) return@OnFrameMetricsAvailableListener   // a stall (loading, rotation), not rendering cost
            frames++
            if (ms > 24) slow++
            if (frames >= 90) {
                // more than a third of a sustained burst missed even a 60 Hz frame twice over
                if (slow * 3 > frames) handler.post { AdaptivePerf.cap() }
                frames = 0; slow = 0
            }
        }
        window.addOnFrameMetricsAvailableListener(listener, handler)
        onDispose { runCatching { window.removeOnFrameMetricsAvailableListener(listener) } }
    }
    // the lens shader is the costliest glass layer: while a list is moving it rests, and returns when the list stops
    val busy = AdaptivePerf.enabled && ScrollPerf.scrolling
    return if (AdaptivePerf.enabled && (AdaptivePerf.capped || busy) && requested == GlassMode.Liquid) GlassMode.Frosted else requested
}

/** true while any main list is being dragged or flung */
object ScrollPerf {
    var scrolling by androidx.compose.runtime.mutableStateOf(false)
}
