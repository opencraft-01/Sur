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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps media downloads running while the app is in the background and mirrors their
 * progress into a notification: percentage, progress bar, speed and size.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main
    )
    private var watching = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(ID, build())
        if (!watching) {
            watching = true
            // keep the notification's bar, speed and size live, and let go once nothing is downloading
            scope.launch {
                var idleTicks = 0
                while (true) {
                    kotlinx.coroutines.delay(800)
                    val running = Downloader.all().any {
                        it.state == Downloader.State.RUNNING || it.state == Downloader.State.QUEUED
                    }
                    if (running) {
                        idleTicks = 0
                        runCatching {
                            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID, build())
                        }
                    } else if (++idleTicks >= 2) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        break
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(): Notification {
        val running = Downloader.all().filter { it.state == Downloader.State.RUNNING }
        val item = running.firstOrNull()
        val percent = item?.progress ?: 0
        val speedMb = ((item?.speed ?: 0L) / 1024 / 1024).coerceAtLeast(0)
        val doneMb = ((item?.bytes ?: 0L) / 1024 / 1024)
        val totalMb = ((item?.totalBytes ?: 0L) / 1024 / 1024)

        // the thumbnail of what is downloading; it is fetched on the first pass and shows from the next refresh
        val art = com.primebox.data.PosterStore.bitmap(this, item?.poster)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .apply { if (art != null) setLargeIcon(art) }
            .setContentTitle(item?.title ?: "PrimeBox download")
            .setContentText(
                if (item == null) "Preparing…"
                else "$percent%  •  $speedMb MB/s  •  $doneMb / $totalMb MB"
            )
            .setProgress(100, percent, item == null)
            .setContentIntent(openDownloadsIntent(this))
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
        private const val DONE_CHANNEL = "primebox_downloads_done"
        private const val ID = 4201
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"

        /** Tapping a download notification brings the app up on the Downloads page. */
        fun openDownloadsIntent(context: Context): android.app.PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_DOWNLOADS, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return android.app.PendingIntent.getActivity(
                context, 4202, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** A heads-up notification when a download finishes or fails. */
        fun notifyFinished(context: Context, title: String, ok: Boolean, poster: String? = null) {
            if (!com.primebox.data.Store.downloadNotifications) return
            runCatching {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    manager.createNotificationChannel(
                        NotificationChannel(DONE_CHANNEL, "Download results", NotificationManager.IMPORTANCE_DEFAULT)
                    )
                }
                val art = com.primebox.data.PosterStore.bitmap(context, poster)
                val n = NotificationCompat.Builder(context, DONE_CHANNEL)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .apply {
                        if (art != null) {
                            setLargeIcon(art)
                            setStyle(NotificationCompat.BigPictureStyle().bigPicture(art).bigLargeIcon(null as android.graphics.Bitmap?))
                        }
                    }
                    .setContentTitle(if (ok) "Download complete" else "Download failed")
                    .setContentText(title)
                    .setContentIntent(openDownloadsIntent(context))
                    .setAutoCancel(true)
                    .build()
                manager.notify(5000 + (title.hashCode() and 0xFFF), n)
            }
        }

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
