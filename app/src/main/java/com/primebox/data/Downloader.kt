package com.primebox.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Small download engine: progressive MP4 and HLS (segments are concatenated
 * into a single .ts file so it plays offline without a playlist).
 *
 * State lives in an immutable [StateFlow] so the UI recomposes on every change.
 * (The previous version mutated shared objects from several threads, which both
 * risked ConcurrentModificationException and meant Compose never saw progress.)
 */
object Downloader {

    private const val TAG = "PrimeBoxDownload"
    private const val STORE_KEY = "downloads_v1"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    enum class State { QUEUED, RUNNING, DONE, FAILED, PAUSED }

    data class Item(
        val id: String,
        val title: String,
        val poster: String?,
        val url: String,
        val referer: String?,
        val headers: Map<String, String>,
        val type: String,
        val quality: Int,
        val provider: String,
        val state: State = State.QUEUED,
        val progress: Int = 0,
        val filePath: String? = null,
        val bytes: Long = 0L,
        val totalBytes: Long = 0L,
        val speed: Long = 0L,
        val indeterminate: Boolean = false,
        val error: String? = null,
        /** the detail page this came from (a film or a whole series), so Downloads can group and reopen it */
        val contentUrl: String? = null,
        val contentTitle: String? = null,
        /** set for an episode of a series */
        val season: Int? = null,
        val episode: Int? = null
    ) {
        val isEpisode: Boolean get() = contentUrl != null && episode != null
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val calls = ConcurrentHashMap<String, Call>()
    /** ids the user stopped on purpose, so the cancelled transfer is shown as paused and not as a failure */
    private val pausing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val gates = ConcurrentHashMap<String, kotlinx.coroutines.sync.Semaphore>()
    private fun gateFor(item: Item) =
        gates.getOrPut(item.contentUrl ?: item.id) { kotlinx.coroutines.sync.Semaphore(1) }

    private val _items = MutableStateFlow<List<Item>>(emptyList())

    /** Newest state of every download, in the order they were started. */
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    @Volatile
    private var restored = false

    fun all(): List<Item> = _items.value

    private fun find(id: String): Item? = _items.value.firstOrNull { it.id == id }

    private fun update(id: String, change: (Item) -> Item) {
        _items.update { list -> list.map { if (it.id == id) change(it) else it } }
    }

    @Synchronized
    fun init(context: Context) {
        if (restored) return
        restored = true
        val raw = Store.getRaw(STORE_KEY) ?: return
        runCatching {
            val array = JSONArray(raw)
            val restoredItems = ArrayList<Item>()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val headers = HashMap<String, String>()
                o.optJSONObject("headers")?.let { h ->
                    h.keys().forEach { key -> headers[key] = h.optString(key) }
                }
                val path = o.optString("filePath").ifBlank { null }
                val done = o.optString("state") == "DONE" && path != null && File(path).exists()
                restoredItems += Item(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    poster = o.optString("poster").ifBlank { null },
                    url = o.optString("url"),
                    referer = o.optString("referer").ifBlank { null },
                    headers = headers,
                    type = o.optString("type", "VIDEO"),
                    quality = o.optInt("quality", 0),
                    provider = o.optString("provider"),
                    // anything that was still queued / running when the app died is
                    // shown as failed, so "tap to retry" (with resume) is available
                    state = if (done) State.DONE else if (o.optString("state") == "PAUSED") State.PAUSED else State.FAILED,
                    progress = if (done) 100 else o.optInt("progress", 0),
                    filePath = if (done) path else null,
                    contentUrl = o.optString("contentUrl").ifBlank { null },
                    contentTitle = o.optString("contentTitle").ifBlank { null },
                    season = if (o.has("season")) o.optInt("season") else null,
                    episode = if (o.has("episode")) o.optInt("episode") else null
                )
            }
            _items.value = restoredItems
        }

        // The saved list can be lost or incomplete while the files are still on disk.
        // Rebuild an entry for every media file that the list does not already know,
        // so a finished download never looks like it has to be downloaded again.
        runCatching {
            val known = _items.value.mapNotNull { it.filePath }.toHashSet()
            val found = ArrayList<Item>(_items.value)
            dir(context).listFiles()?.forEach { f ->
                if (!f.isFile || f.length() < 1024L) return@forEach
                if (f.extension.lowercase() !in setOf("mp4", "ts", "mkv", "webm")) return@forEach
                if (f.absolutePath in known) return@forEach
                val title = f.nameWithoutExtension
                    .substringAfter('-', f.nameWithoutExtension)
                    .replace('_', ' ')
                    .trim()
                found += Item(
                    id = f.name,
                    title = title.ifBlank { f.name },
                    poster = null,
                    url = "",
                    referer = null,
                    headers = emptyMap(),
                    type = "VIDEO",
                    quality = 0,
                    provider = "",
                    state = State.DONE,
                    progress = 100,
                    filePath = f.absolutePath,
                    contentUrl = null,
                    contentTitle = null,
                    season = null,
                    episode = null
                )
            }
            if (found.size != _items.value.size) {
                _items.value = found
                Log.i(TAG, "recovered ${found.size - known.size} files from disk")
            }
        }
        Log.i(TAG, "restored ${_items.value.size} downloads")
    }

