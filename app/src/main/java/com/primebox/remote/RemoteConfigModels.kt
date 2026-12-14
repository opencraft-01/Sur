package com.primebox.remote

import org.json.JSONArray
import org.json.JSONObject

/** One hero entry the admin configured. Only the search is remote: the picture is always the extension's own. */
data class RemoteHero(
    val id: String, val enabled: Boolean, val title: String, val description: String?, val query: String,
    val type: String?, val year: Int?, val imdbId: String?, val tmdbId: String?,
    val preferredExtension: String?, val order: Int
)

/** Settings of one discovered Home row. Anything left null keeps the extension's own value. */
data class RemoteRow(
    val rowId: String, val enabled: Boolean, val title: String?, val order: Int?, val maxItems: Int?,
    val preferredExtension: String?, val layout: String?, val hideDuplicate: Boolean, val kind: String
)

data class RemoteUpcomingItem(
    val contentId: String,
    val url: String,
    val order: Int,
    val enabled: Boolean,
    /** admin's release day, YYYY-MM-DD; null when the admin left it empty */
    val releaseDate: String? = null,
    /** admin asked for a reminder on that day */
    val notify: Boolean = false
)

data class RemoteUpcoming(
    val enabled: Boolean,
    val title: String?,
    /** index among the Home rows below the hero; 0 = straight under the hero */
    val position: Int,
    /** EXTENSION, METADATA, COMBINED or ADMIN */
    val sourceMode: String,
    val extensionEnabled: Boolean,
    val metadataFallback: Boolean,
    val preferredExtensions: List<String>,
    val maxItems: Int?,
    val sortByDate: Boolean,
    val hideUnknownDate: Boolean,
    val showWhenEmpty: Boolean,
    val selected: List<RemoteUpcomingItem>
)

data class RemoteExtension(val extensionId: String, val enabled: Boolean, val priority: Int)

data class RemoteConfig(
    val schemaVersion: Int,
    val publishId: String,
    val version: Long,
    val publishedAt: Long,
    val publishedBy: String?,
    val heroEnabled: Boolean,
    val heroItems: List<RemoteHero>,
    val homeRows: List<RemoteRow>,
    val upcoming: RemoteUpcoming?,
    val extensions: List<RemoteExtension>,
    val rawSize: Int
) {
    fun row(rowId: String): RemoteRow? = homeRows.firstOrNull { it.rowId == rowId }
    fun extension(name: String): RemoteExtension? = extensions.firstOrNull { it.extensionId.equals(name, true) }
}

/** Reads the loosely typed maps Firestore returns (and the JSON saved in the cache) into the models above. */
object RemoteConfigParser {
    const val SUPPORTED_SCHEMA = 1

    private fun Map<*, *>.s(k: String): String? = (this[k] as? String)?.trim()?.takeIf { it.isNotEmpty() }
    private fun Map<*, *>.b(k: String, d: Boolean): Boolean = (this[k] as? Boolean) ?: d
    private fun Map<*, *>.i(k: String): Int? = (this[k] as? Number)?.toInt()
    private fun Map<*, *>.l(k: String): List<*> = (this[k] as? List<*>) ?: emptyList<Any?>()
    private fun Map<*, *>.m(k: String): Map<*, *>? = this[k] as? Map<*, *>

    fun parse(map: Map<String, Any?>, rawSize: Int): RemoteConfig {
        val heroes = map.l("heroItems").mapNotNull { it as? Map<*, *> }.mapIndexed { n, h ->
            RemoteHero(
                id = h.s("id") ?: "hero$n", enabled = h.b("enabled", true), title = h.s("title") ?: "",
                description = h.s("description"), query = h.s("query") ?: h.s("title") ?: "",
                type = h.s("type"), year = h.i("year"), imdbId = h.s("imdbId"), tmdbId = h.s("tmdbId"),
                preferredExtension = h.s("preferredExtension"), order = h.i("order") ?: n
            )
        }
        val rows = map.l("homeRows").mapNotNull { it as? Map<*, *> }.mapNotNull { r ->
            val id = r.s("rowId") ?: return@mapNotNull null
            RemoteRow(
                rowId = id, enabled = r.b("enabled", true), title = r.s("title"), order = r.i("order"),
                maxItems = r.i("maxItems"), preferredExtension = r.s("preferredExtension"),
                layout = r.s("layout"), hideDuplicate = r.b("hideDuplicate", false), kind = r.s("kind") ?: "extension"
            )
        }
        val up = map.m("upcomingConfig")?.let { u ->
            RemoteUpcoming(
                enabled = u.b("enabled", true), title = u.s("title"), position = u.i("position") ?: 0,
                sourceMode = (u.s("sourceMode") ?: "COMBINED").uppercase(),
                extensionEnabled = u.b("extensionEnabled", true), metadataFallback = u.b("metadataFallback", true),
                preferredExtensions = u.l("preferredExtensions").mapNotNull { it as? String },
                maxItems = u.i("maxItems"), sortByDate = u.b("sortByDate", true),
                hideUnknownDate = u.b("hideUnknownDate", false), showWhenEmpty = u.b("showWhenEmpty", false),
                selected = u.l("selected").mapNotNull { it as? Map<*, *> }.mapIndexedNotNull { n, e ->
                    val url = e.s("url") ?: return@mapIndexedNotNull null
                    RemoteUpcomingItem(
                        contentId = e.s("contentId") ?: url,
                        url = url,
                        order = e.i("order") ?: n,
                        enabled = e.b("enabled", true),
                        releaseDate = e.s("releaseDate")?.takeIf { it.isNotBlank() },
                        notify = e.b("notify", false)
                    )
                }
            )
        }
        val ext = map.l("extensionConfiguration").mapNotNull { it as? Map<*, *> }.mapNotNull { e ->
            val id = e.s("extensionId") ?: return@mapNotNull null
            RemoteExtension(id, e.b("enabled", true), e.i("priority") ?: 100)
        }
        val g = map.m("globalSettings")
        return RemoteConfig(
            schemaVersion = (map["schemaVersion"] as? Number)?.toInt() ?: 0,
            publishId = (map["publishId"] as? String).orEmpty(),
            version = (map["version"] as? Number)?.toLong() ?: 0L,
            publishedAt = (map["publishedAt"] as? Number)?.toLong() ?: 0L,
            publishedBy = map["publishedBy"] as? String,
            heroEnabled = g?.b("heroEnabled", true) ?: true,
            heroItems = heroes, homeRows = rows, upcoming = up, extensions = ext, rawSize = rawSize
        )
    }

    // ---- cache (the raw map is saved as JSON, so a config that was valid once stays readable offline)
    fun toJson(v: Any?): Any? = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().also { o -> v.forEach { (k, x) -> o.put(k.toString(), toJson(x)) } }
        is List<*> -> JSONArray().also { a -> v.forEach { a.put(toJson(it)) } }
        is com.google.firebase.Timestamp -> v.toDate().time
        is Number, is Boolean, is String -> v
        else -> v.toString()
    }

    fun fromJson(v: Any?): Any? = when (v) {
        JSONObject.NULL -> null
        is JSONObject -> v.keys().asSequence().associateWith { fromJson(v.get(it)) }
        is JSONArray -> (0 until v.length()).map { fromJson(v.get(it)) }
        else -> v
    }
}
