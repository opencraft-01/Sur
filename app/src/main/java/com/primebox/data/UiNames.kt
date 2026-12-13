package com.primebox.data

import com.primebox.ext.ExtensionManager

/**
 * Names shown to the user. A provider's own name never appears in a shelf title; it is only shown on the
 * Sources page and in the source pop-up.
 */
object UiNames {
    fun clean(name: String): String {
        val providers = runCatching { ExtensionManager.providers().map { it.name } }.getOrDefault(emptyList())
        var out = name
        for (p in (providers + listOf("FlixFox", "MovieBox")).filter { it.isNotBlank() }.distinct()) {
            out = out.replace(Regex("\\b" + Regex.escape(p) + "\\b", RegexOption.IGNORE_CASE), " ")
        }
        out = out.replace(Regex("^[\\s•\\-–:|]+|[\\s•\\-–:|]+$"), "").replace(Regex("\\s{2,}"), " ").trim()
        return out.ifBlank { name }
    }
}
