package com.primebox.ext

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Watches the extension repositories (GitHub) and keeps the installed extensions current without any
 * tapping: when the server has a newer version it shows the "Server update" pop-up, installs the new
 * files by itself, drops the cached home content and relaunches the app so everything starts fresh.
 */
object ExtensionUpdates {
    enum class Phase { Idle, Found, Installing, Done, Failed }

    data class Item(val name: String, val from: Int, val to: Int, val done: Boolean = false, val failed: Boolean = false)

    data class State(
        val phase: Phase = Phase.Idle,
        val items: List<Item> = emptyList(),
        val message: String = ""
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
    @Volatile private var lastCheck = 0L

    // only to stop the app-start check and the first on-resume firing twice in the same second
    private const val MIN_GAP_MS = 15L * 1000L

    /** Checks now (throttled unless [force]) and, when something is outdated, installs it and relaunches. */
    suspend fun checkAndInstall(context: Context, force: Boolean = false) {
        if (!running.compareAndSet(false, true)) return
        try {
            val now = System.currentTimeMillis()
            if (!force && now - lastCheck < MIN_GAP_MS) return
            if (!com.primebox.data.Net.isOnline(context)) return

            // a failed read (flaky network right as the app opens) is tried again, never counted as "checked"
            var outdated: List<ExtensionManager.Outdated>? = null
            for (attempt in 0 until 3) {
                outdated = runCatching { ExtensionManager.outdated(context) }.getOrNull()
                if (outdated != null) break
                delay(1500L * (attempt + 1))
            }
            if (outdated == null) {
                com.primebox.data.DevLog.log("EXT", "server check: could not read the repository")
                return
            }
            lastCheck = System.currentTimeMillis()
            com.primebox.data.DevLog.log("EXT", "server check: ${outdated.size} extension(s) newer on the server")
            // extensions the repository gained since the last check come along (family install)
            val added = runCatching { ExtensionManager.newFamilyMembers(context) }.getOrDefault(emptyList())
            if (added.isNotEmpty()) com.primebox.data.DevLog.log("EXT", "server check: ${added.size} new extension(s) in installed repositories")
            if (outdated.isEmpty() && added.isEmpty()) return

            var items = outdated.map { Item(it.plugin.name, it.have, it.plugin.version) } +
                added.map { Item(it.name, 0, it.version) }
            _state.value = State(Phase.Found, items, "A new version of an extension is on the server")
            delay(1400) // long enough to read the pop-up before the files start moving

            _state.value = State(Phase.Installing, items, "Installing the server update")
            var installed = 0
            outdated.forEachIndexed { i, o ->
                val (ok, msg) = runCatching { ExtensionManager.install(context, o.plugin, load = o.loaded) }
                    .getOrElse { false to (it.message ?: "failed") }
                com.primebox.data.DevLog.log("EXT", "server update ${o.plugin.name}: ${if (ok) "ok" else "failed — $msg"}")
                if (ok) installed++
                items = items.mapIndexed { j, it -> if (j == i) it.copy(done = ok, failed = !ok) else it }
                _state.value = State(Phase.Installing, items, "Installing the server update")
            }

            added.forEachIndexed { k, plugin ->
                val i = outdated.size + k
                val (ok, msg) = runCatching { ExtensionManager.install(context, plugin, load = true) }
                    .getOrElse { false to (it.message ?: "failed") }
                com.primebox.data.DevLog.log("EXT", "server new ${plugin.name}: ${if (ok) "ok" else "failed — $msg"}")
                if (ok) installed++
                items = items.mapIndexed { j, it -> if (j == i) it.copy(done = ok, failed = !ok) else it }
                _state.value = State(Phase.Installing, items, "Installing the server update")
            }

            if (installed > 0) {
                runCatching { com.primebox.data.HomeCache.clear(context) }
                _state.value = State(Phase.Done, items, "Updated. Refreshing the whole app…")
                delay(1600)
                ExtensionManager.restartApp(context)
            } else {
                _state.value = State(Phase.Failed, items, "Could not install the update. It will be tried again.")
                delay(2600)
                _state.value = State()
            }
        } finally {
            running.set(false)
        }
    }
}
