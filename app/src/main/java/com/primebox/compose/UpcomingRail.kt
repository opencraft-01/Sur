package com.primebox.compose

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagradost.cloudstream3.MainAPI
import com.primebox.data.Card
import com.primebox.data.HomeCache
import com.primebox.data.Meta
import com.primebox.data.Upcoming
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun dateLabel(millis: Long?): String =
    if (millis == null) "Soon" else SimpleDateFormat("MMM.d", Locale.US).format(Date(millis))

/**
 * "Upcoming" under the hero: the extension's own upcoming shelf, each title under the day it opens, with a
 * Notify button. Tapping a poster opens its Detail page. When the extension has no such shelf, the meta API's
 * release calendar fills the same rail instead.
 */
@Composable
fun UpcomingSection(
    rows: List<HomeCache.Row>,
    api: MainAPI?,
    onOpenDetail: (Card, String) -> Unit
) {
    // the admin's settings (published through Firebase); without any, the section behaves as it always did
    val remote by com.primebox.remote.RemoteConfigSyncManager.config.collectAsStateWithLifecycle()
    val plan = remember(remote) { com.primebox.remote.UpcomingRemoteController.plan(remote) }
    val source = remember(rows) {
        rows.filter { Upcoming.isUpcomingRow(it.name) }.flatMap { it.items }.distinctBy { it.url }
    }
    var entries by remember { mutableStateOf<List<Upcoming.Entry>>(emptyList()) }
    var fallback by remember { mutableStateOf<List<Meta.Upcoming>>(emptyList()) }
    var sheet by remember { mutableStateOf<Meta.Upcoming?>(null) }

    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(source) {
        // 1) this extension's shelf at once, 2) then the shelves of every other loaded extension, merged by day
        if (source.isNotEmpty()) {
            entries = source.take(24).map { Upcoming.Entry(it, Upcoming.releaseOf(it.url)) }
            entries = runCatching { Upcoming.resolve(api, source) }.getOrDefault(entries)
        }
        val others = runCatching { Upcoming.collectAll(appContext) }.getOrDefault(emptyList())
            .filter { (other, _) -> other.name != api?.name }
        var merged = entries
        for ((other, cards) in others) {
            val more = runCatching { Upcoming.resolve(other, cards) }.getOrDefault(emptyList())
            merged = (merged + more).distinctBy { it.card.url }
                .sortedWith(compareBy<Upcoming.Entry> { it.releaseMillis == null }.thenBy { it.releaseMillis ?: 0L })
            entries = merged
        }
        // the release calendar: with no remote settings only when the extensions gave nothing (as before)
        if ((remote == null && entries.isEmpty()) || plan.useMeta) {
            fallback = runCatching { Meta.upcoming() }.getOrDefault(emptyList())
        }
    }
    // what the app found is reported as it is; the admin's choices only change what is shown
    LaunchedEffect(entries, fallback) {
        if (entries.isNotEmpty() || fallback.isNotEmpty()) com.primebox.remote.AppVerificationReporter.reportUpcoming(entries, fallback.size)
    }
    val shownEntries = remember(entries, remote) { com.primebox.remote.UpcomingRemoteController.apply(entries, remote) }
    val shownFallback = remember(fallback, entries, remote, plan) {
        val cfg = remote?.upcoming
        val base = if (remote == null) (if (entries.isEmpty()) fallback else emptyList()) else if (plan.useMeta) fallback else emptyList()
        var list = base.filter { m -> shownEntries.none { it.card.name.equals(m.title, true) } }
        if (cfg?.hideUnknownDate == true) list = list.filter { com.primebox.data.UpcomingDates.parse(it.released) != null }
        cfg?.maxItems?.let { max -> list = list.take((max - shownEntries.size).coerceAtLeast(0)) }
        list
    }
    if (!plan.show) return
    if (shownEntries.isEmpty() && shownFallback.isEmpty() && !plan.showWhenEmpty) return

    Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(width = 5.dp, height = 24.dp).clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(10.dp))
            Text(plan.title ?: "Upcoming", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (shownEntries.isNotEmpty()) {
                items(shownEntries, key = { it.card.url }) { e ->
                    UpcomingCard(
                        label = dateLabel(e.releaseMillis),
                        poster = e.card.poster,
                        title = e.card.name,
                        url = e.card.url,
                        millis = e.releaseMillis,
                        onOpen = { onOpenDetail(e.card, "upcoming|" + e.card.url) }
                    )
                }
            }
            if (shownEntries.isEmpty() && shownFallback.isEmpty()) {
                item { Text("Nothing upcoming yet", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp)) }
            }
            if (shownFallback.isNotEmpty()) {
                items(shownFallback, key = { it.imdbId }) { u ->
                    val millis = com.primebox.data.UpcomingDates.parse(u.released)
                    UpcomingCard(
                        label = dateLabel(millis),
                        poster = u.poster,
                        title = u.title,
                        url = "imdb:" + u.imdbId,
                        millis = millis,
                        onOpen = { sheet = u }
                    )
                }
            }
        }
    }
    sheet?.let { ApiUpcomingSheet(it) { sheet = null } }
}

