package com.primebox.remote

import android.content.Context
import org.json.JSONObject

/** The last VALID published configuration, kept on the phone so the app works offline and starts with it at once. */
object RemoteConfigCache {
    private const val PREFS = "remote_config"

    fun save(context: Context, raw: Map<String, Any?>) {
        val json = RemoteConfigParser.toJson(raw) as? JSONObject ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("config", json.toString()).apply()
    }

    fun load(context: Context): RemoteConfig? = runCatching {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("config", null) ?: return null
        @Suppress("UNCHECKED_CAST")
        val map = RemoteConfigParser.fromJson(JSONObject(text)) as Map<String, Any?>
        RemoteConfigParser.parse(map, text.length)
    }.getOrNull()
}
