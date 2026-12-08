package com.primebox.data

import androidx.compose.runtime.mutableStateListOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live in-app log. Everything the app does — extension loading, provider requests,
 * link extraction, downloads, updates — is appended here and streamed to the
 * Developer log screen while the app runs.
 */
object DevLog {

    private const val MAX_LINES = 3000
    private val time = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    /** The screen the user is on right now; set by the root composable, shown in tap lines. */
    @Volatile var screen: String = "-"

    /** Observable so the log screen updates as lines arrive. */
    val lines = mutableStateListOf<String>()

    // Compose reads this list on the main thread, so writes are marshalled there too;
    // otherwise a line can stay invisible until something else triggers recomposition.
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun log(tag: String, message: String) {
        val line = "${time.get()!!.format(Date())}  $tag  $message"
        runCatching { android.util.Log.d("PrimeBox/$tag", message) }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            append(line)
        } else {
            main.post { append(line) }
        }
    }

    @Synchronized
    private fun append(line: String) {
        lines.add(line)
        if (lines.size > MAX_LINES) {
            repeat(lines.size - MAX_LINES) { lines.removeAt(0) }
        }
    }

    /** Throwable as a few readable lines (cause chain, top stack frames). */
    fun logError(tag: String, what: String, t: Throwable) {
        log(tag, "$what: ${t.javaClass.simpleName}: ${t.message}")
        var c = t.cause
        var depth = 0
        while (c != null && depth < 4) {
            log(tag, "  caused by ${c.javaClass.name}: ${c.message}")
            c = c.cause
            depth++
        }
        t.stackTrace.take(4).forEach { log(tag, "    at $it") }
    }

    fun clear() = synchronized(this) { lines.clear() }

    fun dump(): String = synchronized(this) { lines.joinToString("\n") }

    /** Captures crashes so they show up in the log instead of vanishing. */
    @Volatile private var crashFile: java.io.File? = null

    /** Called once from the application so a crash survives the process dying. */
    fun attach(context: android.content.Context) {
        crashFile = java.io.File(context.filesDir, "last_crash.txt")
    }

    /** Replays the previous run's crash into the live log, then clears it. */
    fun replayCrash() {
        val f = crashFile ?: return
        runCatching {
            if (!f.exists()) return
            val text = f.readText()
            if (text.isNotBlank()) {
                log("CRASH", "previous run crashed:")
                text.lines().filter { it.isNotBlank() }.take(40).forEach { log("CRASH", "  $it") }
            }
            f.delete()
        }
    }

    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                log("CRASH", "${throwable.javaClass.name}: ${throwable.message}")
                throwable.stackTrace.take(12).forEach { log("CRASH", "  at $it") }
                // write it down: the in-memory log dies with the process
                crashFile?.let { f ->
                    val body = buildString {
                        appendLine("${throwable.javaClass.name}: ${throwable.message}")
                        throwable.stackTrace.take(30).forEach { appendLine("  at $it") }
                    }
                    f.writeText(body)
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
