package com.primebox.app.features.plugins.cloudstream

import com.primebox.app.features.plugins.PluginRuntimeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.lang.reflect.Method

/**
 * Calls a loaded CloudStream provider and returns the same shape a JavaScript scraper returns.
 *
 * Everything goes through reflection: an extension is compiled against CloudStream's own
 * classes, so no provider type can be referenced at compile time here. Every call is bounded
 * by a timeout and every failure yields an empty list — a broken extension never stalls a screen.
 */
internal object CloudStreamBridge {

    private const val CALL_TIMEOUT_MS = 25_000L

    private data class SearchItem(val title: String, val url: String, val poster: String?)

    suspend fun execute(
        provider: CloudStreamProvider,
        title: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): List<PluginRuntimeResult> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(CALL_TIMEOUT_MS) {
                val match = findMatch(provider, title) ?: return@withTimeout emptyList()
                val details = invoke(provider.api, "load", match.url) ?: return@withTimeout emptyList()

                val playableUrl = if (mediaType == "tv" && season != null && episode != null) {
                    pickEpisodeUrl(details, season, episode) ?: match.url
                } else {
                    match.url
                }

                val loaded = if (playableUrl != match.url) {
                    invoke(provider.api, "load", playableUrl) ?: details
                } else {
                    details
                }

                sources(provider, loaded, playableUrl)
            }
        }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- search

    private fun findMatch(provider: CloudStreamProvider, title: String): SearchItem? {
        val response = invoke(provider.api, "search", title) ?: return null
        val items = (field(response, "items") as? List<*>)
            ?.mapNotNull { it?.let(::toSearchItem) }
            ?: emptyList()
        if (items.isEmpty()) return null

        val wanted = normalize(title)
        return items.firstOrNull { normalize(it.title) == wanted }
            ?: items.firstOrNull { normalize(it.title).startsWith(wanted) }
            ?: items.firstOrNull { normalize(it.title).contains(wanted) }
            ?: items.firstOrNull()
    }

    private fun toSearchItem(card: Any): SearchItem? = runCatching {
        val title = field(card, "name") as? String ?: return null
        val url = field(card, "url") as? String ?: return null
        SearchItem(title, url, field(card, "posterUrl") as? String)
    }.getOrNull()

    // ---------------------------------------------------------------- episodes

    private fun pickEpisodeUrl(details: Any, season: Int, episode: Int): String? {
        val episodes = (field(details, "episodes") as? List<*>)
            ?.mapNotNull { it }
            ?: return null

        val withSeason = episodes.firstOrNull { item ->
            (field(item, "season") as? Int) == season && (field(item, "episode") as? Int) == episode
        }
        val exact = withSeason ?: episodes.firstOrNull { item ->
            (field(item, "episode") as? Int) == episode
        }
        return exact?.let { field(it, "url") as? String }
    }

    // ---------------------------------------------------------------- sources

    private fun sources(provider: CloudStreamProvider, details: Any, url: String): List<PluginRuntimeResult> {
        val collected = mutableListOf<PluginRuntimeResult>()

        // Preferred path: the extension exposes loadLinks and hands back ExtractorLink objects.
        runCatching {
            val method = findMethod(provider.api, "loadLinks", 4) ?: return@runCatching
            val links = mutableListOf<Any>()
            val subtitles = mutableListOf<Any>()
            method.invoke(
                provider.api,
                url,
                emptyMap<String, String>(),
                { link: Any -> links += link },
                { subtitle: Any -> subtitles += subtitle },
            )
            links.forEach { link ->
                val linkUrl = field(link, "url") as? String ?: return@forEach
                collected += PluginRuntimeResult(
                    title = provider.name,
                    name = field(link, "name") as? String,
                    url = linkUrl,
                    quality = qualityLabel(field(link, "quality")),
                    language = field(link, "lang") as? String,
                    provider = provider.name,
                    type = field(link, "type") as? String ?: "direct",
                    headers = (field(link, "referer") as? String)
                        ?.takeIf { it.isNotBlank() }
                        ?.let { mapOf("Referer" to it) },
                )
            }
        }

        if (collected.isEmpty()) {
            val direct = field(details, "dataUrl") as? String
            if (!direct.isNullOrBlank()) {
                collected += PluginRuntimeResult(
                    title = provider.name,
                    name = field(details, "name") as? String,
                    url = direct,
                    quality = qualityLabel(field(details, "quality")),
                    provider = provider.name,
                    type = "direct",
                )
            }
        }

        return collected
    }

    private fun qualityLabel(value: Any?): String? {
        val name = when (value) {
            null -> return null
            is Enum<*> -> value.name
            else -> value.toString()
        }
        return when {
            name.contains("2160", true) || name.contains("4K", true) -> "4K"
            name.contains("1080", true) -> "1080p"
            name.contains("720", true) -> "720p"
            name.contains("480", true) -> "480p"
            name.contains("360", true) -> "360p"
            else -> name.lowercase().replace('_', ' ').takeIf { it.isNotBlank() }
        }
    }

    // ---------------------------------------------------------------- reflection

    private fun invoke(target: Any, name: String, vararg args: Any?): Any? = runCatching {
        val method = findMethod(target, name, args.size) ?: return null
        method.invoke(target, *args)
    }.getOrNull()

    private fun findMethod(target: Any, name: String, parameterCount: Int): Method? =
        target.javaClass.methods.firstOrNull { method ->
            method.name == name && method.parameterCount == parameterCount
        }

    private fun field(target: Any, name: String): Any? = runCatching {
        val capitalized = name.replaceFirstChar { it.uppercase() }
        val getter = target.javaClass.methods.firstOrNull { it.name == "get$capitalized" && it.parameterCount == 0 }
        if (getter != null) {
            getter.invoke(target)
        } else {
            val direct = target.javaClass.getDeclaredField(name).apply { isAccessible = true }
            direct.get(target)
        }
    }.getOrNull()

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[^a-z0-9\\p{L}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
