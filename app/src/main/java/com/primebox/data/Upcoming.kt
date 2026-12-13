package com.primebox.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/** Finds a release date inside free text: "2026-12-17", "17 Dec 2026", "Dec 17, 2026" and, for short labels, "Dec.17". */
object UpcomingDates {
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*"

    private val iso = Regex("""(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::\d{2}(?:\.\d+)?)?(Z)?)?""")
    private val dayMonthYear = Regex("""(\d{1,2})(?:st|nd|rd|th)?[ \-]+$MON\.?,?[ \-]+(\d{4})""", RegexOption.IGNORE_CASE)
    private val monthDayYear = Regex("""$MON\.?[ \-]*(\d{1,2})(?:st|nd|rd|th)?,?[ \-]+(\d{4})""", RegexOption.IGNORE_CASE)
    private val monthDay = Regex("""\b$MON\.?[ \-]*(\d{1,2})\b""", RegexOption.IGNORE_CASE)

    private fun dayStart(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, 0, 0, 0) }.timeInMillis

    private fun monthNo(name: String): Int = months.indexOf(name.take(3).lowercase(Locale.US)) + 1

    /** [allowBare] accepts "Dec.17" with no year; only for short labels, never for a long plot. */
    fun parse(text: String?, allowBare: Boolean = false): Long? {
        if (text.isNullOrBlank()) return null
        iso.find(text)?.let { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            if (y in 2000..2100 && mo in 1..12 && d in 1..31) {
                val hh = m.groupValues[4].toIntOrNull() ?: 0
                val mm = m.groupValues[5].toIntOrNull() ?: 0
                // a bare midnight is a date, not a time: it counts down to the start of that day here
                if (hh == 0 && mm == 0) return dayStart(y, mo, d)
                val cal = Calendar.getInstance(
                    if (m.groupValues[6] == "Z") TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
                )
                cal.clear(); cal.set(y, mo - 1, d, hh, mm, 0)
                return cal.timeInMillis
            }
        }
        dayMonthYear.find(text)?.let { m ->
            val y = m.groupValues[3].toInt()
            if (y in 2000..2100) return dayStart(y, monthNo(m.groupValues[2]), m.groupValues[1].toInt())
        }
        monthDayYear.find(text)?.let { m ->
            val y = m.groupValues[3].toInt()
            if (y in 2000..2100) return dayStart(y, monthNo(m.groupValues[1]), m.groupValues[2].toInt())
        }
        if (allowBare) monthDay.find(text)?.let { m ->
            val mo = monthNo(m.groupValues[1])
            val d = m.groupValues[2].toInt()
            if (mo in 1..12 && d in 1..31) {
                val now = Calendar.getInstance()
                var y = now.get(Calendar.YEAR)
                var t = dayStart(y, mo, d)
                // no year given: the next time that day comes round
                if (t < now.timeInMillis - 24 * 3600_000L) { y += 1; t = dayStart(y, mo, d) }
                return t
            }
        }
        return null
    }
}

/**
 * The "Upcoming" shelf: which titles are coming, the day each one opens, and the reminder the user can set.
 *
 * The date is the extension's own: its title/tags/plot, the first episode's air date, or its load result.
 * Only when the extension gives no date at all does the meta API fill the day in.
 */
object Upcoming {

    data class Entry(val card: Card, val releaseMillis: Long?)