@Composable
private fun UpcomingCard(
    label: String,
    poster: String?,
    title: String,
    url: String,
    millis: Long?,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    var on by remember(url) { mutableStateOf(Upcoming.isNotifying(url)) }
    Column(Modifier.width(126.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Spacer(Modifier.height(8.dp))
        PosterArt(
            poster = poster,
            title = title,
            modifier = Modifier.size(width = 126.dp, height = 178.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpen() }
        )
        Spacer(Modifier.height(8.dp))
        Text(
            title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { onOpen() }
        )
        Spacer(Modifier.height(8.dp))
        NotifyPill(on = on) {
            on = Upcoming.toggleNotify(context, url, title, poster, millis)
        }
    }
}

/** Outlined "Notify" pill; filled once the reminder is set. */
@Composable
fun NotifyPill(on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        border = if (on) null else BorderStroke(1.5.dp, primary),
        modifier = modifier.height(38.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                if (on) Icons.Filled.Check else Icons.Filled.Notifications,
                contentDescription = null, tint = primary, modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (on) "Notified" else "Notify",
                color = primary, fontSize = 15.sp, fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Live countdown to [target]: days, hours, minutes and seconds, ticking every second.
 * Shows "Out now" once the time has come.
 */
@Composable
fun CountdownTimer(target: Long, modifier: Modifier = Modifier) {
    var now by remember(target) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(target) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= target) break
            delay(1000L - (now % 1000L))
        }
    }
    val left = (target - now).coerceAtLeast(0L) / 1000L
    if (left == 0L) {
        Text("Out now", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = modifier)
        return
    }
    val d = left / 86_400
    val h = left % 86_400 / 3600
    val m = left % 3600 / 60
    val s = left % 60
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TimerCell(d.toString().padStart(2, '0'), "Days")
        TimerCell(h.toString().padStart(2, '0'), "Hours")
        TimerCell(m.toString().padStart(2, '0'), "Min")
        TimerCell(s.toString().padStart(2, '0'), "Sec")
    }
}

@Composable
private fun TimerCell(value: String, label: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(Modifier.width(64.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                value, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center
            )
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
        }
    }
}

/** Release-calendar title the extension does not carry: its details come from the meta API; there is nothing to play yet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiUpcomingSheet(item: Meta.Upcoming, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val d = item.detail
    val millis = com.primebox.data.UpcomingDates.parse(item.released)
    var on by remember(item.imdbId) { mutableStateOf(Upcoming.isNotifying("imdb:" + item.imdbId)) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PosterArt(
                    poster = item.poster, title = item.title,
                    modifier = Modifier.size(width = 110.dp, height = 160.dp).clip(RoundedCornerShape(14.dp))
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        listOf(
                            SimpleDateFormat("EEE, d MMM yyyy", Locale.US).format(Date(millis ?: System.currentTimeMillis())),
                            d.runtime, d.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }
                        ).filter { !it.isNullOrBlank() }.joinToString("  •  "),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (d.genres.isNotEmpty()) Text(d.genres.take(4).joinToString(", "), fontSize = 13.sp)
                }
            }
            if (millis != null) CountdownTimer(millis)
            if (d.plot.isNotBlank()) Text(d.plot, fontSize = 15.sp, lineHeight = 22.sp)
            if (d.cast.isNotEmpty()) {
                Text("Cast", fontWeight = FontWeight.Bold)
                Text(d.cast.take(8).joinToString(", ") { it.name }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NotifyPill(on = on) {
                    on = Upcoming.toggleNotify(context, "imdb:" + item.imdbId, item.title, item.poster, millis)
                }
                d.trailers.firstOrNull()?.let { t ->
                    Surface(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(t.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.height(38.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.VideoLibrary, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Trailer", fontSize = 15.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
