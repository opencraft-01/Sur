package com.primebox.remote

/** Decides whether a published configuration may be used. A rejected one is ignored and the last valid one stays. */
object RemoteConfigValidator {
    private val modes = setOf("EXTENSION", "METADATA", "COMBINED", "ADMIN")
    private val types = setOf("movie", "tvseries", "anime", "cartoon", "series", "tvshow", "all", "")
    private const val MAX_BYTES = 900_000 // Firestore's limit is 1 MiB per document

    data class Result(val ok: Boolean, val problems: List<String>)

    fun validate(c: RemoteConfig, currentVersion: Long): Result {
        val p = ArrayList<String>()
        if (c.schemaVersion < 1 || c.schemaVersion > RemoteConfigParser.SUPPORTED_SCHEMA) p += "schemaVersion ${c.schemaVersion} is not supported"
        if (c.version <= 0) p += "version is missing"
        if (c.publishId.isBlank()) p += "publishId is missing"
        // a rollback is a NEW, higher version, so a lower one than the one in use is never right
        if (c.version in 1 until currentVersion) p += "version ${c.version} is older than the one in use ($currentVersion)"
        if (c.rawSize > MAX_BYTES) p += "document is too large (${c.rawSize} bytes)"
        dup(c.homeRows.map { it.rowId })?.let { p += "duplicate row id $it" }
        dup(c.heroItems.map { it.id })?.let { p += "duplicate hero id $it" }
        dup(c.extensions.map { it.extensionId.lowercase() })?.let { p += "duplicate extension $it" }
        c.heroItems.filter { it.enabled && it.query.isBlank() }.forEach { p += "hero ${it.id} has no search query" }
        c.heroItems.filter { !(it.type ?: "").lowercase().let { t -> t in types } }.forEach { p += "hero ${it.id} has an unknown content type" }
        c.homeRows.filter { it.maxItems != null && it.maxItems <= 0 }.forEach { p += "row ${it.rowId} has maxItems <= 0" }
        c.upcoming?.let { u ->
            if (u.sourceMode !in modes) p += "upcoming sourceMode ${u.sourceMode} is unknown"
            u.selected.filter { !it.url.startsWith("http", true) && !it.url.contains("/") && !it.url.contains(":") }
                .forEach { p += "upcoming item ${it.contentId} has no usable url" }
            dup(u.selected.map { it.contentId })?.let { p += "duplicate upcoming item $it" }
            if (u.maxItems != null && u.maxItems <= 0) p += "upcoming maxItems <= 0"
        }
        return Result(p.isEmpty(), p)
    }

    private fun dup(list: List<String>): String? = list.groupingBy { it }.eachCount().entries.firstOrNull { it.value > 1 }?.key
}
