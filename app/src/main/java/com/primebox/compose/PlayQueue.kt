package com.primebox.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Collections

/**
 * The episodes of the series being watched, so the player's Previous / Next buttons mean the previous and the
 * next episode. A film (or a file from the phone) has no queue and the two buttons are hidden.
 */
object PlayQueue {
    data class Entry(val title: String, val data: String)

    private var api: MainAPI? = null
    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set
    var index by mutableIntStateOf(-1)

    /** the resolution being watched; the next episode starts at the closest one it has */
    private var quality: Int = 0

    val hasPrevious: Boolean get() = index > 0 && entries.isNotEmpty()
    val hasNext: Boolean get() = index >= 0 && index < entries.lastIndex

    fun set(api: MainAPI?, entries: List<Entry>, index: Int, quality: Int) {
        this.api = api
        this.entries = entries
        this.index = index
        this.quality = quality
    }

    fun clear() {
        api = null
        entries = emptyList()
        index = -1
    }

    fun titleAt(i: Int): String? = entries.getOrNull(i)?.title

    /** The link of episode [i], at the quality closest to the one playing now; null when the source gives none. */
    suspend fun linkFor(i: Int): ExtractorLink? {
        val entry = entries.getOrNull(i) ?: return null
        val provider = api ?: return null
        val found = withContext(Dispatchers.IO) {
            val out = Collections.synchronizedList(ArrayList<ExtractorLink>())
            runCatching {
                withTimeout(20_000) {
                    provider.loadLinks(entry.data, false, { _: SubtitleFile -> }, { out.add(it) })
                }
            }
            out.filterNot { it.name.contains("dash", true) || it.url.contains(".mpd", true) }
        }
        if (found.isEmpty()) return null
        if (quality <= 0) return found.maxByOrNull { it.quality }
        return found.minWithOrNull(
            compareBy<ExtractorLink> { kotlin.math.abs(it.quality - quality) }.thenByDescending { it.quality }
        )
    }
}
