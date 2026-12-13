package com.primebox.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Max-quality metadata for a movies app.
 *
 * Zero API key:   IMDb suggestion -> tt id -> Cinemeta detail (cast, plot, rating,
 *                 trailer YouTube ids, tmdb id) + Metahub/IMDb original artwork.
 * Optional key:   TMDB /3 for localized titles, certifications, all trailers,
 *                 credits, logos, similar titles.
 *
 * All image URLs returned here are already the largest available.
 */
object MetaApi {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36"

    /** Put your FREE key from https://www.themoviedb.org/settings/api here (optional). */
    var tmdbKey: String = ""

    // ------------------------------------------------------------------ models

    data class SearchItem(
        val imdbId: String,
        val title: String,
        val year: String,
        val kind: String,          // movie | series
        val poster: String,        // full resolution
        val posterHd: String,      // metahub original
        val released: String = ""  // yyyy-MM-dd when the catalog reports it
    )

    data class Trailer(val title: String, val ytId: String, val url: String, val type: String = "Trailer")

    data class Cast(val name: String, val role: String = "", val photo: String = "")

    data class Episode(val season: Int, val number: Int, val name: String, val released: String = "")

    data class Detail(
        val imdbId: String,
        val tmdbId: Int?,
        val title: String,
        val year: String,
        val released: String,
        val runtime: String,
        val rating: String,
        val genres: List<String>,
        val plot: String,
        val cast: List<Cast>,
        val director: List<String>,
        val writer: List<String>,
        val country: String,
        val awards: String,
        val poster: String,        // metahub original (~800 KB)
        val background: String,    // metahub medium (== max for backdrop)
        val logo: String,
        val trailers: List<Trailer>,
        val episodes: List<Episode>
    )

    // ------------------------------------------------------------------ public

