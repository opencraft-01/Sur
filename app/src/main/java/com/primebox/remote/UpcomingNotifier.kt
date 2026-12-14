package com.primebox.remote

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.primebox.data.DevLog
import com.primebox.data.Upcoming
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Release-day reminders for the Upcoming shelf.
 *
 * One WorkManager job per title, named upcoming_<contentId>, fired at 10:00 local time on the
 * release day. A changed date replaces the old job, and removing or disabling a title cancels it.
 * Nothing is scheduled for a date in the past, and the same title never fires twice.
 */
object UpcomingNotifier {

    private const val CHANNEL = "primebox_upcoming"
    private const val PREFS = "upcoming_notify"
    private const val FIRED = "fired"

    /** Local 10:00 on the release day of [releaseMillis]. */
    fun fireTime(releaseMillis: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getDefault())
        cal.timeInMillis = releaseMillis
        cal.set(Calendar.HOUR_OF_DAY, 10)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * Brings the scheduled jobs in line with the admin's list: schedules what should fire,
     * cancels what was removed, disabled or has no date.
     */
    fun sync(context: Context, cfg: RemoteConfig?) {
        val upcoming = cfg?.upcoming ?: return
        if (!upcoming.enabled) {
            cancelAll(context)
            return
        }
        if (upcoming.sourceMode != "ADMIN") return

        val wanted = HashMap<String, Long>()   // contentId -> fire time
        for (item in upcoming.selected) {
            if (!item.enabled || !item.notify) continue
            val date = UpcomingRemoteController.parseDate(item.releaseDate) ?: continue
            val at = fireTime(date)
            if (at <= System.currentTimeMillis()) continue      // never schedule the past
            if (alreadyFired(context, item.contentId, date)) continue
            wanted[item.contentId] = at
        }

        val wm = WorkManager.getInstance(context)
        val keep = wanted.keys.map { workName(it) }.toSet()
        // cancel jobs for titles that are gone, disabled or no longer notifying
        runCatching {
            wm.getWorkInfosByTag(WORK_TAG).get()
                .filter { it.id.toString() !in keep }
                .forEach { wm.cancelWorkById(it.id) }
        }

        wanted.forEach { (contentId, at) ->
            val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
            val request = OneTimeWorkRequestBuilder<UpcomingWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .addTag(WORK_TAG)
                .setInputData(
                    workDataOf(
                        "contentId" to contentId,
                        "date" to at,
                        "title" to (upcoming.selected.firstOrNull { it.contentId == contentId }?.url ?: contentId)
                    )
                )
                .build()
            wm.enqueueUniqueWork(workName(contentId), ExistingWorkPolicy.REPLACE, request)
            DevLog.log("UPCOMING", "reminder set for $contentId at $at")
        }
    }

    private const val WORK_TAG = "upcoming_reminder"
    private fun workName(contentId: String) = "upcoming_$contentId"

    fun cancelAll(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelAllWorkByTag(WORK_TAG) }
    }

    // ---- once-only bookkeeping ----

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun alreadyFired(context: Context, contentId: String, date: Long): Boolean =
        prefs(context).getStringSet(FIRED, emptySet())?.contains("$contentId@$date") == true

    fun markFired(context: Context, contentId: String, date: Long) {
        val set = prefs(context).getStringSet(FIRED, emptySet())?.toMutableSet() ?: mutableSetOf()
        set += "$contentId@$date"
        prefs(context).edit().putStringSet(FIRED, set).apply()
    }

    // ---- notification ----

    fun notifyNow(context: Context, title: String, contentId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            DevLog.log("UPCOMING", "no notification permission, skipping $title")
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Release reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(context, Class.forName("com.primebox.MainActivity")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("primebox_deeplink", "primebox://video?id=" + android.net.Uri.encode(contentId))
        }
        val tap = PendingIntent.getActivity(
            context, contentId.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(context, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }
        manager.notify(
            contentId.hashCode(),
            builder.setSmallIcon(com.primebox.R.mipmap.ic_launcher)
                .setContentTitle("$title is out today")
                .setContentText("Now available in PrimeBox")
                .setAutoCancel(true)
                .setContentIntent(tap)
                .build()
        )
        DevLog.log("UPCOMING", "notified $title")
    }
}

/** Fires the reminder for one title, once. */
class UpcomingWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val contentId = inputData.getString("contentId") ?: return Result.success()
        val date = inputData.getLong("date", 0L)
        val title = inputData.getString("title") ?: contentId

        if (UpcomingNotifier.alreadyFired(applicationContext, contentId, date)) return Result.success()
        UpcomingNotifier.notifyNow(applicationContext, title, contentId)
        UpcomingNotifier.markFired(applicationContext, contentId, date)
        return Result.success()
    }
}
