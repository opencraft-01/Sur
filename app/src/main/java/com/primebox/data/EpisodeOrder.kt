package com.primebox.data

import com.lagradost.cloudstream3.Episode

/** How CloudStream lists an extension's episodes (ResultViewModel2): its order, its de-duplication and its naming. */
object EpisodeOrder {

    /**
     * Sorted by season, then episode number (an episode without a number takes its place in the sorted list);
     * a second entry for the same season and number is dropped. Every episode comes back with its number filled in.
     */
    fun csList(list: List<Episode>): List<Episode> {
        if (list.isEmpty()) return list
        val sorted = list.sortedBy { (it.season ?: 0) * 10_000 + (it.episode ?: 0) }
        val seen = HashSet<Int>()
        val out = ArrayList<Episode>(sorted.size)
        for ((index, ep) in sorted.withIndex()) {
            val number = ep.episode ?: (index + 1)
            val id = (ep.season ?: 0) * 100_000 + number
            if (!seen.add(id)) continue
            out.add(if (ep.episode == number) ep else ep.copy(episode = number))
        }
        return out
    }

    private val plain = Regex("^[eE]pisode [0-9]*(.*)")

    /** CloudStream's filterName: a name that is only "Episode N" counts as no name. */
    private fun clean(name: String?): String? {
        if (name == null) return null
        plain.find(name)?.groupValues?.get(1)?.let { if (it.isEmpty()) return null }
        return name
    }

    /** "Episode 3" when there is no real name, otherwise "3. The name". */
    fun label(name: String?, number: Int): String {
        val n = clean(name)
        return if (n == null) "Episode $number" else "$number. $n"
    }

    /** CloudStream's seasonToTxt. */
    fun seasonLabel(names: List<com.lagradost.cloudstream3.SeasonData>?, season: Int?): String {
        if (season == 0) return "No Season"
        val d = names?.firstOrNull { it.season == season }
        return if (d?.name != null && d.displaySeason == null) d.name!!
        else "Season ${d?.displaySeason ?: season}${d?.name?.let { " $it" } ?: ""}"
    }

    enum class Sort(val menu: String, val button: (Boolean) -> String) {
        NumberAsc("Episode (Ascending)", { "Ep \u2191" }),
        NumberDesc("Episode (Descending)", { "Ep \u2193" }),
        RatingHigh("Rating (Highest)", { "Rating \u2193" }),
        RatingLow("Rating (Lowest)", { "Rating \u2191" }),
        DateNewest("Air Date (Newest)", { "Date \u2193" }),
        DateOldest("Air Date (Oldest)", { "Date \u2191" })
    }

    /** Rating and date sorting only appear when some episode has that data; number sorting always. */
    fun sortOptions(list: List<Episode>): List<Sort> = buildList {
        add(Sort.NumberAsc); add(Sort.NumberDesc)
        if (list.any { it.score != null }) { add(Sort.RatingHigh); add(Sort.RatingLow) }
        if (list.any { it.date != null && it.date != 0L }) { add(Sort.DateNewest); add(Sort.DateOldest) }
    }

    fun sorted(list: List<Episode>, sort: Sort): List<Episode> = when (sort) {
        Sort.NumberAsc -> list.sortedBy { it.episode ?: 0 }
        Sort.NumberDesc -> list.sortedByDescending { it.episode ?: 0 }
        Sort.RatingHigh -> list.sortedByDescending { it.score?.toDouble() ?: 0.0 }
        Sort.RatingLow -> list.sortedBy { it.score?.toDouble() ?: 0.0 }
        Sort.DateNewest -> list.sortedByDescending { it.date ?: 0L }
        Sort.DateOldest -> list.sortedBy { it.date ?: 0L }
    }

    const val RANGE_SIZE = 20

    /** Up to 30 episodes show at once; more are split in ranges of 20 ("1-20", "21-40"), a short tail joins the last range. */
    fun ranges(ascending: List<Episode>): List<List<Episode>> {
        if (ascending.size <= RANGE_SIZE + 10) return listOf(ascending)
        val chunks = ascending.chunked(RANGE_SIZE).toMutableList()
        if (chunks.size > 1 && chunks.last().size <= 10) {
            val tail = chunks.removeAt(chunks.lastIndex)
            chunks[chunks.lastIndex] = chunks.last() + tail
        }
        return chunks
    }

    fun rangeLabel(chunk: List<Episode>): String =
        "${chunk.minOf { it.episode ?: 0 }}-${chunk.maxOf { it.episode ?: 0 }}"
}
