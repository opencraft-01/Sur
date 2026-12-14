package com.primebox.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Small JSON-backed store for settings, repositories and history. */
object Store {

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences("primebox", Context.MODE_PRIVATE)
        sp.registerOnSharedPreferenceChangeListener(changeLog)
    }

    /** Every setting change is logged (the user's name and long lists are never printed). */
    private val changeLog = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null) return@OnSharedPreferenceChangeListener
        val value = runCatching { prefs.all[key] }.getOrNull()
        val shown = when {
            key == "user_name" -> "(hidden)"
            value is Boolean || value is Int || value is Long || value is Float -> value.toString()
            value is String && value.length <= 40 -> value
            value is String -> "${value.length} chars"
            else -> value?.javaClass?.simpleName ?: "removed"
        }
        DevLog.log("SETTING", "$key = $shown")
    }

    // ------------------------------------------------------------------ profile / first run

    /** The name shown in "Welcome to PrimeBox, <name>". Empty until the first-run page is done. */
    var userName: String
        get() = sp.getString("user_name", "") ?: ""
        set(value) = sp.edit().putString("user_name", value.trim()).apply()

    /** Only this exact name gets the full app: sources, source switching, developer log. */
    val isAdmin: Boolean
        get() = userName == "Manik_Debnath"

    /** The sign-in page is offered once after first-run; after that only from Profile. */
    var accountPrompted: Boolean
        get() = sp.getBoolean("account_prompted", false)
        set(value) = sp.edit().putBoolean("account_prompted", value).apply()

    /** True once the first-run flow (name, welcome, adult-mode question) has been completed. */
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(value) = sp.edit().putBoolean("onboarded", value).apply()

    /** Path of the profile photo picked on the Home screen; blank means none. */
    var profilePhoto: String
        get() = sp.getString("profile_photo", "") ?: ""
        set(value) = sp.edit().putString("profile_photo", value).apply()

    /** Adult mode: off hides titles that are clearly marked as adult content. */
    var adultMode: Boolean
        get() = sp.getBoolean("adult_mode", false)
        set(value) = sp.edit().putBoolean("adult_mode", value).apply()

    private val adultMarkers = Regex(
        "(\\b18\\s*\\+|\\(18\\+\\)|\\[18\\+\\]|\\badult\\b|\\bnsfw\\b|\\bxxx\\b|\\berotic|\\bporn)",
        RegexOption.IGNORE_CASE
    )

    /** Whether a title is clearly marked as adult content (by its name). */
    fun isAdult(name: String?): Boolean = !name.isNullOrBlank() && adultMarkers.containsMatchIn(name)

    // ------------------------------------------------------------------ theme

    /** 0 = follow system, 1 = light, 2 = dark */
    var themeMode: Int
        get() = sp.getInt("theme_mode", 2)
        set(value) = sp.edit().putInt("theme_mode", value).apply()

    /** 0 = docked bar (default), 1 = floating pill, 2 = liquid dock */
    var navStyle: Int
        get() = sp.getInt("nav_style", 0)
        set(value) = sp.edit().putInt("nav_style", value).apply()

    /** 0 = off, 1 = frosted glass, 2 = liquid glass */
    var glassMode: Int
        get() = sp.getInt("glass_mode_v2", 2)
        set(value) = sp.edit().putInt("glass_mode_v2", value).apply()

    /** Smart performance: drop liquid glass to frosted when frames are being missed. On by default. */
    var smartPerf: Boolean
        get() = sp.getBoolean("smart_perf", true)
        set(value) = sp.edit().putBoolean("smart_perf", value).apply()

    /** Ultra high refresh rate: run the whole app at the display's fastest mode. On by default. */
    var ultraRefresh: Boolean
        get() = sp.getBoolean("ultra_refresh", true)
        set(value) = sp.edit().putBoolean("ultra_refresh", value).apply()

    /** Stable identity (class + plugin file) of the chosen provider; see Providers.active(). */
    /** The app always runs ONE selected extension; this holds its stable key ("" = not chosen yet). */
    var providerMode: String
        get() = (sp.getString("provider_mode", "") ?: "").let { if (it == "all") "" else it }
        set(value) = sp.edit().putString("provider_mode", value).apply()

    /** Set once the old "all sources together" setup has been cleaned up. */
    var singleSourceV3: Boolean
        get() = sp.getBoolean("single_source_v3", false)
        set(value) = sp.edit().putBoolean("single_source_v3", value).apply()

    /** Set once the repository's extensions were downloaded in the single-source layout. */
    var preinstalledV3: Boolean
        get() = sp.getBoolean("preinstalled_v3", false)
        set(value) = sp.edit().putBoolean("preinstalled_v3", value).apply()

    var activeProviderKey: String?
        get() = sp.getString("active_provider_key", null)
        set(value) = sp.edit().putString("active_provider_key", value).apply()

    /** Use wallpaper-derived Material You colours on Android 12+. */
    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic_color", false)
        set(value) = sp.edit().putBoolean("dynamic_color", value).apply()

    // ---------------------------------------------------------- plugin metadata

    /** Icon + language for an installed .cs3, keyed by its file name. */
    fun pluginIcon(name: String?): String? =
        if (name.isNullOrBlank()) null else sp.getString("plugin_icon_" + name, null)

    fun pluginLang(name: String?): String? =
        if (name.isNullOrBlank()) null else sp.getString("plugin_lang_" + name, null)

    /** Display name recorded at install time, so a switched-off extension can still be listed. */
    fun pluginLabel(name: String?): String? =
        if (name.isNullOrBlank()) null else sp.getString("plugin_label_" + name, null)

    fun setPluginMeta(name: String?, icon: String?, lang: String?, label: String? = null) {
        if (name.isNullOrBlank()) return
        sp.edit().apply {
            if (!icon.isNullOrBlank()) putString("plugin_icon_" + name, icon)
            if (!lang.isNullOrBlank()) putString("plugin_lang_" + name, lang)
            if (!label.isNullOrBlank()) putString("plugin_label_" + name, label)
        }.apply()
    }

    // -------------------------------------------------------------- providers

    var activeProvider: String?
        get() = sp.getString("active_provider", null)
        set(value) = sp.edit().putString("active_provider", value).apply()

    // ----------------------------------------------------------- repositories

    /** True once the bundled Hindi extensions have been installed. */
    /** Set once the AOS repository pack has been installed. */
    var preinstalledV2: Boolean
        get() = sp.getBoolean("preinstalled_v2", false)
        set(value) = sp.edit().putBoolean("preinstalled_v2", value).apply()

    var hindiPreinstalled: Boolean
        get() = sp.getBoolean("hindi_preinstalled", false)
        set(value) = sp.edit().putBoolean("hindi_preinstalled", value).apply()

    /** Adds the built-in repositories once, so extensions are available on first launch. */
    fun ensureDefaultRepos(urls: List<String>) {
        if (sp.getBoolean("repos_seeded", false)) return
        urls.forEach { url -> if (url.isNotBlank() && url !in repositories) addRepository(url) }
        sp.edit().putBoolean("repos_seeded", true).apply()
    }

    var repositories: List<String>
        get() = runCatching {
            val raw = sp.getString("repos", null) ?: return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        set(value) {
            val arr = JSONArray()
            value.distinct().forEach { arr.put(it) }
            sp.edit().putString("repos", arr.toString()).apply()
        }

    fun addRepository(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        repositories = repositories + clean
    }

    fun removeRepository(url: String) {
        repositories = repositories.filterNot { it == url }
    }

    // --------------------------------------------------------------- history

    data class HistoryEntry(
        val title: String,
        val poster: String?,
        val provider: String,
        val url: String,
        val time: Long
    )

    /** Playback position in milliseconds for a title, keyed by its url or file path. */
    fun position(key: String): Long = sp.getLong("pos_" + key.hashCode(), 0L)

    fun savePosition(key: String, ms: Long) {
        sp.edit().putLong("pos_" + key.hashCode(), ms.coerceAtLeast(0L)).apply()
    }

    fun clearPosition(key: String) {
        sp.edit().remove("pos_" + key.hashCode()).apply()
    }

    fun history(): List<HistoryEntry> {
        val raw = sp.getString("history", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                HistoryEntry(
                    title = o.optString("title"),
                    poster = o.optString("poster").ifBlank { null },
                    provider = o.optString("provider"),
                    url = o.optString("url"),
                    time = o.optLong("time")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addHistory(entry: HistoryEntry) {
        val list = history().filterNot { it.url == entry.url && it.provider == entry.provider }
        val updated = (listOf(entry) + list).take(60)
        val arr = JSONArray()
        updated.forEach { item ->
            arr.put(
                JSONObject()
                    .put("title", item.title)
                    .put("poster", item.poster ?: "")
                    .put("provider", item.provider)
                    .put("url", item.url)
                    .put("time", item.time)
            )
        }
        sp.edit().putString("history", arr.toString()).apply()
    }

    fun clearHistory() {
        sp.edit().remove("history").apply()
    }

    // ----------------------------------------------------------- raw values

    fun getRaw(key: String): String? = sp.getString(key, null)

    fun putRaw(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }

    // ------------------------------------------------------ recent searches

    fun recentSearches(): List<String> {
        val raw = sp.getString("recent_searches", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        val updated = (listOf(clean) + recentSearches().filterNot { it.equals(clean, true) }).take(10)
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        sp.edit().putString("recent_searches", arr.toString()).apply()
    }

    fun clearRecentSearches() {
        sp.edit().remove("recent_searches").apply()
    }

    /** Timestamp of the last silent update check. */
    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(value) = sp.edit().putLong("last_update_check", value).apply()

    /** Skip prefetch / update checks while on a metered (mobile data) network. */
    var dataSaver: Boolean
        get() = sp.getBoolean("data_saver", true)
        set(value) = sp.edit().putBoolean("data_saver", value).apply()

    /** Seconds skipped by double-tap and the skip buttons in the player. */
    var seekSeconds: Int
        get() = sp.getInt("seek_seconds", 10)
        set(value) = sp.edit().putInt("seek_seconds", value).apply()

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keep_screen_on", true)
        set(value) = sp.edit().putBoolean("keep_screen_on", value).apply()

    var resumePlayback: Boolean
        get() = sp.getBoolean("resume_playback", true)
        set(value) = sp.edit().putBoolean("resume_playback", value).apply()

    var heroAutoplay: Boolean
        get() = sp.getBoolean("hero_autoplay", true)
        set(value) = sp.edit().putBoolean("hero_autoplay", value).apply()

    var wifiOnlyDownloads: Boolean
        get() = sp.getBoolean("wifi_only_downloads", false)
        set(value) = sp.edit().putBoolean("wifi_only_downloads", value).apply()

    var downloadNotifications: Boolean
        get() = sp.getBoolean("download_notifications", true)
        set(value) = sp.edit().putBoolean("download_notifications", value).apply()

    /** 0 = pick the quality most episodes have; otherwise the quality closest to this one is preselected. */
    var downloadQuality: Int
        get() = sp.getInt("download_quality", 0)
        set(value) = sp.edit().putInt("download_quality", value).apply()

    /** Multiplier applied on top of the system font size, everywhere in the app. */
    var textScale: Float
        get() = sp.getFloat("text_scale", 1f)
        set(value) = sp.edit().putFloat("text_scale", value).apply()

    var defaultSpeed: Float
        get() = sp.getFloat("default_speed", 1f)
        set(value) = sp.edit().putFloat("default_speed", value).apply()

    /** The blurred glow of the picture around the inline player. */
    var ambientGlow: Boolean
        get() = sp.getBoolean("ambient_glow", true)
        set(value) = sp.edit().putBoolean("ambient_glow", value).apply()

    /** How long the player controls stay up after the last touch, in ms. */
    var controlsHideMs: Int
        get() = sp.getInt("controls_hide_ms", 3500)
        set(value) = sp.edit().putInt("controls_hide_ms", value).apply()

    /** Blur radius (dp) of the glow around the inline player. */
    var ambientBlur: Int
        get() = sp.getInt("ambient_blur", 28)
        set(value) = sp.edit().putInt("ambient_blur", value).apply()

    /** Opacity of the dark pill behind the player title. */
    var titlePillAlpha: Float
        get() = sp.getFloat("title_pill_alpha", 0.40f)
        set(value) = sp.edit().putFloat("title_pill_alpha", value).apply()

    /** Fit / Crop / Stretch (AspectRatioFrameLayout resize mode) the user last chose; Fit until they change it. */
    var playerResizeMode: Int
        get() = sp.getInt("player_resize_mode", 0)
        set(value) = sp.edit().putInt("player_resize_mode", value).apply()

    /** Auto adjust: a film with black bars baked into the picture is scaled so the picture fills the frame. */
    var autoAdjust: Boolean
        get() = sp.getBoolean("auto_adjust", true)
        set(value) = sp.edit().putBoolean("auto_adjust", value).apply()

    var playerHaptics: Boolean
        get() = sp.getBoolean("player_haptics", true)
        set(value) = sp.edit().putBoolean("player_haptics", value).apply()

    /** The repository version we last installed for an extension, so a version mismatch can never loop updates. */
    fun extInstalledVersion(name: String): Int = sp.getInt("ext_installed_ver_" + name, 0)
    fun setExtInstalledVersion(name: String, version: Int) {
        sp.edit().putInt("ext_installed_ver_" + name, version).apply()
    }

    /** sha256 of the extension file last installed from the server, to notice a re-upload under the same version. */
    fun extInstalledHash(name: String): String = sp.getString("ext_installed_hash_" + name, "") ?: ""
    fun setExtInstalledHash(name: String, hash: String) {
        sp.edit().putString("ext_installed_hash_" + name, hash).apply()
    }

    /** Highest version we already offered to the user. */
    var lastPromptedUpdate: Int
        get() = sp.getInt("last_prompted_update", 0)
        set(value) = sp.edit().putInt("last_prompted_update", value).apply()
}
