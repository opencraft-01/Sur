package com.primebox.data

/** One place that decides how an episode is named, so Detail, the series sheet and Downloads always agree. */
object EpisodeLabels {
    private val SHORT = Regex("^(S\\d+\\s*)?E(p(isode)?)?\\.?\\s*\\d+$", RegexOption.IGNORE_CASE)
    private val WORD = Regex("^Episode\\s*\\d+$", RegexOption.IGNORE_CASE)

    /** Providers often call an episode just "E1" or "S5E1": that is a number, not a title. */
    fun isPlaceholder(name: String?): Boolean {
        val n = name?.trim().orEmpty()
        return n.isBlank() || SHORT.matches(n) || WORD.matches(n)
    }

    /** "Episode 3", or "S2 Episode 3" when the title has more than one season. */
    fun short(season: Int?, number: Int, multiSeason: Boolean): String =
        (if (multiSeason && season != null) "S$season " else "") + "Episode $number"

    /** [short] plus the episode's own title when the provider gave a real one: "Episode 3 · The Election". */
    fun full(season: Int?, number: Int, name: String?, multiSeason: Boolean): String =
        short(season, number, multiSeason) + (if (isPlaceholder(name)) "" else " · ${name!!.trim()}")
}
