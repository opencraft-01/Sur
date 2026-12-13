package com.primebox.ext

import com.lagradost.cloudstream3.MainAPI
import com.primebox.data.Store

object Providers {

    /** Anything that marks a provider as adult-only, checked in several places. */
    private val adultMarkers = listOf(
        "corn", "porn", "xxx", "adult", "nsfw", "hentai", "jav", "sex",
        "eporner", "xhamster", "missav", "mxporn", "xvideos", "xnxx",
        "desiporn", "desi-porn", "erotic", "18plus", "18+"
    )

    /**
     * A provider is adult if its display name, its class name or the plugin file it
     * came from carries one of the markers. Checking all three matters: the display
     * name is often just "Hub" or "Desi", while the class keeps the real identity.
     */
    private fun isAdultProvider(api: MainAPI): Boolean {
        val haystack = buildString {
            append(api.name.lowercase())
            append(' ')
            append(api.javaClass.name.lowercase())
            append(' ')
            append((api.sourcePlugin ?: "").lowercase())
        }
        return adultMarkers.any { haystack.contains(it) }
    }

    fun all(): List<MainAPI> {
        val every = ExtensionManager.providers()
        if (!Store.adultMode) {
            // normal mode: the adult providers are never contacted at all
            return every.filterNot { isAdultProvider(it) }.sortedBy { it.name }
        }
        val adult = every.filter { isAdultProvider(it) }.sortedBy { it.name }
        // never leave the app with nothing to show: if no provider looks adult,
        // fall back to the full list instead of an empty screen
        return if (adult.isNotEmpty()) adult else every.sortedBy { it.name }
    }

    /** Stable identity: provider class + the plugin file it came from. */
    private fun keyOf(api: MainAPI): String =
        "${api.javaClass.name}|${api.sourcePlugin ?: ""}"

    /** Choosing a source saves it and makes it the extension the app uses. */
    fun select(api: MainAPI) {
        Store.activeProvider = api.name
        Store.activeProviderKey = keyOf(api)
        Store.providerMode = keyOf(api)
    }

    /** True when a plugin / provider name looks adult-only (used for plugins that are not loaded). */
    fun looksAdult(text: String): Boolean {
        val t = text.lowercase()
        return adultMarkers.any { t.contains(it) }
    }

    /**
     * The one provider the app runs: the saved selection (stable key first, then name), otherwise
     * FlixFox, otherwise whatever is loaded. Every other loaded provider is simply not contacted.
     */
    private fun chosen(list: List<MainAPI>): MainAPI? {
        if (list.isEmpty()) return null
        val key = Store.activeProviderKey?.takeIf { it.isNotBlank() }
            ?: Store.providerMode.takeIf { it.isNotBlank() }
        if (key != null) list.firstOrNull { keyOf(it) == key }?.let { return it }
        val name = Store.activeProvider
        if (!name.isNullOrBlank()) list.firstOrNull { it.name == name }?.let { return it }
        return list.firstOrNull { it.name.contains(ExtensionManager.DEFAULT_SOURCE, true) } ?: list.firstOrNull()
    }

    private fun rank(api: MainAPI): Int {
        val n = api.name.lowercase()
        return when {
            n.contains("moviebox") -> 0
            n.contains("flixfox") -> 1
            n.contains("filmyfly") -> 2
            n.contains("filmyzilla") -> 3
            n.contains("uhd") -> 4
            else -> 5
        }
    }

    /**
     * Home, details and source tests run on MovieBox AND FlixFox together, so both feed the same screens.
     * When neither is installed the one chosen provider is used, as before.
     */
    fun enabled(): List<MainAPI> {
        val both = all().filter { rank(it) <= 1 }.sortedBy { rank(it) }
        return both.ifEmpty { listOfNotNull(chosen(all())) }
    }

    /** Search order: MovieBox and FlixFox first, then FilmyFly, FilmyZilla and UHD, then any other loaded source. */
    fun searchOrder(): List<MainAPI> {
        val first = enabled()
        val rest = all().filter { a -> first.none { keyOf(it) == keyOf(a) } }
            .filter { rank(it) in 2..4 }.sortedBy { rank(it) }
        return first + rest
    }

    /** Position of a result's source in [searchOrder], so results come in the same order. */
    fun searchRank(apiName: String?): Int {
        val n = apiName.orEmpty().lowercase()
        return when {
            n.contains("moviebox") -> 0
            n.contains("flixfox") -> 1
            n.contains("filmyfly") -> 2
            n.contains("filmyzilla") -> 3
            n.contains("uhd") -> 4
            else -> 5
        }
    }

    fun setMode(mode: String) {
        Store.providerMode = mode
        all().firstOrNull { keyOf(it) == mode }?.let { select(it) }
    }

    fun active(): MainAPI? = chosen(all())

    /** True when [api] is the currently selected provider (stable-key match, not just the name). */
    fun isActive(api: MainAPI): Boolean = active()?.let { keyOf(it) == keyOf(api) } == true
}
