package com.primebox.app.features.plugins.cloudstream

import android.content.Context
import com.primebox.app.features.addons.httpGetText
import com.primebox.app.features.plugins.PluginRuntimeResult
import com.primebox.app.features.plugins.PluginScraper
import com.primebox.app.features.tmdb.TmdbMetadataService
import com.primebox.app.features.tmdb.TmdbSettingsRepository
import com.primebox.app.features.tmdb.buildTmdbUrl
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Android implementation: CloudStream `.cs3` extensions are listed and executed through the
 * same [PluginScraper] / [PluginRuntimeResult] pipeline the JavaScript scrapers use.
 */
internal actual object CloudStreamScrapers {

    private val json = Json { ignoreUnknownKeys = true }

    actual val isSupported: Boolean = true

    actual fun initialize() {
        val context = applicationContext() ?: return
        CloudStreamEngine.initialize(context)
    }

    /** Explicit wiring for the Android flavour; the lazy lookup below covers the rest. */
    fun attach(context: Context) {
        CloudStreamEngine.initialize(context)
    }

    private fun applicationContext(): Context? = runCatching {
        Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication")
            .invoke(null) as? Context
    }.getOrNull()

    actual fun scrapers(): List<PluginScraper> {
        initialize()
        val disabled = CloudStreamEngine.disabledProviders()
        return CloudStreamEngine.providers().map { provider ->
            PluginScraper(
                id = CLOUDSTREAM_SCRAPER_PREFIX + provider.internalName,
                repositoryUrl = provider.repositoryUrl,
                name = provider.name,
                description = "CloudStream extension · ${provider.mainUrl}",
                version = "1",
                filename = provider.internalName,
                supportedTypes = provider.tvTypes.map(::supportedType).distinct(),
                enabled = provider.internalName !in disabled,
                manifestEnabled = true,
                hasSettings = false,
                logo = null,
                contentLanguage = emptyList(),
                formats = null,
                code = "",
            )
        }
    }

    private fun supportedType(tvType: String): String = when (tvType.lowercase()) {
        "movie", "animemovie", "documentary" -> "movie"
        else -> "tv"
    }

    actual fun repositories(): List<String> {
        initialize()
        return CloudStreamEngine.repositories()
    }

    actual fun addRepository(rawUrl: String): Result<Int> {
        initialize()
        return CloudStreamEngine.installRepository(rawUrl)
    }

    actual fun removeRepository(rawUrl: String) {
        initialize()
        CloudStreamEngine.removeRepository(rawUrl)
    }

    actual fun setScraperEnabled(scraperId: String, enabled: Boolean) {
        initialize()
        val internalName = scraperId.removePrefix(CLOUDSTREAM_SCRAPER_PREFIX)
        CloudStreamEngine.setProviderEnabled(internalName, enabled)
    }

    actual suspend fun execute(
        scraper: PluginScraper,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): Result<List<PluginRuntimeResult>> {
        initialize()
        val internalName = scraper.id.removePrefix(CLOUDSTREAM_SCRAPER_PREFIX)
        val provider = CloudStreamEngine.provider(internalName)
            ?: return Result.failure(IllegalStateException("CloudStream provider not loaded: $internalName"))

        val title = resolveTitle(tmdbId, mediaType)
            ?: return Result.failure(IllegalStateException("Could not resolve a title for TMDB $tmdbId"))

        return runCatching {
            CloudStreamBridge.execute(
                provider = provider,
                title = title,
                mediaType = mediaType,
                season = season,
                episode = episode,
            )
        }
    }

    private suspend fun resolveTitle(tmdbId: String, mediaType: String): String? {
        val type = if (mediaType == "tv") "tv" else "movie"
        TmdbMetadataService.cachedOriginalTitle(tmdbId, type)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val apiKey = TmdbSettingsRepository.effectiveApiKey()
        if (apiKey.isBlank()) return null

        val url = buildTmdbUrl(endpoint = "$type/${tmdbId.trim()}", apiKey = apiKey)
        val body = runCatching { httpGetText(url) }.getOrNull() ?: return null
        return runCatching {
            val element = json.parseToJsonElement(body).jsonObject
            (element["title"] ?: element["name"])?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
