package com.primebox.data

import android.content.Context
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A copy of a title's Detail page, kept on the phone as soon as something of it is downloaded.
 * With no network the page is built again from this copy, so the episode list, storyline and cast are
 * still there, downloaded episodes play, and the others stay dimmed.
 */
object DetailSnapshots {

    private fun file(context: Context, url: String): File {
        val dir = File(context.filesDir, "detail_snap").apply { mkdirs() }
        return File(dir, Integer.toHexString(url.hashCode()) + ".json")
    }

    fun has(context: Context, url: String): Boolean = file(context, url).exists()

    fun save(context: Context, url: String, r: LoadResponse, episodes: List<Episode>) {
        runCatching {
            val o = JSONObject()
            o.put("name", r.name)
            o.put("type", r.type.name)
            o.put("poster", r.posterUrl ?: "")
            o.put("background", r.backgroundPosterUrl ?: "")
            o.put("plot", r.plot ?: "")
            o.put("year", r.year ?: 0)
            o.put("duration", r.duration ?: 0)
            o.put("tags", JSONArray(r.tags.orEmpty()))
            val cast = JSONArray()
            r.actors.orEmpty().forEach { cast.put(JSONObject().put("name", it.actor.name).put("image", it.actor.image ?: "")) }
            o.put("actors", cast)
            if (r is MovieLoadResponse) o.put("dataUrl", r.dataUrl)
            val eps = JSONArray()
            episodes.forEach { e ->
                eps.put(
                    JSONObject()
                        .put("data", e.data).put("name", e.name ?: "").put("season", e.season ?: -1)
                        .put("episode", e.episode ?: -1).put("poster", e.posterUrl ?: "")
                        .put("description", e.description ?: "").put("runTime", e.runTime ?: 0)
                )
            }
            o.put("episodes", eps)
            file(context, url).writeText(o.toString())
        }.onFailure { DevLog.log("DETAIL", "snapshot not saved: ${it.message}") }
    }

    suspend fun restore(context: Context, api: MainAPI, url: String): LoadResponse? = runCatching {
        val f = file(context, url)
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        val type = runCatching { TvType.valueOf(o.optString("type")) }.getOrDefault(TvType.TvSeries)
        val name = o.optString("name")
        fun s(k: String) = o.optString(k).takeIf { it.isNotBlank() }
        val tags = o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val cast = o.optJSONArray("actors")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i) ?: return@mapNotNull null
                ActorData(Actor(c.optString("name"), c.optString("image").takeIf { it.isNotBlank() }))
            }
        }.orEmpty()
        val episodes = o.optJSONArray("episodes")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val e = a.optJSONObject(i) ?: return@mapNotNull null
                api.newEpisode(url = e.optString("data"), initializer = {
                    this.name = e.optString("name").takeIf { it.isNotBlank() }
                    this.season = e.optInt("season", -1).takeIf { it >= 0 }
                    this.episode = e.optInt("episode", -1).takeIf { it >= 0 }
                    this.posterUrl = e.optString("poster").takeIf { it.isNotBlank() }
                    this.description = e.optString("description").takeIf { it.isNotBlank() }
                    this.runTime = e.optInt("runTime", 0).takeIf { it > 0 }
                }, fix = false)
            }
        }.orEmpty()

        val response: LoadResponse = if (o.has("dataUrl")) {
            api.newMovieLoadResponse(name, url, type, o.optString("dataUrl")) {}
        } else {
            api.newTvSeriesLoadResponse(name, url, type, episodes) {}
        }
        response.posterUrl = s("poster")
        response.backgroundPosterUrl = s("background")
        response.plot = s("plot")
        response.year = o.optInt("year", 0).takeIf { it > 0 }
        response.duration = o.optInt("duration", 0).takeIf { it > 0 }
        response.tags = tags
        response.actors = cast
        response
    }.onFailure { DevLog.log("DETAIL", "snapshot restore failed: ${it.message}") }.getOrNull()
}
