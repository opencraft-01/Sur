package com.primebox.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.primebox.data.Store

/** In-app text size on top of the system one; read in composition, so changing it resizes every screen at once. */
object TextPrefs {
    var scale by mutableFloatStateOf(Store.textScale)
        private set

    fun set(value: Float) {
        scale = value
        Store.textScale = value
    }

    fun name(v: Float) = when {
        v < 0.95f -> "Small"
        v < 1.05f -> "Default"
        v < 1.2f -> "Large"
        else -> "Huge"
    }
}
