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
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** Observable so the log screen updates as lines arrive. */
    val lines = mutableStateListOf<String>()

    // Compose reads this list on the main thread, so writes are marshalled there too;
    // otherwise a line can stay invisible until something else triggers recomposition.
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun log(tag: String, message: String) {
        val line = "${time.format(Date())}  $tag  $message"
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

    fun clear() = synchronized(this) { lines.clear() }

    fun dump(): String = synchronized(this) { lines.joinToString("\n") }

    /** Captures crashes so they show up in the log instead of vanishing. */
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                log("CRASH", "${throwable.javaClass.name}: ${throwable.message}")
                throwable.stackTrace.take(12).forEach { log("CRASH", "  at $it") }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
