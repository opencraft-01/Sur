package com.primebox.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Thumbnails of downloaded films, kept for good next to the films themselves (not in the image
 * cache, which is a small LRU and gets emptied). They are saved when a download starts; any
 * title whose thumbnail is missing (it was offline then) is fetched the next time the
 * Downloads page is opened with a connection. [resolve] then hands the local file to the image
 * loader, so the picture shows with no network at all.
 */
object PosterStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = ConcurrentHashMap.newKeySet<String>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Bumped whenever a thumbnail lands, so screens showing a placeholder re-check. */
    val version = MutableStateFlow(0)

    private fun dir(context: Context) = File(context.applicationContext.filesDir, "posters").apply { mkdirs() }

    private fun name(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun fileFor(context: Context, url: String) = File(dir(context), name(url) + ".img")

    /** The saved copy when there is one, else the url itself. */
    fun resolve(context: Context, url: String): Any {
        if (!url.startsWith("http")) return url
        val f = fileFor(context, url)
        return if (f.exists() && f.length() > 0) f else url
    }

    fun has(context: Context, url: String?): Boolean =
        url.isNullOrBlank() || !url.startsWith("http") || fileFor(context, url).let { it.exists() && it.length() > 0 }

    /** Saves the thumbnail if it is not saved yet. Silent when offline: it is tried again later. */
    fun ensure(context: Context, url: String?) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return
        val app = context.applicationContext
        if (has(app, url) || !busy.add(url)) return
        scope.launch {
            try {
                val target = fileFor(app, url)
                val tmp = File(target.parentFile, target.name + ".part")
                client.newCall(
                    Request.Builder().url(url)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                        .build()
                ).execute().use { resp ->
                    val type = resp.header("Content-Type").orEmpty()
                    if (resp.isSuccessful && (type.startsWith("image") || type.isEmpty())) {
                        resp.body?.byteStream()?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                        if (tmp.length() > 0 && tmp.renameTo(target)) {
                            DevLog.log("POSTER", "saved thumbnail ${target.length() / 1024} KB")
                            version.value = version.value + 1
                        } else tmp.delete()
                    }
                }
            } catch (_: Throwable) {
                // offline or refused: next visit tries again
            } finally {
                busy.remove(url)
            }
        }
    }

    /** A small decoded copy of the saved thumbnail, for notifications; null until it has been saved. */
    fun bitmap(context: Context, url: String?, maxPx: Int = 256): android.graphics.Bitmap? {
        if (url.isNullOrBlank()) return null
        val app = context.applicationContext
        if (!url.startsWith("http")) return null
        val f = fileFor(app, url)
        if (!f.exists() || f.length() == 0L) { ensure(app, url); return null }
        return runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
            android.graphics.BitmapFactory.decodeFile(
                f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }.getOrNull()
    }

    fun ensureAll(context: Context, urls: Collection<String?>) = urls.forEach { ensure(context, it) }
}
