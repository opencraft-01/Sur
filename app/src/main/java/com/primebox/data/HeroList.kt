package com.primebox.data

import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The hand-picked list of new releases (assets/hero_list.json). Each title is looked up in every provider that
 * runs; the ones found become the hero, and when a title is on more than one provider the one with the sharpest
 * thumbnail is used. Titles no provider has are simply left out.
 */
object HeroList {
    private const val PREFS = "hero_list"
    private const val KEEP_MS = 4L * 3600_000L

    data class Wanted(
        val title: String, val language: String,
        val year: Int? = null, val preferred: String? = null, val query: String? = null
    )

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS).build()

    fun wanted(context: Context): List<Wanted> = runCatching {
        val text = context.assets.open("hero_list.json").bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val key = root.keys().asSequence().firstOrNull { root.optJSONArray(it) != null } ?: return emptyList()
        val arr = root.getJSONArray(key)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            o.optString("title").takeIf { it.isNotBlank() }?.let { Wanted(it, o.optString("language")) }
        }
    }.getOrDefault(emptyList())

    // ---- saved answer, so the hero is there at once on the next launch
    fun cached(context: Context, providers: String): List<Card>? {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (sp.getString("providers", "") != providers) return null
        val arr = runCatching { JSONArray(sp.getString("cards", "[]")) }.getOrNull() ?: return null
        val list = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Card(
                o.optString("name"), o.optString("url"), o.optString("poster").ifBlank { null },
                o.optString("type").ifBlank { null }, o.optString("quality").ifBlank { null },
                o.optString("api").ifBlank { null }, o.optString("lang").ifBlank { null }
            )
        }
        return list.ifEmpty { null }
    }

    fun fresh(context: Context, providers: String): Boolean {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return sp.getString("providers", "") == providers && System.currentTimeMillis() - sp.getLong("time", 0L) < KEEP_MS
    }

    private fun save(context: Context, providers: String, cards: List<Card>) {
        val arr = JSONArray()
        cards.forEach {
            arr.put(JSONObject().put("name", it.name).put("url", it.url).put("poster", it.poster ?: "")
                .put("type", it.type ?: "").put("quality", it.quality ?: "").put("api", it.api ?: "").put("lang", it.lang ?: ""))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("providers", providers).putString("cards", arr.toString()).putLong("time", System.currentTimeMillis()).apply()
    }

    // ---- matching
    private val noise = Regex("\\[[^\\]]*\\]|\\([^)]*\\)")
    private val junk = Regex("\\b(hindi|bengali|bangla|dubbed|dual audio|multi audio|webrip|web-dl|webdl|hdrip|hdtc|hdcam|cam|bluray|brrip|dvdrip|x264|x265|hevc|\\d{3,4}p|full movie|movie|download|esub|msub|hd|uhd|4k)\\b")
    private fun norm(s: String): String =
        s.lowercase().replace(noise, " ").replace(junk, " ").replace(Regex("[^a-z0-9]+"), "")

    /** Tells how close a result's name is to the wanted title; 0 = not it. */
    private fun score(candidate: String, wanted: String): Int {
        val c = norm(candidate)
        val w = norm(wanted)
        if (w.length < 3 || c.isEmpty()) return 0
        return when {
            c == w -> 3
            c.startsWith(w) && c.length - w.length <= 6 -> 2   // a year / part number after the title
            c.contains(w) && c.length - w.length <= 10 -> 1
            else -> 0
        }
    }

    /** How sharp a thumbnail is: known image-host sizes first, otherwise the file size from a quick HEAD request. */
    private fun sharpness(url: String?): Long {
        if (url.isNullOrBlank()) return 0
        Regex("image\\.tmdb\\.org/t/p/(original|w(\\d+)|h(\\d+))/").find(url)?.let {
            val size = if (it.groupValues[1] == "original") 4000 else (it.groupValues[2].ifBlank { it.groupValues[3] }).toIntOrNull() ?: 0
            return 1_000_000_000L + size
        }
        return runCatching {
            http.newCall(Request.Builder().url(url).head().build()).execute().use { it.header("Content-Length")?.toLongOrNull() ?: 0L }
        }.getOrDefault(0L)
    }

    suspend fun resolve(
        context: Context, apis: List<MainAPI>,
        list: List<Wanted> = wanted(context),
        key: String = apis.joinToString("|") { it.name }
    ): List<Card> {
        if (list.isEmpty() || apis.isEmpty()) return emptyList()
        val found = coroutineScope {
            list.map { w ->
                async(Dispatchers.IO) {
                    // the same title on every provider; the best-looking thumbnail wins
                    val hits = apis.map { api ->
                        async {
                            val queries = listOfNotNull(w.query, w.title, w.title.substringBefore(":")).distinct()
                            var best: Pair<Card, Int>? = null
                            for (q in queries) {
                                val results = runCatching { withTimeout(15_000) { api.search(q) }.orEmpty() }.getOrDefault(emptyList())
                                results.map { Card.from(it) }.forEach { c ->
                                    var sc = score(c.name, w.title)
                                    if (sc > 0 && w.year != null && c.name.contains(w.year.toString())) sc += 1
                                    if (sc > 0 && (best == null || sc > best!!.second)) best = c to sc
                                }
                                if (best != null) break
                            }
                            best
                        }
                    }.awaitAll().filterNotNull()
                    if (hits.isEmpty()) null
                    else {
                        val top = hits.maxOf { it.second }
                        var pool = hits.filter { it.second == top }.map { it.first }
                        // the extension the admin prefers wins when it has the title
                        w.preferred?.let { pref -> pool.filter { it.api.equals(pref, true) }.takeIf { it.isNotEmpty() }?.let { pool = it } }
                        pool.maxByOrNull { sharpness(HeroPoster.sharp(it.poster)) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val cards = found.filter { !it.poster.isNullOrBlank() }.distinctBy { it.url }.take(10)
        DevLog.log("HERO", "curated list: ${cards.size} of ${list.size} found on ${apis.joinToString { it.name }}")
        if (cards.isNotEmpty()) save(context, key, cards)
        return cards
    }
}
