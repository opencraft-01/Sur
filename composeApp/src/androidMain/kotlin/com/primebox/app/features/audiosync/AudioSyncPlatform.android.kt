package com.primebox.app.features.audiosync

import com.primebox.app.features.player.PlayerSettingsStorage

internal actual fun ensureAudioSyncInitialized() {
    PlayerSettingsStorage.applicationContext()?.let(AudioSyncFallback::initialize)
}
