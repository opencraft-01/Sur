package com.primebox.ext

import com.lagradost.cloudstream3.MainAPI
import com.primebox.data.Store

object Providers {

    /** Providers whose whole catalogue is adult content. */
    private val adultProviderNames = setOf(
        "cornhub", "eporner", "xhamster", "missav", "bestjavporn", "jav.guru",
        "jav guru", "mxporn", "pornhub", "xvideos", "xnxx", "hentai"
    )

    private fun isAdultProvider(api: MainAPI): Boolean {
        val n = api.name.lowercase()
        return adultProviderNames.any { n.contains(it) }
    }

    fun all(): List<MainAPI> = ExtensionManager.providers()
        // with adult mode off these are never contacted at all, so the home screen
        // stops firing dozens of pointless requests at startup
        .filter { if (Store.adultMode) isAdultProvider(it) else !isAdultProvider(it) }
        .sortedBy { it.name }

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
    fun enabled(): List<MainAPI> {
        val list = all()
        val mode = Store.providerMode
        if (mode.isBlank()) {
            // the home screen opens on MovieBox unless the user picked something else
            val main = list.firstOrNull { it.name.contains("MovieBox", true) } ?: list.first()
            return listOf(main)
        }
        if (mode == "all") return list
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
