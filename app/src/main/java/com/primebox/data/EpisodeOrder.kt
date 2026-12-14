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
}
