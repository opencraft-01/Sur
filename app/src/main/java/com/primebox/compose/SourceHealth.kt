package com.primebox.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.primebox.ext.ExtensionManager
import com.primebox.ext.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Real-time health check of every installed source: asks each provider for its
 * first home page and records how long it took, or why it failed.
 */
object SourceHealth {

    data class Result(
        val provider: MainAPI,
        val ok: Boolean,
        val reason: String,
        val ms: Long
    )

    val results = mutableStateListOf<Result>()

    var running by mutableStateOf(false)
        private set

    /** Runs the check sequentially so a slow site cannot starve the others. */
    suspend fun testAll() {
        com.primebox.data.DevLog.log("HEALTH", "testing every installed source")
        if (running) return
        running = true
        results.clear()
        val providers = Providers.enabled()
        for (api in providers) {
            val started = System.currentTimeMillis()
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val page = api.mainPage.firstOrNull() ?: MainPageData("", "", false)
                    val response = withTimeout(15_000) {
                        api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages))
                    }
                    val total = response?.items?.sumOf { it.list.size } ?: 0
                    if (total == 0) "Returned no content" else null
                }
            }
            val failure: String? = outcome.getOrNull() ?: outcome.exceptionOrNull()?.let { human(it) }
            com.primebox.data.DevLog.log("HEALTH", "${api.name}: " + (failure ?: "ok"))
            results.add(
                Result(
                    provider = api,
                    ok = failure == null,
                    reason = failure ?: "Working",
                    ms = System.currentTimeMillis() - started
                )
            )
        }
        running = false
    }

    /** Turns an exception into something a normal person can read. */
    fun human(t: Throwable): String {
        val message = t.message.orEmpty()
        return when {
            t is kotlinx.coroutines.TimeoutCancellationException -> "Timed out after 15s"
            t is UnknownHostException -> "Site not reachable (DNS)"
            t is SocketTimeoutException -> "Connection timed out"
            t is SSLException -> "Certificate problem"
            message.contains("403") -> "Blocked by the site (403)"
            message.contains("404") -> "Page not found (404)"
            message.contains("429") -> "Too many requests (429)"
            message.contains("500") || message.contains("502") || message.contains("503") ->
                "Site server error (${message.filter { it.isDigit() }.take(3)})"
            message.isNotBlank() -> message.take(120)
            else -> t.javaClass.simpleName
        }
    }

    /** The installed .cs3 that provides this api, if it can be matched. */
    fun loadedFor(api: MainAPI): ExtensionManager.Loaded? =
        ExtensionManager.loaded().firstOrNull { entry -> entry.providers.any { it === api } }
}
