package com.primebox.data

/**
 * A shared https link that should open a specific title.
 *
 * The activity drops the id here; the navigation root picks it up once the app is
 * running and opens that content, so a cold start and a warm start behave the same.
 */
object DeepLink {

    /** Base of every shareable link; matches the GitHub Pages host in the manifest. */
    const val BASE = "https://opencraft-01.github.io/Sur/video"

    @Volatile
    var pendingId: String? = null

    /**
     * The link Share actually sends. The custom scheme needs no hosting and no domain
     * verification, so it opens the app today; [webUrl] is the https form for the page.
     */
    fun shareUrl(id: String): String =
        "primebox://video?id=" + java.net.URLEncoder.encode(id, "UTF-8")

    /** The https variant, used by the GitHub Pages fallback page. */
    fun webUrl(id: String): String = BASE + "?id=" + java.net.URLEncoder.encode(id, "UTF-8")

    /** Reads ?id= from a link, or the last path segment when no query is present. */
    fun idFrom(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val uri = android.net.Uri.parse(url)
            uri.getQueryParameter("id")
                ?: uri.pathSegments?.lastOrNull { it.isNotBlank() && it != "video" }
        }.getOrNull()
    }
}
