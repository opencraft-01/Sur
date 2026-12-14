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

    fun apply(entries: List<Upcoming.Entry>, cfg: RemoteConfig?): List<Upcoming.Entry> {
        val u = cfg?.upcoming ?: return entries
        var list = if (u.sourceMode == "METADATA" || !u.extensionEnabled) emptyList() else entries
        val off = cfg.extensions.filter { !it.enabled }.map { it.extensionId.lowercase() }.toSet()
        if (off.isNotEmpty()) list = list.filter { (it.card.api ?: "").lowercase() !in off }
        if (u.sourceMode == "ADMIN") {
            // only what the admin picked from the discovered titles, in the admin's order
            val picked = u.selected.filter { it.enabled }.sortedBy { it.order }
            list = picked.mapNotNull { p -> list.firstOrNull { it.card.url == p.url || RemoteIds.contentId(it.card.url) == p.contentId } }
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
