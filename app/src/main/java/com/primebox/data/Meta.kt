package com.primebox.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Metadata layer: artwork, plot, cast and the release calendar all come from the
 * keyless meta API, while playback stays with the installed providers.
 *
 * Every lookup is cached, so scrolling a row costs one search per unique title and
 * nothing after that.
 */
object Meta {

    /** A title that has not been released yet, with the date it arrives. */
    data class Upcoming(
        val title: String,
        val year: String,
        val released: String,
        val poster: String,
        val kind: String,
        val imdbId: String
    )

    private val artworkCache = HashMap<String, String?>()
    private val detailCache = HashMap<String, MetaApi.Detail?>()
    private val searchCache = HashMap<String, MetaApi.SearchItem?>()

    @Volatile
    private var upcomingCache: List<Upcoming> = emptyList()

    @Volatile
    private var upcomingAt: Long = 0L

    /** Normalised key so "Avatar (2009)" and "avatar" hit the same cache entry. */
    private fun key(title: String): String =
        title.lowercase(Locale.US)
            .replace(Regex("\\((\\d{4})\\)"), " ")
            .replace(Regex("\\[(hindi|english|multi|dual|telugu|tamil)\\]"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private suspend fun find(title: String): MetaApi.SearchItem? {
        val k = key(title)
        if (k.isBlank()) return null
        if (searchCache.containsKey(k)) return searchCache[k]
        val hit = runCatching { MetaApi.search(k, limit = 5).firstOrNull() }.getOrNull()
        searchCache[k] = hit
        return hit
    }

    /** The largest poster the meta API can offer for this title, or null. */
    suspend fun artwork(title: String): String? {
        val k = key(title)
        if (k.isBlank()) return null
        if (artworkCache.containsKey(k)) return artworkCache[k]
        val hit = find(title)
        val url = hit?.posterHd?.takeIf { it.isNotBlank() } ?: hit?.poster?.takeIf { it.isNotBlank() }
        artworkCache[k] = url
        if (url != null) DevLog.log("META", "artwork for \"$title\" -> ${url.take(60)}")
        return url
    }

    /** Full metadata for a title: plot, cast, rating, runtime, backdrop, trailer. */
    suspend fun detail(title: String): MetaApi.Detail? {
        val k = key(title)
        if (k.isBlank()) return null
        if (detailCache.containsKey(k)) return detailCache[k]
        val hit = find(title) ?: return null
        val d = runCatching { MetaApi.detail(hit.imdbId, hit.kind) }
            .onFailure { DevLog.log("META", "detail failed for $title: ${it.message}") }
            .getOrNull()
        detailCache[k] = d
        return d
    }

    /**
     * Titles that have not opened yet, nearest first. Cinemeta reports the release
     * date in each detail, so the catalog is read and the future ones are kept.
     */
    suspend fun upcoming(force: Boolean = false): List<Upcoming> {
        if (!force && upcomingCache.isNotEmpty() && System.currentTimeMillis() - upcomingAt < 6 * 3600_000L) {
            return upcomingCache
        }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val out = ArrayList<Upcoming>()
        runCatching {
            val catalog = MetaApi.catalog("movie", "top", skip = 0)
            for (item in catalog.take(24)) {
                if (out.size >= 10) break
                val d = runCatching { MetaApi.detail(item.imdbId, "movie") }.getOrNull() ?: continue
                val released = d.released
                if (released.isBlank()) continue
                if (released >= today) {
                    out += Upcoming(
                        title = d.title.ifBlank { item.title },
                        year = d.year,
                        released = released,
                        poster = d.poster,
                        kind = "movie",
                        imdbId = d.imdbId
                    )
                }
            }
        }.onFailure { DevLog.log("META", "upcoming failed: ${it.message}") }
        out.sortBy { it.released }
        upcomingCache = out
        upcomingAt = System.currentTimeMillis()
        DevLog.log("META", "upcoming: ${out.size} titles")
        return out
    }
}
