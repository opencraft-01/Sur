package com.primebox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.primebox.data.Downloader

/**
 * Keeps media downloads running while the app is in the background and mirrors their
 * progress into a notification: percentage, progress bar, speed and size.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(ID, build())
        return START_STICKY
    }

    private fun build(): Notification {
        val running = Downloader.all().filter { it.state == Downloader.State.RUNNING }
        val item = running.firstOrNull()
        val percent = item?.progress ?: 0
        val speedMb = ((item?.speed ?: 0L) / 1024 / 1024).coerceAtLeast(0)
        val doneMb = ((item?.bytes ?: 0L) / 1024 / 1024)
        val totalMb = ((item?.totalBytes ?: 0L) / 1024 / 1024)

        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(item?.title ?: "PrimeBox download")
            .setContentText(
                if (item == null) "Preparing…"
                else "$percent%  •  $speedMb MB/s  •  $doneMb / $totalMb MB"
            )
            .setProgress(100, percent, item == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        private const val CHANNEL = "primebox_downloads"
        private const val ID = 4201

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context, Intent(context, DownloadService::class.java)
                )
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, DownloadService::class.java)) }
        }
    }
}
