package com.primebox.data

import com.lagradost.cloudstream3.SearchResponse

/** UI model for one poster card — decoupled from the library type so it can be cached. */
/** The UI refers to this model as MediaCard in newer screens. */
typealias MediaCard = Card

data class Card(
    val name: String,
    val url: String,
    val poster: String?,
    val type: String?,
    val quality: String?,
    val api: String?,
    /** Language of the source extension (e.g. "hi", "multi"); shown as a badge on the poster. */
    val lang: String? = null
) {
    companion object {
        fun from(item: SearchResponse): Card = Card(
            name = item.name,
            url = item.url,
            poster = item.posterUrl,
            type = item.type?.name,
            quality = item.quality?.name,
            api = item.apiName,
            lang = com.primebox.ext.Languages.fromTitle(item.name) ?: runCatching {
                com.primebox.ext.ExtensionManager.providers().firstOrNull { it.name == item.apiName }?.lang
            }.getOrNull()
        )
    }
}
