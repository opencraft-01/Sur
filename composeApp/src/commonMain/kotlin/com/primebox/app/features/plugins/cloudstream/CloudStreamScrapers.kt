package com.primebox.app.features.plugins.cloudstream

import com.primebox.app.features.plugins.PluginRuntimeResult
import com.primebox.app.features.plugins.PluginScraper
import com.primebox.app.features.plugins.PluginsUiState

/** Every CloudStream provider is exposed to the rest of the app under this id prefix. */
internal const val CLOUDSTREAM_SCRAPER_PREFIX = "cs:"

internal fun isCloudStreamScraperId(scraperId: String?): Boolean =
    scraperId?.startsWith(CLOUDSTREAM_SCRAPER_PREFIX) == true

/**
 * Bridge between CloudStream `.cs3` extensions and the plugin pipeline the app already has.
 *
 * CloudStream providers are listed, executed and streamed exactly like a JavaScript scraper,
 * so the streams screen, the grouping, the toggles and the settings pages need no special case.
 */
internal expect object CloudStreamScrapers {
    /** False on platforms where the dex-based extension engine cannot run. */
    val isSupported: Boolean

    fun initialize()

    /** Loaded providers, in the same shape as the app's JavaScript scrapers. */
    fun scrapers(): List<PluginScraper>

    fun repositories(): List<String>

    fun addRepository(rawUrl: String): Result<Int>

    fun removeRepository(rawUrl: String)

    fun setScraperEnabled(scraperId: String, enabled: Boolean)

    suspend fun execute(
        scraper: PluginScraper,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): Result<List<PluginRuntimeResult>>
}

/** CloudStream scrapers are never written to the stored plugin state; the engine owns them. */
internal fun PluginsUiState.withoutCloudStreamScrapers(): PluginsUiState =
    if (scrapers.none { isCloudStreamScraperId(it.id) }) {
        this
    } else {
        copy(scrapers = scrapers.filterNot { isCloudStreamScraperId(it.id) })
    }

/** Appends the loaded CloudStream providers to the scraper list the UI renders. */
internal fun PluginsUiState.withCloudStreamScrapers(): PluginsUiState {
    val cloudStream = CloudStreamScrapers.scrapers()
    val base = withoutCloudStreamScrapers()
    return if (cloudStream.isEmpty()) base else base.copy(scrapers = base.scrapers + cloudStream)
}
