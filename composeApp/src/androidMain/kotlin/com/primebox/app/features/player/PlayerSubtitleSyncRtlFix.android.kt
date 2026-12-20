package com.primebox.app.features.player

internal actual fun fixSubtitleSyncCuesForDisplay(cues: List<SubtitleSyncCue>): List<SubtitleSyncCue> =
    PlayerSubtitleRtlFix.fixSyncCues(cues)
