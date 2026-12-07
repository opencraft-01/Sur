package com.primebox.data

/**
 * A shared https link that should open a specific title.
 *
 * The activity drops the id here; the navigation root picks it up once the app is
 * running and opens that content, so a cold start and a warm start behave the same.
 */
object DeepLink {

    /** Web form, used once the GitHub Pages site is published. */
    const val BASE = "https://opencraft-01.github.io/Sur/video"

    @Volatile
    var pendingId: String? = null

    /**
     * The link that actually goes out when the user taps Share.
     *
     * The custom scheme needs no hosting and no domain verification, so it works today.
     * The https form is kept in [BASE] for the web page and for when Pages is live.
     */
    fun shareUrl(id: String): String =
        "primebox://video?id=" + java.net.URLEncoder.encode(id, "UTF-8")

    /** The https variant, for pages and for anyone who prefers a normal link. */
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
