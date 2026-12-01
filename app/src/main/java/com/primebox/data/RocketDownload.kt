package com.primebox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit

/**
 * Rocket download engine: splits a file into several Range requests so the transfer
 * runs at the real network throughput instead of one connection's worth.
 * Falls back to a single stream when the server does not support ranges.
 */
object RocketDownload {

    data class Progress(val downloaded: Long, val total: Long, val bytesPerSecond: Long) {
        val percent: Int
            get() = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun download(
        url: String,
        target: File,
        connections: Int = 6,
        headers: Map<String, String> = emptyMap(),
        onProgress: (Progress) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val total = probeSize(url, headers)
        if (total <= 0L) return@withContext singleStream(url, target, headers, onProgress)

        val done = AtomicLong(0)
        val start = System.currentTimeMillis()

        fun report() {
            val elapsed = ((System.currentTimeMillis() - start) / 1000.0).coerceAtLeast(0.2)
            onProgress(Progress(done.get(), total, (done.get() / elapsed).toLong()))
        }

        val parts = connections.coerceIn(1, 8)
        val chunk = total / parts
        RandomAccessFile(target, "rw").use { it.setLength(total) }

        coroutineScope {
            for (i in 0 until parts) {
                val from = i * chunk
                val to = if (i == parts - 1) total - 1 else (from + chunk - 1)
                launch(Dispatchers.IO) {
                    fetchRange(url, target, from, to, headers, done) { report() }
                }
            }
        }
        report()
        if (target.length() != total) throw IllegalStateException("incomplete download (${target.length()}/$total)")
        target
    }

    private fun probeSize(url: String, headers: Map<String, String>): Long {
        return runCatching {
            val builder = Request.Builder().url(url).header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> builder.header(k, v) }
            client.newCall(builder.build()).execute().use { response ->
                val range = response.header("Content-Range")
                range?.substringAfterLast('/')?.toLongOrNull()
                    ?: response.header("Content-Length")?.toLongOrNull()
                    ?: 0L
            }
        }.getOrDefault(0L)
    }

    private fun fetchRange(
        url: String,
        target: File,
        from: Long,
        to: Long,
        headers: Map<String, String>,
        done: AtomicLong,
        report: () -> Unit
    ) {
        val builder = Request.Builder().url(url).header("Range", "bytes=$from-$to")
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body ?: throw IllegalStateException("empty body")
            RandomAccessFile(target, "rw").use { file ->
                file.seek(from)
                body.byteStream().use { input ->
                    val buffer = ByteArray(256 * 1024)
                    var sinceReport = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        file.write(buffer, 0, read)
                        done.addAndGet(read.toLong())
                        sinceReport += read
                        if (sinceReport > 512 * 1024) {
                            sinceReport = 0
                            report()
                        }
                    }
                }
            }
        }
    }

    private fun singleStream(
        url: String,
        target: File,
        headers: Map<String, String>,
        onProgress: (Progress) -> Unit
    ): File {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body ?: throw IllegalStateException("empty body")
            val total = body.contentLength()
            val start = System.currentTimeMillis()
            var done = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val elapsed = ((System.currentTimeMillis() - start) / 1000.0).coerceAtLeast(0.2)
                        onProgress(Progress(done, total, (done / elapsed).toLong()))
                    }
                }
            }
        }
        return target
    }
}