    suspend fun search(query: String, limit: Int = 12): List<SearchItem> {
        val q = query.trim().lowercase().replace(" ", "_")
        val hosts = listOf(
            "https://sg.media-imdb.com/suggestion/x/$q.json",
            "https://v2.sg.media-imdb.com/suggestion/x/$q.json",
            "https://v3.sg.media-imdb.com/suggestion/x/$q.json"
        )
        var body: String? = null
        for (h in hosts) {
            body = runCatching { get(h) }.getOrNull()
            if (body != null) break
        }
        if (body == null) return emptyList()

        val out = ArrayList<SearchItem>()
        val arr = JSONObject(body).optJSONArray("d") ?: return emptyList()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id")
            if (!id.startsWith("tt")) continue
            val img = it.optJSONObject("i")?.optString("imageUrl").orEmpty()
            val qType = it.optString("q")
            out += SearchItem(
                imdbId = id,
                title = it.optString("l"),
                year = it.optString("y"),
                kind = if (qType == "TV series") "series" else "movie",
                poster = imdbFull(img),
                posterHd = metahub("poster", id, "original")
            )
            if (out.size >= limit) break
        }
        return out
    }

    suspend fun detail(imdbId: String, kind: String = "movie"): Detail {
        val raw = get("https://v3-cinemeta.strem.io/meta/$kind/$imdbId.json")
        val m = JSONObject(raw).getJSONObject("meta")

        val trailers = ArrayList<Trailer>()
        m.optJSONArray("trailerStreams")?.let { a ->
            for (i in 0 until a.length()) {
                val t = a.optJSONObject(i) ?: continue
                val yt = t.optString("ytId")
                if (yt.isNotEmpty()) trailers += Trailer(t.optString("title"), yt, ytUrl(yt))
            }
        }
        m.optJSONArray("trailers")?.let { a ->
            for (i in 0 until a.length()) {
                val t = a.optJSONObject(i) ?: continue
                val yt = t.optString("source")
                if (yt.isNotEmpty() && trailers.none { it.ytId == yt })
                    trailers += Trailer(m.optString("name"), yt, ytUrl(yt), t.optString("type", "Trailer"))
            }
        }

        val episodes = ArrayList<Episode>()
        m.optJSONArray("videos")?.let { a ->
            for (i in 0 until a.length()) {
                val v = a.optJSONObject(i) ?: continue
                episodes += Episode(
                    season = v.optInt("season"),
                    number = v.optInt("number"),
                    name = v.optString("name"),
                    released = v.optString("firstAired")
                )
            }
        }

        return Detail(
            imdbId = imdbId,
            tmdbId = m.optInt("moviedb_id").takeIf { it > 0 },
            title = m.optString("name"),
            year = m.optString("year"),
            released = m.optString("released"),
            runtime = m.optString("runtime"),
            rating = m.optString("imdbRating"),
            genres = m.optJSONArray("genres")?.toStringList()
                ?: listOfNotNull(m.optString("genre").takeIf { it.isNotEmpty() }),
            plot = m.optString("description"),
            cast = m.optJSONArray("cast")?.toStringList().orEmpty().map { Cast(it) },
            director = m.optJSONArray("director")?.toStringList().orEmpty(),
            writer = m.optJSONArray("writer")?.toStringList().orEmpty(),
            country = m.optString("country"),
            awards = m.optString("awards"),
            poster = metahub("poster", imdbId, "original"),
            background = metahub("background", imdbId, "medium"),
            logo = metahub("logo", imdbId, "medium"),
            trailers = trailers,
            episodes = episodes
        )
    }

    /** Optional: call only if tmdbKey is set. */
    suspend fun tmdbDetail(tmdbId: Int, kind: String = "movie"): JSONObject {
        require(tmdbKey.isNotEmpty()) { "tmdbKey is empty" }
        val path = if (kind == "series") "tv" else "movie"
        val url = "https://api.themoviedb.org/3/$path/$tmdbId?api_key=$tmdbKey" +
            "&append_to_response=videos,credits,images,external_ids,release_dates,content_ratings,keywords,recommendations" +
            "&include_image_language=en,null&language=en-US"
        val d = JSONObject(get(url))

        // Rewrite every artwork path to /original/
        val poster = tmdbImage(d.optString("poster_path"))
        val backdrop = tmdbImage(d.optString("backdrop_path"))
        val videos = JSONArray()
        d.optJSONObject("videos")?.optJSONArray("results")?.let { a ->
            for (i in 0 until a.length()) {
                val v = a.optJSONObject(i) ?: continue
                if (v.optString("site") != "YouTube") continue
                videos.put(JSONObject().apply {
                    put("title", v.optString("name"))
                    put("type", v.optString("type"))
                    put("lang", v.optString("iso_639_1"))
                    put("official", v.optBoolean("official"))
                    put("yt", v.optString("key"))
                    put("url", ytUrl(v.optString("key")))
                })
            }
        }
        return JSONObject().apply {
            put("raw", d)
            put("poster", poster)
            put("background", backdrop)
            put("videos", videos)
        }
    }

    // ------------------------------------------------------------------ home rows

    /**
     * Keyless browse rows with real pagination.
     * cat: "top" | "year" | "imdbRating"; skip = 0, 50, 100 ...
     */
    suspend fun catalog(
        kind: String = "movie",
        cat: String = "top",
        genre: String? = null,
        search: String? = null,
        skip: Int = 0
    ): List<SearchItem> {
        val extras = ArrayList<String>()
        genre?.let { extras += "genre=" + java.net.URLEncoder.encode(it, "UTF-8") }
        search?.let { extras += "search=" + java.net.URLEncoder.encode(it, "UTF-8") }
        if (skip > 0) extras += "skip=$skip"
        var url = "https://v3-cinemeta.strem.io/catalog/$kind/$cat"
        if (extras.isNotEmpty()) url += "/" + extras.joinToString("&")
        url += ".json"

        val arr = JSONObject(get(url)).optJSONArray("metas") ?: return emptyList()
        val out = ArrayList<SearchItem>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optString("imdb_id").ifEmpty { m.optString("id") }
            out += SearchItem(
                imdbId = id,
                title = m.optString("name"),
                year = m.optString("year").ifEmpty { m.optString("releaseInfo") },
                kind = kind,
                poster = metahub("poster", id, "original"),
                posterHd = metahub("poster", id, "original"),
                released = m.optString("released").take(10)
            )
        }
        return out
    }

    // ------------------------------------------------------------------ images

    /** size: small | medium | large | original (poster only; bg/logo max at medium) */
    fun metahub(kind: String, imdbId: String, size: String = "original") =
        "https://images.metahub.space/$kind/$size/$imdbId/img"

    /** Upgrade any IMDb/Amazon thumb to the full original: _V1_QL75_UX190_... -> _V1_ */
    fun imdbFull(url: String): String {
        if (url.isEmpty()) return url
        val i = url.indexOf("._V1_")
        return if (i < 0) url else url.substring(0, i) + "._V1_.jpg"
    }

    /** size: w45 w185 w300 w500 w780 w1280 original */
    fun tmdbImage(path: String?, size: String = "original"): String =
        if (path.isNullOrEmpty()) "" else "https://image.tmdb.org/t/p/$size/" + path.trimStart('/')

    fun ytUrl(ytId: String) = "https://www.youtube.com/watch?v=$ytId"

    /** 1080p-ready thumbnail (YouTube maxres, falls back on player side). */
    fun ytThumb(ytId: String) = "https://i.ytimg.com/vi/$ytId/maxresdefault.jpg"

    // ------------------------------------------------------------------ net

    private suspend fun get(url: String): String = suspendCancellableCoroutine { cont ->
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        val call = client.newCall(req)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(c: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(c: Call, response: Response) {
                response.use {
                    val text = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        if (cont.isActive) cont.resumeWithException(IOException("HTTP ${it.code}"))
                    } else if (cont.isActive) cont.resume(text)
                }
            }
        })
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).mapNotNull { optString(it) }
}
