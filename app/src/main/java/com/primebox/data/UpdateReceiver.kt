package com.primebox.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Tapping the update notification lands here: the APK download starts immediately and,
 * once it finishes, the system installer is opened.
 */
class UpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DOWNLOAD) return
        val url = intent.getStringExtra("url") ?: return
        val code = intent.getIntExtra("code", 0)
        DevLog.log("UPDATE", "notification tapped, downloading $code")

        val pending = goAsync()
        Thread {
            try {
                val info = Updater.Info(
                    versionName = code.toString(),
                    versionCode = code,
                    apkUrl = url,
                    notes = ""
                )
                val file = kotlinx.coroutines.runBlocking {
                    Updater.download(context, info) { progress ->
                        DevLog.log("UPDATE", "download ${progress.percent}%")
                    }
                }
                if (file != null) {
                    DevLog.log("UPDATE", "downloaded ${file.name}, opening installer")
                    Updater.install(context, file)
                } else {
                    DevLog.log("UPDATE", "download failed")
                }
            } catch (t: Throwable) {
                DevLog.log("UPDATE", "download error: ${t.message}")
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_DOWNLOAD = "com.primebox.UPDATE_DOWNLOAD"
    }
}
