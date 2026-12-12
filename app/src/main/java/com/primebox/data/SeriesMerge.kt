package com.primebox.data

import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse

/**
 * MovieBox and similar providers publish one entry per season ("Panchayat S1", "Panchayat S2" …)
 * and leave the episodes without a season number. This gathers those sibling entries and
 * merges their episodes into one season-tagged list, so the details page can show a season
 * selector instead of a single flat episode list.
 */
object SeriesMerge {

    private val seasonRx = Regex("(?i)(?:\\bs\\s?(\\d{1,2})\\b|season\\s*(\\d{1,2}))")
    private val noiseRx = Regex(
        "(?i)\\b(s\\s?\\d{1,2}|season\\s*\\d{1,2}|complete|all seasons|hindi|english|dual|multi|dubbed|web\\s?series|series)\\b"
    )

    /** "Panchayat S2 (Hindi)" -> "panchayat" */
    fun baseName(title: String): String =
        title.replace(seasonRx, " ")
            .replace(noiseRx, " ")
            .replace(Regex("[\\(\\)\\[\\]\\-–_|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()

    /** The season a result title claims, or null when it names none. */
    fun seasonOf(title: String): Int? =
        seasonRx.find(title)?.let { m ->
            (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
        }

    /**
     * Every episode of every season of this series, season-tagged. Returns an empty list
     * when the provider already reports seasons, or when no sibling entries exist.
     */
    suspend fun merged(api: MainAPI, title: String, alreadySeasons: Boolean): List<Episode> {
        if (alreadySeasons) return emptyList()
        val base = baseName(title)
        if (base.isBlank()) return emptyList()

        val hits = runCatching { api.search(base) }.getOrNull().orEmpty()
            .filter { baseName(it.name).startsWith(base) }
            .filter { seasonOf(it.name) != null }
            .take(8)
        if (hits.size < 2) return emptyList()

        val out = LinkedHashMap<String, Episode>()
        for (hit in hits) {
            val season = seasonOf(hit.name) ?: 1
            val loaded = runCatching { api.load(hit.url) }.getOrNull() as? TvSeriesLoadResponse ?: continue
            loaded.episodes.forEachIndexed { index, ep ->
                val number = ep.episode ?: (index + 1)
                out.putIfAbsent(
                    "$season-$number",
                    Episode(
                        data = ep.data,
                        name = ep.name,
                        season = season,
                        episode = number,
                        posterUrl = ep.posterUrl,
                        description = ep.description
                    )
                )
            }
        }
        if (out.isEmpty()) return emptyList()
        DevLog.log("SERIES", "merged ${hits.size} entries into ${out.size} episodes for \"$title\"")
        return out.values.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
    }
}