    fun dir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "downloads").apply { mkdirs() }
    }

    fun start(context: Context, item: Item) {
        runCatching { com.primebox.DownloadService.start(context) }
        val appContext = context.applicationContext
        com.primebox.data.DevLog.log("DL", "start \"${item.title}\" type=${item.type} host=${runCatching { android.net.Uri.parse(item.url).host }.getOrNull()}")
        if (Store.wifiOnlyDownloads && Net.isMetered(context)) {
            com.primebox.compose.DownloadToast.show(item.title, item.poster, "Waiting for Wi-Fi: Wi-Fi only is on")
            return
        }
        val existing = find(item.id)
        if (existing != null && existing.state != State.FAILED && existing.state != State.PAUSED) return
        val resumedFrom = existing?.takeIf { it.state == State.PAUSED }
        pausing.remove(item.id)
        // keep the thumbnail with the film, so the Downloads page looks right offline
        PosterStore.ensure(appContext, item.poster)

        val fresh = item.copy(
            state = State.QUEUED, progress = resumedFrom?.progress ?: 0, filePath = null,
            bytes = resumedFrom?.bytes ?: 0L, totalBytes = resumedFrom?.totalBytes ?: 0L, speed = 0L,
            indeterminate = false, error = null
        )
        _items.update { list ->
            if (existing == null) list + fresh else list.map { if (it.id == fresh.id) fresh else it }
        }
        persist()
        com.primebox.compose.DownloadToast.show(fresh.title, fresh.poster, "Download started")
        // episodes of one series go one after the other; separate titles still download side by side
        jobs[fresh.id] = scope.launch { gateFor(fresh).withPermit { run(appContext, fresh) } }
    }

    /** true once the user deleted or paused this download, so any loop still running must stop */
    private fun stopped(id: String) = find(id) == null || pausing.contains(id)

    /** Stops a running or queued download but keeps what is already on disk; [start] again resumes it. */
    fun pause(item: Item) {
        com.primebox.data.DevLog.log("DL", "pause \"${item.title}\"")
        pausing.add(item.id)
        update(item.id) { if (it.state == State.RUNNING || it.state == State.QUEUED) it.copy(state = State.PAUSED, speed = 0L) else it }
        jobs.remove(item.id)?.cancel()
        calls.remove(item.id)?.cancel()
        persist()
    }

    fun delete(item: Item) {
        com.primebox.data.DevLog.log("DL", "delete \"${item.title}\"")
        // stop the transfer first so it cannot recreate the file or re-add the entry
        jobs.remove(item.id)?.cancel()
        calls.remove(item.id)?.cancel()
        val path = find(item.id)?.filePath ?: item.filePath
        _items.update { list -> list.filterNot { it.id == item.id } }
        path?.let { runCatching { File(it).delete() } }
        persist()
    }

    /** Same id the UI uses for a link, so sheets can tell whether it is already downloaded. */
    fun idFor(url: String): String = Integer.toHexString(url.hashCode())

    fun stateOf(url: String): State? = find(idFor(url))?.state

    /** Every download that belongs to one detail page (a film's single file, or a series' episodes). */
    fun forContent(contentUrl: String): List<Item> = _items.value.filter { it.contentUrl == contentUrl }

    /**
     * Best-effort size of a download before it starts. Direct files: Content-Length (HEAD, then a
     * 1-byte ranged GET). HLS: estimated from total segment duration x playlist bandwidth.
     * Returns null when the server does not tell.
     */
    suspend fun probeSize(url: String, referer: String?, headers: Map<String, String>, hls: Boolean): Long? =
        withContext(Dispatchers.IO) {
            val probe = Item(
                id = "probe", title = "", poster = null, url = url, referer = referer, headers = headers,
                type = if (hls) "M3U8" else "VIDEO", quality = 0, provider = ""
            )
            try {
                if (hls) hlsEstimate(probe) else directSize(probe)
            } catch (t: Throwable) {
                null
            } finally {
                calls.remove("probe")
            }
        }

    private fun directSize(item: Item): Long? {
        newCall(item, request(item.url, item).newBuilder().head().build()).execute().use { response ->
            if (response.isSuccessful) {
                val length = response.header("Content-Length")?.toLongOrNull()
                if (length != null && length > 0) return length
            }
        }
        newCall(item, request(item.url, item).newBuilder().header("Range", "bytes=0-0").build()).execute().use { response ->
            response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { return it }
            val length = response.body?.contentLength() ?: -1L
            if (response.code == 200 && length > 0) return length
        }
        return null
    }

    private fun hlsEstimate(item: Item): Long? {
        var text = fetchText(item, item.url)
        var bandwidth = 0L
        if (text.contains("#EXT-X-STREAM-INF")) {
            val lines = text.lines()
            var bestUrl: String? = null
            var bestBandwidth = -1L
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (!line.startsWith("#EXT-X-STREAM-INF")) continue
                val b = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val next = lines.getOrNull(i + 1)?.trim()
                if (!next.isNullOrBlank() && !next.startsWith("#") && b >= bestBandwidth) {
                    bestBandwidth = b
                    bestUrl = resolve(item.url, next)
                }
            }
            val variant = bestUrl ?: return null
            bandwidth = bestBandwidth
            text = fetchText(item, variant)
        }
        val seconds = Regex("#EXTINF:([0-9.]+)").findAll(text).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }
        if (seconds <= 0.0 || bandwidth <= 0L) return null
        return (seconds * bandwidth / 8.0).toLong()
    }

    fun isDownloaded(url: String): Boolean =
        _items.value.any { it.url == url && it.state == State.DONE }

    // ------------------------------------------------------------------ runner

    private fun run(context: Context, item: Item) {
        val target = File(dir(context), "${item.id}.${if (item.type == "M3U8") "ts" else "mp4"}")
        update(item.id) { it.copy(state = State.RUNNING, progress = if (it.progress in 1..99) it.progress else 0) }
        com.primebox.data.DevLog.log("DL", "running \"${item.title}\" -> ${target.name}  free space ${target.parentFile?.usableSpace?.div(1048576)} MB")
        try {
            if (item.type == "M3U8") downloadHls(item, target) else downloadDirect(item, target)
            if (!target.exists() || target.length() < 1024L) {
                throw IllegalStateException("empty download (0 bytes)")
            }
            // a saved file that is not a real video container can never play, so reject it
            // here instead of letting the player fail with a generic IO error
            val head = ByteArray(16)
            runCatching { target.inputStream().use { it.read(head) } }
            val magic = String(head, Charsets.ISO_8859_1)
            val atom = magic.substring(4, 8)
            // an mp4 may also start with moov / mdat / free / wide / skip instead of ftyp
            val isMp4 = atom == "ftyp" || atom == "moov" || atom == "mdat" || atom == "free" || atom == "wide" || atom == "skip" ||
                magic.startsWith("RIFF")
            val isTs = head[0] == 0x47.toByte()
            val isMkv = head[0] == 0x1A.toByte() && head[1] == 0x45.toByte()
            val isPlaylist = magic.startsWith("#EXTM3U")
            com.primebox.data.DevLog.log(
                "DL", "finished ${item.title}: ${target.length()} bytes, head=" +
                    magic.take(8).replace("\u0000", ".")
            )
            if (isPlaylist) {
                // the link was a playlist, not a media file: keep it and play it as HLS
                target.renameTo(File(target.parentFile, target.nameWithoutExtension + ".m3u8"))
                val hls = File(target.parentFile, target.nameWithoutExtension + ".m3u8")
                update(item.id) {
                    it.copy(
                        state = State.DONE, progress = 100, filePath = hls.absolutePath,
                        bytes = hls.length(), totalBytes = hls.length(),
                        speed = 0L, indeterminate = false, error = null
                    )
                }
                com.primebox.DownloadService.notifyFinished(context, item.title, true, item.poster)
                com.primebox.compose.DownloadToast.show(item.title, item.poster, "Download complete")
                return
            }
            if (!isMp4 && !isTs && !isMkv) {
                runCatching { target.delete() }
                throw IllegalStateException("the server did not send a video file")
            }
            update(item.id) {
                it.copy(
                    state = State.DONE, progress = 100, filePath = target.absolutePath,
                    bytes = target.length(), totalBytes = target.length(),
                    speed = 0L, indeterminate = false, error = null
                )
            }
            Log.i(TAG, "downloaded ${item.title} -> ${target.absolutePath}")
            com.primebox.data.DevLog.log("DL", "DONE \"${item.title}\" ${target.length() / 1048576} MB")
            com.primebox.DownloadService.notifyFinished(context, item.title, true, item.poster)
            com.primebox.compose.DownloadToast.show(item.title, item.poster, "Download complete")
        } catch (t: Throwable) {
            if (pausing.remove(item.id)) {
                // stopped by the user: the partial file stays, nothing to report
                update(item.id) { it.copy(state = State.PAUSED, speed = 0L, error = null) }
            } else if (find(item.id) == null) {
                // deleted while running
                runCatching { target.delete() }
            } else {
                Log.e(TAG, "download failed: ${item.title}", t)
                com.primebox.data.DevLog.logError("DL", "FAILED \"${item.title}\" at ${target.length() / 1048576} MB", t)
                // the partial file is kept on purpose: a retry resumes from it
                update(item.id) { it.copy(state = State.FAILED, speed = 0L, error = t.message) }
                com.primebox.DownloadService.notifyFinished(context, item.title, false, item.poster)
                com.primebox.compose.DownloadToast.show(item.title, item.poster, "Download failed")
            }
        } finally {
            calls.remove(item.id)
            jobs.remove(item.id)
        }
        persist()
    }

    // ------------------------------------------------------------ downloaders

    private fun request(url: String, item: Item, rangeStart: Long? = null): Request {
        val builder = Request.Builder().url(url).header("User-Agent", UA)
        if (rangeStart != null) builder.header("Range", "bytes=$rangeStart-")
        if (!item.referer.isNullOrBlank()) builder.header("Referer", item.referer)
        item.headers.forEach { (k, v) -> if (k.lowercase() != "range") builder.header(k, v) }
        return builder.build()
    }

    private fun newCall(item: Item, request: Request): Call =
        client.newCall(request).also { calls[item.id] = it }

    /**
     * Progressive download with resume: if the transfer drops, the next attempt
     * continues from the bytes already on disk (HTTP Range) instead of starting over.
     */
    private fun downloadDirect(item: Item, target: File) {
        var attempts = 0
        var lastError: Throwable? = null
        while (attempts < 3) {
            if (stopped(item.id)) throw IllegalStateException("cancelled")
            val resumeFrom = if (target.exists()) target.length() else 0L
            try {
                newCall(item, request(item.url, item, if (resumeFrom > 0) resumeFrom else null)).execute().use { response ->
                    if (response.code == 416) {
                        // server rejected the range: start clean
                        target.delete()
                        throw IllegalStateException("range rejected")
                    }
                    if (!response.isSuccessful && response.code != 206) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val appending = response.code == 206 && resumeFrom > 0
                    val base = if (appending) resumeFrom else 0L
                    val body = response.body ?: throw IllegalStateException("empty body")
                    val length = body.contentLength()
                    val total = if (length <= 0) 0L else length + base
                    update(item.id) {
                        it.copy(
                            totalBytes = total,
                            indeterminate = total <= 0,
                            bytes = base,
                            progress = if (total > 0) ((base * 100) / total).toInt().coerceIn(0, 99) else 0
                        )
                    }

                    java.io.FileOutputStream(target, appending).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(128 * 1024)
                            var written = base
                            var windowStart = System.currentTimeMillis()
                            var windowBytes = 0L
                            var speed = 0L
                            var lastTick = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                written += read
                                windowBytes += read
                                val now = System.currentTimeMillis()
                                val elapsed = now - windowStart
                                if (elapsed >= 400) {
                                    speed = windowBytes * 1000L / elapsed
                                    windowStart = now
                                    windowBytes = 0L
                                }
                                if (now - lastTick > 300) {
                                    lastTick = now
                                    val bytesNow = written
                                    val speedNow = speed
                                    update(item.id) {
                                        it.copy(
                                            bytes = bytesNow,
                                            speed = speedNow,
                                            progress = if (total > 0) ((bytesNow * 100) / total).toInt().coerceIn(0, 99) else it.progress
                                        )
                                    }
                                }
                            }
                            // the server closed early: a short file would never play, so resume instead
                            if (total > 0 && written < total) {
                                throw java.io.IOException("connection ended early at $written of $total bytes")
                            }
                        }
                    }
                }
                return
            } catch (t: Throwable) {
                lastError = t
                if (stopped(item.id)) throw t
                attempts++
                com.primebox.data.DevLog.log("DL", "attempt $attempts/3 failed for \"${item.title}\": ${t.javaClass.simpleName} ${t.message}")
                if (attempts >= 3) break
                Thread.sleep(600L * attempts)
            }
        }
        throw lastError ?: IllegalStateException("download failed")
    }

    private fun downloadHls(item: Item, target: File) {
        val playlistUrl = item.url
        var playlist = fetchText(item, playlistUrl)

        // master playlist -> pick the highest bandwidth variant
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            val lines = playlist.lines()
            var bestUrl: String? = null
            var bestBandwidth = -1L
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val next = lines.getOrNull(i + 1)?.trim()
                    if (!next.isNullOrBlank() && !next.startsWith("#") && bandwidth >= bestBandwidth) {
                        bestBandwidth = bandwidth
                        bestUrl = resolve(playlistUrl, next)
                    }
                }
            }
            val variant = bestUrl ?: error("no variant playlist")
            playlist = fetchText(item, variant)
            return downloadSegments(item, target, playlist, variant)
        }
        downloadSegments(item, target, playlist, playlistUrl)
    }

    private fun downloadSegments(item: Item, target: File, playlist: String, playlistUrl: String) {
        // Concatenating segments only works for plain MPEG-TS. Fail loudly instead of
        // silently writing a file that will never play.
        if (Regex("#EXT-X-KEY:.*METHOD=(?!NONE)", RegexOption.IGNORE_CASE).containsMatchIn(playlist)) {
            error("Encrypted HLS streams can't be downloaded")
        }
        if (playlist.contains("#EXT-X-MAP")) {
            error("This HLS stream (fMP4) can't be downloaded")
        }

        val segments = playlist.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { resolve(playlistUrl, it) }
        if (segments.isEmpty()) error("playlist has no segments")

        update(item.id) { it.copy(indeterminate = false, totalBytes = 0L) }
        var written = 0L
        var windowStart = System.currentTimeMillis()
        var windowBytes = 0L
        var speed = 0L
        target.outputStream().use { output ->
            segments.forEachIndexed { index, segment ->
                if (stopped(item.id)) throw IllegalStateException("cancelled")
                // some CDNs drop a segment now and then: retry before giving up
                var attempt = 0
                var ok = false
                var lastError: Throwable? = null
                while (attempt < 3 && !ok) {
                    try {
                        newCall(item, request(segment, item)).execute().use { response ->
                            if (!response.isSuccessful) error("segment HTTP ${response.code}")
                            val body = response.body ?: error("empty segment")
                            body.byteStream().use { input ->
                                val buffer = ByteArray(128 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    written += read
                                    windowBytes += read
                                }
                            }
                        }
                        ok = true
                    } catch (t: Throwable) {
                        lastError = t
                        if (stopped(item.id)) throw t
                        attempt++
                        Thread.sleep(350L * attempt)
                    }
                }
                if (!ok) error("segment ${index + 1} failed: ${lastError?.message}")
                val now = System.currentTimeMillis()
                val elapsed = now - windowStart
                if (elapsed >= 400) {
                    speed = windowBytes * 1000L / elapsed
                    windowStart = now
                    windowBytes = 0L
                }
                val bytesNow = written
                val speedNow = speed
                update(item.id) {
                    it.copy(
                        bytes = bytesNow,
                        speed = speedNow,
                        progress = (((index + 1) * 100) / segments.size).coerceIn(0, 99)
                    )
                }
            }
        }
    }

    private fun fetchText(item: Item, url: String): String =
        newCall(item, request(url, item)).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.string() ?: error("empty playlist")
        }

    private fun resolve(base: String, relative: String): String {
        return try {
            java.net.URI(base).resolve(relative).toString()
        } catch (t: Throwable) {
            relative
        }
    }

    // -------------------------------------------------------------- plumbing

    @Synchronized
    private fun persist() {
        val array = JSONArray()
        _items.value.forEach { item ->
            val headers = JSONObject()
            item.headers.forEach { (k, v) -> headers.put(k, v) }
            array.put(
                JSONObject()
                    .put("contentUrl", item.contentUrl ?: "")
                    .put("contentTitle", item.contentTitle ?: "")
                    .apply {
                        item.season?.let { put("season", it) }
                        item.episode?.let { put("episode", it) }
                    }
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("poster", item.poster ?: "")
                    .put("url", item.url)
                    .put("referer", item.referer ?: "")
                    .put("headers", headers)
                    .put("type", item.type)
                    .put("quality", item.quality)
                    .put("provider", item.provider)
                    .put("state", item.state.name)
                    .put("progress", item.progress)
                    .put("filePath", item.filePath ?: "")
            )
        }
        Store.putRaw(STORE_KEY, array.toString())
    }
}
