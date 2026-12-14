package com.primebox.remote

import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.lagradost.cloudstream3.MainAPI
import com.primebox.BuildConfig
import com.primebox.data.DevLog
import com.primebox.data.HomeCache
import com.primebox.data.Upcoming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Stable ids so the Admin panel can tell rows apart even when two extensions use the same title. */
object RemoteIds {
    fun rowId(name: String): String = "row_" + sha1(name.trim().lowercase().replace(Regex("\\s+"), " ")).take(12)
    fun contentId(url: String): String = "c_" + sha1(url).take(14)
    fun sha1(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * What the app tells the Admin panel: which rows and upcoming titles it really found (inventory), and which steps
 * of the remote configuration really happened on this phone. Nothing is reported as done before it is done.
 */
object AppVerificationReporter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private val status = ConcurrentHashMap<String, String>()
    private var error: String? = null
    private var version = 0L
    private var publishId: String? = null
    private var flushJob: Job? = null
    private var homeRows = 0
    private var upcomingCount = 0
    private var lastSuccess = 0L

    fun init(context: Context) { appContext = context.applicationContext }

    val installationId: String
        get() {
            val sp = appContext?.getSharedPreferences("remote_report", Context.MODE_PRIVATE) ?: return "unknown"
            return sp.getString("installationId", null) ?: UUID.randomUUID().toString().also { sp.edit().putString("installationId", it).apply() }
        }

    /** value: ok, failed, pending, unsupported or not_tested */
    fun mark(key: String, value: String, message: String? = null) {
        status[key] = value
        if (value == "failed") error = message ?: error
        if (value == "ok") lastSuccess = System.currentTimeMillis()
        flushLater()
    }

    fun setVersion(v: Long, id: String?) { version = v; publishId = id; flushLater() }

    private fun flushLater() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(2500)
            flush()
        }
    }

    private suspend fun flush() {
        val ctx = appContext ?: return
        if (runCatching { com.google.firebase.FirebaseApp.getApps(ctx).isEmpty() }.getOrDefault(true)) return
        val data = hashMapOf<String, Any?>(
            "installationId" to installationId,
            "appVersion" to BuildConfig.VERSION_NAME,
            "lastSeen" to FieldValue.serverTimestamp(),
            "lastSyncedVersion" to version,
            "lastSyncedPublishId" to publishId,
            "syncStatus" to (status["configReceived"] ?: "pending"),
            "configurationValidationStatus" to (status["configValidated"] ?: "pending"),
            "homeRowsDiscovered" to homeRows,
            "upcomingDiscovered" to upcomingCount,
            "lastSuccessfulSync" to lastSuccess,
            "errorMessage" to (error ?: ""),
            "steps" to mapOf(
                "configReceived" to (status["configReceived"] ?: "pending"),
                "configValidated" to (status["configValidated"] ?: "pending"),
                "homeDataLoaded" to (status["homeDataLoaded"] ?: "not_tested"),
                "upcomingDataLoaded" to (status["upcomingDataLoaded"] ?: "not_tested"),
                "displayPrepared" to (status["displayPrepared"] ?: "not_tested"),
                "heroSearch" to (status["heroSearch"] ?: "not_tested")
            )
        )
        runCatching {
            FirebaseFirestore.getInstance().collection("deviceReports").document(installationId)
                .set(data, SetOptions.merge()).awaitResult()
        }.onFailure { DevLog.log("REMOTE", "report not sent: ${it.message}") }
    }

    // ---------------------------------------------------------------- inventory
    private val inventoryPrefs get() = appContext?.getSharedPreferences("remote_inventory", Context.MODE_PRIVATE)

    /** Every row the extensions really returned, plus the extensions themselves. Sent when something changed. */
    fun reportHomeInventory(rows: List<HomeCache.Row>, providers: List<MainAPI>) {
        val ctx = appContext ?: return
        scope.launch {
            val now = System.currentTimeMillis()
            val current = rows.filterNot { Upcoming.isUpcomingRow(it.name) }.mapIndexed { index, row ->
                val apis = row.items.mapNotNull { it.api }.distinct()
                mapOf(
                    "rowId" to RemoteIds.rowId(row.name), "name" to row.name,
                    "extensions" to apis, "itemCount" to row.items.size,
                    "layout" to if (row.horizontal) "landscape" else "poster", "order" to index,
                    "available" to true, "lastDiscovery" to now,
                    "operations" to listOf("enable", "title", "order", "maxItems", "preferredExtension")
                )
            }
            // rows seen before but not now stay in the list as unavailable
            val previous = runCatching {
                val arr = org.json.JSONArray(inventoryPrefs?.getString("rows", "[]") ?: "[]")
                (0 until arr.length()).map { arr.getJSONObject(it) }
            }.getOrDefault(emptyList())
            val seen = current.map { it["rowId"] as String }.toSet()
            val gone = previous.filter { it.optString("rowId") !in seen }.take(60).map { o ->
                mapOf(
                    "rowId" to o.optString("rowId"), "name" to o.optString("name"), "extensions" to emptyList<String>(),
                    "itemCount" to 0, "layout" to o.optString("layout", "poster"), "order" to 999,
                    "available" to false, "lastDiscovery" to o.optLong("lastDiscovery"),
                    "operations" to emptyList<String>()
                )
            }
            val all = (current + gone).take(160)
            val signature = RemoteIds.sha1(all.joinToString("|") { "${it["rowId"]}:${it["itemCount"]}:${it["available"]}" })
            val lastSig = inventoryPrefs?.getString("sig", "")
            val lastAt = inventoryPrefs?.getLong("at", 0L) ?: 0L
            homeRows = current.size
            mark("homeDataLoaded", "ok")
            if (signature == lastSig && now - lastAt < 6 * 3600_000L) return@launch
            val extensions = providers.map { api ->
                mapOf(
                    "extensionId" to api.name, "name" to api.name, "enabled" to true,
                    "homePage" to api.mainPage.isNotEmpty(),
                    // search is only "available" in the sense that the provider implements it; it is not tested here
                    "search" to "not_tested",
                    "upcoming" to rows.any { r -> Upcoming.isUpcomingRow(r.name) && r.items.any { it.api == api.name } }
                )
            }
            if (runCatching { com.google.firebase.FirebaseApp.getApps(ctx).isEmpty() }.getOrDefault(true)) return@launch
            val ok = runCatching {
                FirebaseFirestore.getInstance().collection("appInventory").document(installationId)
                    .set(
                        hashMapOf(
                            "installationId" to installationId, "appVersion" to BuildConfig.VERSION_NAME,
                            "rows" to all, "extensions" to extensions, "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    ).awaitResult()
            }.onFailure { DevLog.log("REMOTE", "inventory not sent: ${it.message}") }.isSuccess
            if (ok) {
                val json = org.json.JSONArray()
                all.forEach { r -> json.put(JSONObject(r.mapValues { (_, v) -> if (v is List<*>) org.json.JSONArray(v) else v })) }
                inventoryPrefs?.edit()?.putString("rows", json.toString())?.putString("sig", signature)?.putLong("at", now)?.apply()
            }
        }
    }

    /** The upcoming titles the app found (before the admin's choices are applied), so the panel can offer them. */
    fun reportUpcoming(entries: List<Upcoming.Entry>, metaCount: Int) {
        val ctx = appContext ?: return
        upcomingCount = entries.size + metaCount
        mark("upcomingDataLoaded", if (upcomingCount > 0) "ok" else "pending")
        scope.launch {
            val list = entries.take(80).map { e ->
                mapOf(
                    "contentId" to RemoteIds.contentId(e.card.url), "url" to e.card.url, "title" to e.card.name,
                    "extensionId" to (e.card.api ?: ""), "poster" to (e.card.poster ?: ""), "type" to (e.card.type ?: ""),
                    "releaseMillis" to e.releaseMillis, // null = the extension gave no date; nothing is guessed
                    "source" to "extension"
                )
            }
            val sig = RemoteIds.sha1(list.joinToString("|") { "${it["url"]}:${it["releaseMillis"]}" })
            if (sig == inventoryPrefs?.getString("upSig", "")) return@launch
            if (runCatching { com.google.firebase.FirebaseApp.getApps(ctx).isEmpty() }.getOrDefault(true)) return@launch
            val ok = runCatching {
                FirebaseFirestore.getInstance().collection("appInventory").document(installationId)
                    .set(
                        hashMapOf(
                            "upcoming" to hashMapOf(
                                "rowPresent" to list.isNotEmpty(), "items" to list, "metaFallbackCount" to metaCount,
                                "updatedAt" to System.currentTimeMillis()
                            )
                        ),
                        SetOptions.merge()
                    ).awaitResult()
            }.isSuccess
            if (ok) inventoryPrefs?.edit()?.putString("upSig", sig)?.apply()
        }
    }
}
