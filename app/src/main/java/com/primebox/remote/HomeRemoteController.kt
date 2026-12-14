package com.primebox.remote

import com.primebox.data.Card
import com.primebox.data.HomeCache

/** Applies the published configuration to the rows the extensions returned. Content itself is never changed. */
object HomeRemoteController {

    fun applyRows(rows: List<HomeCache.Row>, cfg: RemoteConfig?): List<HomeCache.Row> {
        if (cfg == null || (cfg.homeRows.isEmpty() && cfg.extensions.isEmpty())) return rows
        val off = cfg.extensions.filter { !it.enabled }.map { it.extensionId.lowercase() }.toSet()
        val priority = cfg.extensions.associate { it.extensionId.lowercase() to it.priority }
        val configured = ArrayList<Pair<Int, HomeCache.Row>>()
        val plain = ArrayList<HomeCache.Row>()
        for (row in rows) {
            val rc = cfg.row(RemoteIds.rowId(row.name))
            if (rc != null && !rc.enabled) continue
            var items: List<Card> = row.items
            if (off.isNotEmpty()) items = items.filter { (it.api ?: "").lowercase() !in off }
            rc?.preferredExtension?.let { pref ->
                val only = items.filter { it.api.equals(pref, true) }
                if (only.isNotEmpty()) items = only
            }
            if (priority.isNotEmpty()) items = items.sortedBy { priority[(it.api ?: "").lowercase()] ?: 100 }
            rc?.maxItems?.let { items = items.take(it) }
            if (items.isEmpty()) continue
            val out = row.copy(
                name = rc?.title ?: row.name,
                items = items,
                horizontal = when (rc?.layout?.lowercase()) { "landscape" -> true; "poster" -> false; else -> row.horizontal }
            )
            if (rc?.order != null) configured.add(rc.order to out) else plain.add(out)
        }
        return configured.sortedBy { it.first }.map { it.second } + plain
    }

    /** True when the admin switched the extension off for the remote Home. */
    fun extensionOff(cfg: RemoteConfig?, name: String?): Boolean =
        cfg?.extension(name ?: "")?.enabled == false
}
