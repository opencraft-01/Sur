package com.primebox.app.features.downloads

internal expect object DownloadsClock {
    fun nowEpochMs(): Long
}
