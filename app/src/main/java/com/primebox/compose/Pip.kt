package com.primebox.compose

import android.app.Activity
import android.app.PictureInPictureParams
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One place that owns system picture-in-picture.
 *
 *  - The player reports through [update] whether a film is really running. While it is, [armed] is true.
 *  - Android 12+ enters the popup by itself when the user leaves the app (home button / gesture),
 *    because we arm auto-enter. Older versions get it from MainActivity.onUserLeaveHint.
 *  - [inPip] mirrors the real window state (MainActivity.onPictureInPictureModeChanged), so the UI can
 *    show only the picture while it is a small window.
 */
object Pip {
    var inPip by mutableStateOf(false)

    @Volatile
    var armed = false
        private set

    private var ratio = Rational(16, 9)
    private var rect: Rect? = null

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    fun update(activity: Activity?, playing: Boolean, width: Int, height: Int, sourceRect: Rect?) {
        armed = playing
        if (width > 0 && height > 0) {
            // the system only accepts ratios between ~0.42 and 2.39
            val r = width.toFloat() / height.toFloat()
            ratio = if (r in 0.43f..2.38f) Rational(width, height) else Rational(16, 9)
        }
        if (sourceRect != null) rect = sourceRect
        push(activity)
    }

    /** Where the film sits on screen right now, so the popup grows out of / shrinks into exactly that box. */
    fun hint(activity: Activity?, r: Rect) {
        rect = r
        push(activity)
    }

    fun disarm(activity: Activity?) {
        armed = false
        push(activity)
    }

    private fun params(autoEnter: Boolean): PictureInPictureParams {
        val b = PictureInPictureParams.Builder().setAspectRatio(ratio)
        rect?.let { b.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(autoEnter)
        return b.build()
    }

    private fun push(activity: Activity?) {
        if (activity == null || !supported) return
        runCatching { activity.setPictureInPictureParams(params(armed)) }
    }

    /** Shrinks the app into the popup. False when nothing is playing or the system refuses. */
    fun enter(activity: Activity?): Boolean {
        if (activity == null || !supported || !armed) return false
        if (activity.isInPictureInPictureMode) return true
        return runCatching { activity.enterPictureInPictureMode(params(true)) }.getOrDefault(false)
    }
}
