package com.primebox.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.primebox.BuildConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * In-app updater: reads the newest GitHub release of the project repository,
 * downloads the APK and opens the system installer.
 */
object Updater {

    private const val TAG = "PrimeBoxUpdate"
    private val API = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    data class Info(
        val versionName: String,
        val versionCode: Int,
        val apkUrl: String,
        val notes: String
    )

    /** Live download state: percentage, bytes moved, total size and current speed. */
    data class Progress(
        val percent: Int,
        val downloaded: Long,
        val total: Long,
        val bytesPerSecond: Long
    )

    fun currentCode(): Int = BuildConfig.VERSION_CODE
    fun currentName(): String = BuildConfig.VERSION_NAME

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        DevLog.log("UPDATE", "checking the latest release")
        runCatching {
            val request = Request.Builder()
                .url(API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "PrimeBox/${BuildConfig.VERSION_NAME}")
                .build()
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.string().orEmpty()
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name")
            val notes = json.optString("body")
            val assets = json.optJSONArray("assets") ?: return@runCatching null
            var url: String? = null
            var codeFromName: Int? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", true)) continue
                url = asset.optString("browser_download_url")
                Regex("-c(\\d+)").find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { codeFromName = it }
                break
            }
            val apkUrl = url ?: return@runCatching null
            val code = codeFromName
                ?: Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(notes)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return@runCatching null
            val name = tag.removePrefix("v").substringBefore("-c")
            DevLog.log("UPDATE", "release $tag -> code=$code current=${currentCode()}")
            Info(name.ifBlank { code.toString() }, code, apkUrl, notes)
        }.onFailure { Log.w(TAG, "update check failed: ${it.message}") }.getOrNull()
    }

    /** Where a downloaded update lives until it is installed. */
    fun apkDir(context: Context): File = File(context.filesDir, "updates").apply { mkdirs() }

    /** The APK already on disk for [code], if the user downloaded it earlier. */
    fun existingApk(context: Context, code: Int): File? =
        File(apkDir(context), "PrimeBox-$code.apk").takeIf { it.exists() && it.length() > 0 }

    /** Any downloaded update still waiting to be installed. */
    fun pendingApk(context: Context): File? =
        apkDir(context).listFiles()?.filter { it.extension.equals("apk", true) && it.length() > 0 }
            ?.maxByOrNull { it.lastModified() }

    /** Keeps only [keep], so a device never accumulates old APKs. */
    fun cleanup(context: Context, keep: File?) {
        apkDir(context).listFiles()?.forEach { file ->
            if (keep == null || file.absolutePath != keep.absolutePath) file.delete()
        }
    }

    /** Removes every downloaded APK — called once the new version is running. */
    fun purgeAll(context: Context) = cleanup(context, null)

    private fun codeOf(file: File): Int =
        Regex("PrimeBox-(\\d+)").find(file.name)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    /** Drops every APK that is not newer than the running build, then offers a pending one. */
    fun restorePending(context: Context) {
        apkDir(context).listFiles()?.forEach { file ->
            if (codeOf(file) <= currentCode()) file.delete()
        }
        pendingApk(context)?.let { file ->
            val code = codeOf(file)
            if (code > currentCode()) {
                state = State.Ready(file)
                pendingInfo = Info(versionLabel(file), code, "", "")
            } else {
                file.delete()
            }
        }
    }

    /** The version the pending APK belongs to, so the sheet can name it. */
    var pendingInfo: Info? = null
        private set

    private fun versionLabel(file: File): String = codeOf(file).toString()

    // ---------------------------------------------------------------- live state

    sealed interface State {
        data object Idle : State
        data class Downloading(val progress: Progress) : State
        data class Ready(val file: File) : State
        data class Failed(val reason: String) : State
    }

    /** Observable so the sheet and the notification always agree. */
    var state: State by androidx.compose.runtime.mutableStateOf(State.Idle)
        private set

    private val updateScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    private const val CHANNEL_ID = "primebox_update"
    private const val UPDATE_NOTIFY_ID = 4310
    private const val NOTIF_ID = 4711

    private fun channel(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
        val manager = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(
                    CHANNEL_ID,
                    "App updates",
                    android.app.NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    /**
     * A notification for a new release: the app logo as the large icon, and tapping it
     * starts the APK download instead of just opening the app.
     */
    fun notifyUpdate(context: Context, info: Info) {
        runCatching {
            channel(context)
            val manager = context.getSystemService(android.app.NotificationManager::class.java) ?: return
            val logo = android.graphics.BitmapFactory.decodeResource(
                context.resources, com.primebox.R.mipmap.ic_launcher
            )
            val intent = android.content.Intent(context, UpdateReceiver::class.java).apply {
                action = UpdateReceiver.ACTION_DOWNLOAD
                putExtra("url", info.apkUrl)
                putExtra("code", info.versionCode)
            }
            val pending = android.app.PendingIntent.getBroadcast(
                context, 77, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val builder = android.app.Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.primebox.R.mipmap.ic_launcher)
                .setLargeIcon(logo)
                .setContentTitle("PrimeBox " + info.versionName + " is available")
                .setContentText("Tap to download the update")
                .setAutoCancel(true)
                .setContentIntent(pending)
            manager.notify(UPDATE_NOTIFY_ID, builder.build())
            DevLog.log("UPDATE", "posted update notification for " + info.versionName)
        }
    }

    private fun notify(context: Context, title: String, text: String, ongoing: Boolean) {
        runCatching {
            channel(context)
            val manager = context.getSystemService(android.app.NotificationManager::class.java) ?: return
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pending = android.app.PendingIntent.getActivity(
                context, 0, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val builder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                android.app.Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                android.app.Notification.Builder(context)
            }
            builder.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true)
                .setContentIntent(pending)
            manager.notify(NOTIF_ID, builder.build())
        }
    }

    fun clearNotification(context: Context) {
        runCatching {
            context.getSystemService(android.app.NotificationManager::class.java)?.cancel(NOTIF_ID)
        }
    }

    /**
     * Starts (or resumes) the update download in a scope that outlives the sheet,
     * so closing the popup never cancels it.
     */
    fun startDownload(context: Context, info: Info) {
        if (state is State.Downloading) return
        existingApk(context, info.versionCode)?.let {
            state = State.Ready(it)
            return
        }
        state = State.Downloading(Progress(0, 0, 0, 0))
        updateScope.launch {
            val file = download(context, info) { progress ->
                state = State.Downloading(progress)
                if (progress.percent % 10 == 0) {
                    notify(
                        context,
                        "Downloading PrimeBox ${info.versionName}",
                        "${progress.percent}%  •  ${progress.bytesPerSecond / 1024 / 1024} MB/s",
                        ongoing = true
                    )
                }
            }
            if (file != null) {
                state = State.Ready(file)
                notify(context, "PrimeBox ${info.versionName} ready", "Tap to install the update", ongoing = false)
            } else {
                state = State.Failed("Download failed — check your connection")
                clearNotification(context)
            }
        }
    }

    suspend fun download(
        context: Context,
        info: Info,
        onProgress: (Progress) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            // GitHub serves the APK from a redirect, and a split Range download across that
            // redirect produces a corrupt file: one stream, redirects followed, is reliable.
            val dir = apkDir(context)
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "PrimeBox-${info.versionCode}.apk")

            val request = Request.Builder()
                .url(info.apkUrl)
                .header("User-Agent", "PrimeBox")
                .header("Accept", "application/octet-stream")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = response.body ?: error("empty body")
                val total = body.contentLength()
                DevLog.log("UPDATE", "downloading ${total / 1024 / 1024} MB from ${info.apkUrl.takeLast(40)}")
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        val started = System.currentTimeMillis()
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            val elapsed = ((System.currentTimeMillis() - started).coerceAtLeast(1)) / 1000.0
                            val speed = (done / elapsed).toLong()
                            val pct = if (total > 0) ((done * 100) / total).toInt() else 0
                            onProgress(Progress(pct, done, total, speed))
                        }
                    }
                }
            }

            if (target.length() < 1024L) error("empty download")
            // an APK is a zip: it must start with PK
            val magic = target.inputStream().use { it.read().toString() + it.read().toString() }
            if (!magic.startsWith("8075")) error("not an apk (magic $magic)")
            DevLog.log("UPDATE", "downloaded ${target.length() / 1024 / 1024} MB to ${target.name}")
            target
        }.onFailure { DevLog.log("UPDATE", "download failed: ${it.message}") }.getOrNull()
    }
    /** Hands the downloaded APK to the system installer. */
    fun install(context: Context, file: File): Boolean = runCatching {
        DevLog.log("UPDATE", "opening installer for ${file.name} (${file.length() / 1024} KB)")

        // without this the installer opens and silently refuses to install
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            DevLog.log("UPDATE", "install permission missing: opening the system toggle")
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(android.net.Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return@runCatching false
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

}
