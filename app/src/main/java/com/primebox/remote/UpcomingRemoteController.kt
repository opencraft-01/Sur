package com.primebox.remote

import com.primebox.data.Upcoming

/** Applies the admin's Upcoming settings to what the app found. It only filters, orders and limits: nothing is invented. */
object UpcomingRemoteController {

    data class Plan(
        val show: Boolean, val title: String?, val position: Int,
        val useExtension: Boolean, val useMeta: Boolean, val showWhenEmpty: Boolean
    )

    fun plan(cfg: RemoteConfig?): Plan {
        val u = cfg?.upcoming ?: return Plan(true, null, 0, true, true, false)
        return Plan(
            show = u.enabled, title = u.title, position = u.position.coerceAtLeast(0),
            useExtension = u.extensionEnabled && u.sourceMode != "METADATA",
            useMeta = u.metadataFallback && (u.sourceMode == "METADATA" || u.sourceMode == "COMBINED"),
            showWhenEmpty = u.showWhenEmpty
        )
    }

    /**
     * "YYYY-MM-DD" -> midnight that day in the device's own timezone.
     * A malformed or impossible date returns null: it is dropped, the config is kept.
     */
    fun parseDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val text = raw.trim()
        if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(text)) return null
        return runCatching {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            fmt.isLenient = false
            fmt.timeZone = java.util.TimeZone.getDefault()
            fmt.parse(text)?.time
        }.getOrNull()
    }

    fun apply(entries: List<Upcoming.Entry>, cfg: RemoteConfig?): List<Upcoming.Entry> {
        val u = cfg?.upcoming ?: return entries
        var list = if (u.sourceMode == "METADATA" || !u.extensionEnabled) emptyList() else entries
        val off = cfg.extensions.filter { !it.enabled }.map { it.extensionId.lowercase() }.toSet()
        if (off.isNotEmpty()) list = list.filter { (it.card.api ?: "").lowercase() !in off }
        if (u.sourceMode == "ADMIN") {
            // only what the admin picked from the discovered titles, in the admin's order
            val picked = u.selected.filter { it.enabled }.sortedBy { it.order }
            list = picked.mapNotNull { p ->
                list.firstOrNull { it.card.url == p.url || RemoteIds.contentId(it.card.url) == p.contentId }
            }
        }
        // The admin's date wins over the extension's, and it must land before the
        // "unknown date" filter and the sorting so both use the same value.
        if (u.sourceMode == "ADMIN") {
            val byId = u.selected.associateBy { it.contentId }
            list = list.map { entry ->
                val admin = byId[RemoteIds.contentId(entry.card.url)]
                    ?: u.selected.firstOrNull { it.url == entry.card.url }
                val millis = parseDate(admin?.releaseDate) ?: entry.releaseMillis
                entry.copy(releaseMillis = millis)
            }
        }
        // the released check has to use the admin's date too, so it runs after the override
        if (u.sourceMode == "ADMIN") {
            list = list.filterNot { Upcoming.isOut(it.releaseMillis) }
        }
        if (u.hideUnknownDate) list = list.filter { it.releaseMillis != null }
        if (u.preferredExtensions.isNotEmpty() || cfg.extensions.isNotEmpty()) {
            val prio = cfg.extensions.associate { it.extensionId.lowercase() to it.priority }
            list = list.sortedBy { e ->
                val api = (e.card.api ?: "").lowercase()
                val pref = u.preferredExtensions.indexOfFirst { it.equals(api, true) }.let { if (it < 0) 1000 else it }
                pref * 1000 + (prio[api] ?: 100)
            }
        }
        if (u.sortByDate && u.sourceMode != "ADMIN") {
            list = list.sortedWith(compareBy<Upcoming.Entry> { it.releaseMillis == null }.thenBy { it.releaseMillis ?: 0L })
        }
        u.maxItems?.let { list = list.take(it) }
        return list
    }
}