    private val dates = ConcurrentHashMap<String, Long>()
    private val resolved = ConcurrentHashMap.newKeySet<String>()
    private lateinit var prefs: android.content.SharedPreferences

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("upcoming", Context.MODE_PRIVATE)
        runCatching {
            val o = JSONObject(prefs.getString("dates", "{}") ?: "{}")
            o.keys().forEach { dates[it] = o.getLong(it) }
        }
        // alarms do not survive an app update or a reboot, so every reminder is set again on start
        runCatching { notifyList().forEach { schedule(context, it) } }
    }

    private fun saveDates() {
        if (!::prefs.isInitialized) return
        prefs.edit().putString("dates", JSONObject(dates.toMap()).toString()).apply()
    }

    fun isUpcomingRow(name: String): Boolean {
        val n = name.lowercase(Locale.US)
        return n.contains("upcoming") || n.contains("coming soon") || n.contains("comingsoon") || n.contains("releasing soon")
    }

    fun releaseOf(url: String): Long? = dates[url]

    /** Every url the extension listed on its upcoming shelf this session (also those whose day is unknown). */
    private val shelfUrls = ConcurrentHashMap.newKeySet<String>()

    /** True while a title has not opened yet: its day is still ahead, or it sits on the shelf with no day known. */
    fun isUpcomingTitle(url: String): Boolean {
        val millis = dates[url]
        return if (millis != null) System.currentTimeMillis() < millis else url in shelfUrls
    }

    fun remember(url: String, millis: Long) {
        if (dates.put(url, millis) != millis) saveDates()
    }

    /** True once the day has passed, with a day's grace so a title is not dropped at midnight. */
    fun isOut(millis: Long?): Boolean = millis != null && System.currentTimeMillis() > millis + 24 * 3600_000L

    private suspend fun dateFor(api: MainAPI?, card: Card): Long? {
        dates[card.url]?.let { return it }
        var source = "none"
        var found: Long? = UpcomingDates.parse(card.name, allowBare = true)?.also { source = "title" }
        if (found == null && api != null) {
            val r = runCatching { withTimeout(12_000) { api.load(card.url) } }.getOrNull()
            if (r != null) {
                val ep = (r as? TvSeriesLoadResponse)?.episodes?.mapNotNull { it.date }?.filter { it > 0 }?.minOrNull()
                if (ep != null) { found = ep; source = "episode" }
                if (found == null) {
                    for (tag in r.tags.orEmpty()) {
                        found = UpcomingDates.parse(tag, allowBare = tag.length < 40)
                        if (found != null) { source = "tag"; break }
                    }
                }
                if (found == null) { found = UpcomingDates.parse(r.plot); if (found != null) source = "plot" }
            }
        }
        if (found == null) {
            val iso = runCatching { Meta.releaseDate(card.name) }.getOrNull()
            found = UpcomingDates.parse(iso)
            if (found != null) source = "api"
        }
        DevLog.log("UPCOMING", "\"${card.name}\" date from $source -> ${found ?: "unknown"}")
        if (found != null) remember(card.url, found)
        return found
    }

    /** Dates for the extension's upcoming cards, nearest first; cards with no known date go last. */
    suspend fun resolve(api: MainAPI?, cards: List<Card>): List<Entry> = coroutineScope {
        val gate = Semaphore(4)
        cards.forEach { shelfUrls.add(it.url) }
        val entries = cards.distinctBy { it.url }.take(24).map { card ->
            async(Dispatchers.IO) { gate.withPermit { Entry(card, dateFor(api, card)) } }
        }.awaitAll()
        entries.filterNot { isOut(it.releaseMillis) }
            .sortedWith(compareBy<Entry> { it.releaseMillis == null }.thenBy { it.releaseMillis ?: 0L })
    }


    /**
     * The upcoming shelf of EVERY loaded extension: the saved home page of each one when there is one, otherwise
     * its first few home sections are asked for the shelf. Returns each extension with its upcoming titles.
     */
    suspend fun collectAll(context: Context): List<Pair<MainAPI, List<Card>>> = coroutineScope {
        val gate = Semaphore(3)
        com.primebox.ext.ExtensionManager.providers().map { api ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val cached = HomeCache.load(context, api.name)?.rows.orEmpty()
                        .filter { isUpcomingRow(it.name) }.flatMap { it.items }
                    if (cached.isNotEmpty()) return@withPermit api to cached
                    val found = ArrayList<Card>()
                    val pages = api.mainPage.ifEmpty { listOf(com.lagradost.cloudstream3.MainPageData("", "", false)) }
                    for (page in pages.take(6)) {
                        val response = runCatching {
                            withTimeout(12_000) {
                                api.getMainPage(1, com.lagradost.cloudstream3.MainPageRequest(page.name, page.data, page.horizontalImages))
                            }
                        }.getOrNull() ?: continue
                        response.items.filter { isUpcomingRow(it.name) }.forEach { list ->
                            list.list.forEach { found.add(Card.from(it)) }
                        }
                    }
                    api to found.distinctBy { it.url }
                }
            }
        }.awaitAll().filter { it.second.isNotEmpty() }
    }

    // ---------------------------------------------------------------- reminders ("Notify")

    data class Reminder(val url: String, val title: String, val poster: String?, val millis: Long)

    private fun notifyList(): List<Reminder> {
        if (!::prefs.isInitialized) return emptyList()
        val arr = runCatching { JSONArray(prefs.getString("notify", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Reminder(o.optString("url"), o.optString("title"), o.optString("poster").ifBlank { null }, o.optLong("millis"))
        }
    }

    private fun saveNotify(list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("url", it.url).put("title", it.title).put("poster", it.poster ?: "").put("millis", it.millis))
        }
        prefs.edit().putString("notify", arr.toString()).apply()
    }

    fun isNotifying(url: String): Boolean = ::prefs.isInitialized && notifyList().any { it.url == url }

    /** The reminder fires at the release time, or at 9 in the morning when only the day is known. */
    private fun fireAt(millis: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val midnight = cal.get(Calendar.HOUR_OF_DAY) == 0 && cal.get(Calendar.MINUTE) == 0
        return if (midnight) millis + 9 * 3600_000L else millis
    }

    private fun intentFor(context: Context, r: Reminder): PendingIntent {
        val i = Intent(context, UpcomingAlarmReceiver::class.java)
            .putExtra("title", r.title).putExtra("url", r.url).putExtra("poster", r.poster ?: "")
        return PendingIntent.getBroadcast(
            context, r.url.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(context: Context, r: Reminder) {
        val at = fireAt(r.millis)
        if (at <= System.currentTimeMillis()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intentFor(context, r))
    }

    /** Switches the reminder for a title on or off. Returns true when it is now on. */
    fun toggleNotify(context: Context, url: String, title: String, poster: String?, millis: Long?): Boolean {
        init(context)
        val list = notifyList()
        val existing = list.firstOrNull { it.url == url }
        if (existing != null) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(intentFor(context, existing))
            saveNotify(list.filterNot { it.url == url })
            return false
        }
        // without a date the reminder is kept, and set once the date becomes known
        val r = Reminder(url, title, poster, millis ?: 0L)
        PosterStore.ensure(context, poster) // saved now, so the notification has its thumbnail even offline
        saveNotify(list + r)
        if (millis != null) schedule(context, r)
        return true
    }
}

/** Posts "<title> is out now" (with its thumbnail) when a reminder's day arrives. */
class UpcomingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: return
        val poster = intent.getStringExtra("poster")?.takeIf { it.isNotBlank() }
        val pending = goAsync()
        Thread {
            try {
                post(context.applicationContext, title, poster)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun thumbnail(context: Context, poster: String?): android.graphics.Bitmap? {
        if (poster == null) return null
        PosterStore.bitmap(context, poster, 512)?.let { return it }
        // not saved yet: fetch it right now (a receiver may run for a few seconds)
        return runCatching {
            val c = java.net.URL(poster).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 6000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
            c.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private fun post(context: Context, title: String, poster: String?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("upcoming", "Upcoming releases", NotificationManager.IMPORTANCE_HIGH))
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        val tap = PendingIntent.getActivity(
            context, title.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(context, "upcoming")
            .setSmallIcon(com.primebox.R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText("It is out now. Open PrimeBox to watch.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(tap)
            .setAutoCancel(true)
        thumbnail(context, poster)?.let { bmp ->
            b.setLargeIcon(bmp)
            b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(bmp).bigLargeIcon(null as android.graphics.Bitmap?))
        }
        runCatching { nm.notify(title.hashCode(), b.build()) }
    }
}
