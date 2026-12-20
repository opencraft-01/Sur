package com.primebox.app.features.watchprogress

internal expect object WatchProgressClock {
    fun nowEpochMs(): Long
}
