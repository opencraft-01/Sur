package com.primebox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Metadata layer: artwork, plot, cast and the release calendar all come from the
 * keyless meta API, while playback stays with the installed providers.
 *
 * Every lookup is cached, so scrolling a row costs one search per unique title and
 * nothing after that. A title is only accepted when the API's answer really is the
 * same title, so a regional film the API does not know keeps its provider poster
 * instead of getting someone else's.
 */
object Meta {

    /** A title that has not been released yet, with the date it arrives. */
    data class Upcoming(
        val title: String,
        val released: String,     // yyyy-MM-dd
        val poster: String,
        val kind: String,
        val detail: MetaApi.Detail
    ) {
        val imdbId: String get() = detail.imdbId
    }

    private val artworkCache = HashMap<String, String?>()
    private val detailCache = HashMap<String, MetaApi.Detail?>()
    private val searchCache = HashMap<String, MetaApi.SearchItem?>()
    private val lock = Any()

    @Volatile
    private var upcomingCache: List<Upcoming> = emptyList()

    @Volatile
    private var upcomingAt: Long = 0L

    /** Normalised key so "Avatar (2009)" and "avatar" hit the same cache entry. */
    fun key(title: String): String =
        title.lowercase(Locale.US)
            .replace(Regex("\\((\\d{4})\\)"), " ")
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\b(hindi|bengali|bangla|english|dual audio|dubbed|multi|telugu|tamil|web-?dl|hdrip|bluray|1080p|720p|480p)\\b"), " ")
            .replace(Regex("\\bseason\\s*\\d+\\b"), " ")
            .replace(Regex("\\bs\\d{1,2}\\b"), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** A four digit year written in the provider's title, if any. */
    private fun yearOf(title: String): String? =
        Regex("\\(((?:19|20)\\d{2})\\)").find(title)?.groupValues?.get(1)

    private fun sameTitle(query: String, candidate: String): Boolean {
        val q = key(query)
        val c = key(candidate)
        if (q.length < 3 || c.length < 3) return false
        return q == c || q.startsWith("$c ") || c.startsWith("$q ")
    }

    private suspend fun find(title: String): MetaApi.SearchItem? {
        val k = key(title)
        if (k.isBlank()) return null
        synchronized(lock) { if (searchCache.containsKey(k)) return searchCache[k] }
        val year = yearOf(title)
        val hits = runCatching { MetaApi.search(k, limit = 8) }.getOrDefault(emptyList())
        val usable = hits.filter { sameTitle(title, it.title) }
        val hit = usable.firstOrNull { year != null && it.year.startsWith(year) } ?: usable.firstOrNull()
        synchronized(lock) { searchCache[k] = hit }
        return hit
    }

    /**
     * The poster the meta API holds for this title, or null.
     * [maxQuality] gives the original file (hero, Detail); the default is the large
     * size, which is what a row card can actually show without downloading 800 KB each.
     */
    suspend fun artwork(title: String, maxQuality: Boolean = false): String? {
        val k = key(title)
        if (k.isBlank()) return null
        val known = synchronized(lock) { artworkCache.containsKey(k) }
        val base: String? = if (known) {
            synchronized(lock) { artworkCache[k] }
        } else {
            val hit = find(title)
            val url = hit?.posterHd?.takeIf { it.isNotBlank() } ?: hit?.poster?.takeIf { it.isNotBlank() }
            synchronized(lock) { artworkCache[k] = url }
            if (url != null) DevLog.log("META", "artwork for \"$title\" -> ${url.take(60)}")
            url
        }
        if (base == null) return null
        return if (maxQuality) base else base.replace("/poster/original/", "/poster/large/")
    }

    /** Full metadata for a title: plot, cast, rating, runtime, backdrop, trailer. */
    suspend fun detail(title: String): MetaApi.Detail? {
        val k = key(title)
        if (k.isBlank()) return null
        synchronized(lock) { if (detailCache.containsKey(k)) return detailCache[k] }
        val hit = find(title)
        if (hit == null) {
            synchronized(lock) { detailCache[k] = null }
            return null
        }
        val d = runCatching { MetaApi.detail(hit.imdbId, hit.kind) }
            .onFailure { DevLog.log("META", "detail failed for $title: ${it.message}") }
            .getOrNull()
        synchronized(lock) { detailCache[k] = d }
        return d
    }

    /**
     * Titles that have not opened yet, nearest first.
     *
     * Cinemeta's "year" catalog lists the newest titles by year, including ones that
     * are announced but not out. The ones from this year onward are read in full and
     * only those whose release date is still ahead are kept.
     */
    suspend fun upcoming(force: Boolean = false): List<Upcoming> {
        if (!force && upcomingCache.isNotEmpty() && System.currentTimeMillis() - upcomingAt < 6 * 3600_000L) {
            return upcomingCache
        }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val thisYear = today.take(4).toInt()
        val out = ArrayList<Upcoming>()
        runCatching {
            withContext(Dispatchers.IO) {
                // candidate ids from the newest catalog pages, movies and series
                val candidates = ArrayList<MetaApi.SearchItem>()
                for ((kind, pages) in listOf("movie" to 3, "series" to 1)) {
                    for (page in 0 until pages) {
                        val items = runCatching { MetaApi.catalog(kind, "year", skip = page * 50) }
                            .getOrDefault(emptyList())
                        if (items.isEmpty()) break
                        candidates += items
                    }
                }
                val futureYear = candidates.filter {
                    val y = Regex("(19|20)\\d{2}").find(it.year)?.value?.toIntOrNull() ?: 0
                    y >= thisYear
                }
                DevLog.log("META", "upcoming: ${candidates.size} catalog titles, ${futureYear.size} from $thisYear on")
                val gate = Semaphore(8)
                val wanted = futureYear.take(60)
                val details = coroutineScope {
                    wanted.map { item ->
                        async {
                            gate.withPermit {
                                runCatching { MetaApi.detail(item.imdbId, item.kind) }.getOrNull()
                            }
                        }
                    }.awaitAll()
                }
                for ((i, d) in details.withIndex()) {
                    if (d == null) continue
                    val released = d.released.take(10)
                    if (released.length < 10 || released < today) continue
                    out += Upcoming(
                        title = d.title.ifBlank { wanted[i].title },
                        released = released,
                        poster = d.poster,
                        kind = wanted[i].kind,
                        detail = d
                    )
                }
            }
        }.onFailure { DevLog.log("META", "upcoming failed: ${it.message}") }
        out.sortBy { it.released }
        val result = out.distinctBy { it.imdbId }.take(16)
        upcomingCache = result
        upcomingAt = System.currentTimeMillis()
        DevLog.log("META", "upcoming: ${result.size} titles")
        return result
    }

    /**
     * The day a title opens (yyyy-MM-dd) according to the meta API, or null. Only used when the
     * extension itself does not say; the extension's own date always wins.
     */
    suspend fun releaseDate(title: String): String? {
        val d = detail(title) ?: return null
        return d.released.take(10).takeIf { it.length == 10 }
    }
}
