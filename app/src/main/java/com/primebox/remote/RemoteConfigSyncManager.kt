package com.primebox.remote

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.primebox.data.DevLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Keeps the app's copy of the published configuration (Firestore `config/published`) up to date:
 * cache first, then one listener while the app is in front, validation before anything is used, and a
 * rejected configuration never replaces the last valid one. Extension loading and searching are not touched.
 */
object RemoteConfigSyncManager {
    private const val MANIFEST = "config/published"

    private val _config = MutableStateFlow<RemoteConfig?>(null)
    val config: StateFlow<RemoteConfig?> = _config.asStateFlow()

    /** idle, syncing, ok, offline or failed */
    private val _state = MutableStateFlow("idle")
    val state: StateFlow<String> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var listener: ListenerRegistration? = null
    private var retry: Job? = null
    private var backoffMs = 5_000L

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        // 1. the saved configuration is in use before anything is fetched
        RemoteConfigCache.load(context)?.let {
            _config.value = it
            AppVerificationReporter.mark("configReceived", "ok")
            AppVerificationReporter.mark("configValidated", "ok")
        }
    }

    /** Called when the app comes to the front. Only one listener ever exists. */
    fun start() {
        val ctx = appContext ?: return
        if (listener != null) return
        if (runCatching { com.google.firebase.FirebaseApp.getApps(ctx).isEmpty() }.getOrDefault(true)) {
            DevLog.log("REMOTE", "Firebase is not initialised (google-services.json missing?)")
            _state.value = "failed"
            return
        }
        _state.value = "syncing"
        listener = runCatching {
            FirebaseFirestore.getInstance().document(MANIFEST).addSnapshotListener { snap, err ->
                if (err != null) {
                    DevLog.log("REMOTE", "listener error: ${err.code} ${err.message}")
                    _state.value = if (_config.value != null) "offline" else "failed"
                    AppVerificationReporter.mark("configReceived", "failed", err.message)
                    // permission errors end the listener: attach a new one later, with growing gaps
                    stop()
                    scheduleRetry()
                    return@addSnapshotListener
                }
                backoffMs = 5_000L
                val data = snap?.data
                if (data == null) {
                    _state.value = "ok"
                    AppVerificationReporter.mark("configReceived", "pending", "nothing published yet")
                    return@addSnapshotListener
                }
                scope.launch { process(data) }
            }
        }.getOrNull()
    }

    fun stop() {
        listener?.remove()
        listener = null
    }

    /** Manual refresh: asks the server directly. */
    fun refresh() {
        scope.launch {
            _state.value = "syncing"
            runCatching {
                val snap = FirebaseFirestore.getInstance().document(MANIFEST).get(Source.SERVER).awaitResult()
                snap.data?.let { process(it) }
                _state.value = "ok"
            }.onFailure {
                DevLog.log("REMOTE", "refresh failed: ${it.message}")
                _state.value = if (_config.value != null) "offline" else "failed"
            }
        }
    }

    private fun scheduleRetry() {
        if (retry?.isActive == true) return
        retry = scope.launch {
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(5 * 60_000L)
            start()
        }
    }

    private suspend fun process(manifest: Map<String, Any?>) {
        val ctx = appContext ?: return
        runCatching {
            val current = _config.value
            val version = (manifest["version"] as? Number)?.toLong() ?: 0L
            val publishId = manifest["publishId"] as? String
            // same version again (metadata change, listener re-fire): nothing to rebuild
            if (current != null && current.version == version && current.publishId == publishId) {
                _state.value = "ok"; return
            }
            AppVerificationReporter.mark("configReceived", "ok")
            // a big configuration is a manifest plus a versioned snapshot document
            val body: Map<String, Any?> = (manifest["snapshotPath"] as? String)?.takeIf { it.isNotBlank() }?.let { path ->
                val snap = FirebaseFirestore.getInstance().document(path).get().awaitResult().data.orEmpty()
                manifest + snap
            } ?: manifest
            // Timestamps -> milliseconds, so the same map can be cached and parsed
            val json = RemoteConfigParser.toJson(body) as JSONObject
            @Suppress("UNCHECKED_CAST")
            val normal = RemoteConfigParser.fromJson(json) as Map<String, Any?>
            val parsed = RemoteConfigParser.parse(normal, json.toString().length)
            val result = RemoteConfigValidator.validate(parsed, current?.version ?: 0L)
            if (!result.ok) {
                DevLog.log("REMOTE", "published config v${parsed.version} rejected: " + result.problems.joinToString("; "))
                AppVerificationReporter.mark("configValidated", "failed", result.problems.joinToString("; ").take(400))
                _state.value = "ok"
                return
            }
            RemoteConfigCache.save(ctx, normal)
            _config.value = parsed
            // release-day reminders follow the admin's list: set, replaced or cancelled here
            runCatching { UpcomingNotifier.sync(ctx, parsed) }
            _state.value = "ok"
            DevLog.log("REMOTE", "published config v${parsed.version} (${parsed.publishId}) accepted: ${parsed.homeRows.size} rows, ${parsed.heroItems.size} hero")
            AppVerificationReporter.mark("configValidated", "ok")
            AppVerificationReporter.setVersion(parsed.version, parsed.publishId)
        }.onFailure {
            DevLog.log("REMOTE", "could not read the configuration: ${it.javaClass.simpleName} ${it.message}")
            AppVerificationReporter.mark("configReceived", "failed", it.message)
            _state.value = if (_config.value != null) "offline" else "failed"
        }
    }
}
