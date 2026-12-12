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

    /** Back to every installed source at once. */
    fun selectAll() {
        Store.providerMode = "all"
    }

    /**
     * Restores the saved provider. Matching is by the stable key first (several
     * extensions can share a display name), then by name. The fallback is for
     * display only: it must never overwrite what the user picked, otherwise a
     * startup race with plugin loading silently changes the selection.
     */
    /**
     * The providers the app actually uses. "all" (the default) returns every loaded
     * provider so home, search and details aggregate them; picking one provider
     * narrows the app to it.
     */
    /**
     * MovieBox and FlixFox lead every list (home rows, search) so their content is
     * what the user sees first; everything else follows in its natural order.
     */
    fun ordered(list: List<MainAPI>): List<MainAPI> {
        val rank = { p: MainAPI ->
            when {
                p.name.contains("MovieBox", true) -> 0
                p.name.contains("FlixFox", true) -> 1
                else -> 2
            }
        }
        return list.sortedBy { rank(it) }
    }

    fun enabled(): List<MainAPI> {
        val list = all()
        val mode = Store.providerMode
        if (mode.isBlank()) {
            // the home screen opens on MovieBox unless the user picked something else
            val main = list.firstOrNull { it.name.contains("MovieBox", true) } ?: list.first()
            return listOf(main)
        }
        if (mode == "all") return ordered(list)
        val match = list.firstOrNull { keyOf(it) == mode } ?: list.firstOrNull { it.name == mode }
        return match?.let { listOf(it) } ?: list
    }

    fun setMode(mode: String) {
        Store.providerMode = mode
        if (mode != "all") {
            all().firstOrNull { keyOf(it) == mode }?.let { select(it) }
        }
    }

    fun active(): MainAPI? {
        val list = all()
        if (list.isEmpty()) return null

        val savedKey = Store.activeProviderKey
        if (!savedKey.isNullOrBlank()) {
            list.firstOrNull { keyOf(it) == savedKey }?.let { return it }
        }
        val savedName = Store.activeProvider
        if (!savedName.isNullOrBlank()) {
            list.firstOrNull { it.name == savedName }?.let { return it }
        }
        return list.firstOrNull()
    }

    /** True when [api] is the currently selected provider (stable-key match, not just the name). */
    fun isActive(api: MainAPI): Boolean = active()?.let { keyOf(it) == keyOf(api) } == true
}
