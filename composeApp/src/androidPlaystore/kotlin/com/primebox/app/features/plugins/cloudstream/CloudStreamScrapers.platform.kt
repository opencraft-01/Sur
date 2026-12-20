package com.primebox.app.features.plugins.cloudstream

import com.primebox.app.features.plugins.PluginRuntimeResult
import com.primebox.app.features.plugins.PluginScraper

/**
 * The extension engine loads Android dex archives, so every other target reports no
 * CloudStream scrapers instead of failing. The shared code paths stay identical.
 */
internal actual object CloudStreamScrapers {
    actual val isSupported: Boolean = false
    actual fun initialize() = Unit
    actual fun scrapers(): List<PluginScraper> = emptyList()
    actual fun repositories(): List<String> = emptyList()
    actual fun addRepository(rawUrl: String): Result<Int> =
        Result.failure(UnsupportedOperationException("CloudStream extensions are Android only"))
    actual fun removeRepository(rawUrl: String) = Unit
    actual fun setScraperEnabled(scraperId: String, enabled: Boolean) = Unit
    actual suspend fun execute(
        scraper: PluginScraper,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): Result<List<PluginRuntimeResult>> =
        Result.failure(UnsupportedOperationException("CloudStream extensions are Android only"))
}
