package com.primebox.data

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

/**
 * The way CloudStream itself takes a home page out of an extension (APIRepository.getMainPage + HomeViewModel):
 *
 *  - first load asks for page 1 of EVERY entry in `api.mainPage`, all at once; an extension that sets
 *    `sequentialMainPage` is asked one entry after the other, `sequentialMainPageDelay` apart (it blocks bursts);
 *  - each request has the extension's own `getMainPageTimeoutMs` (default 2 min, never below 5 s or above 8 min);
 *    a request that fails or times out is just a null response, the other entries still show;
 *  - every `HomePageList` of a response is one row, named by the extension, in the order it returned them;
 *  - nothing else is loaded up front: when a row is scrolled to its end the NEXT page of that one entry is asked for
 *    (`getMainPage(page + 1, entryIndex)`), only while the response said `hasNext`, and a failed page ends the row.
 */
object HomeEngine {

    private const val MIN_TIMEOUT = 5_000L
    private const val MAX_TIMEOUT = 8 * 60_000L
    private const val DEFAULT_TIMEOUT = 2 * 60_000L

    /** Safety stop so a site with endless pages can never be walked to its end by scrolling. */
    const val MAX_PAGES = 12

    private fun timeoutOf(api: MainAPI): Long = (api.getMainPageTimeoutMs ?: DEFAULT_TIMEOUT).coerceIn(MIN_TIMEOUT, MAX_TIMEOUT)

    private suspend fun one(api: MainAPI, page: Int, d: MainPageData): HomePageResponse? = try {
        withTimeout(timeoutOf(api)) { api.getMainPage(page, MainPageRequest(d.name, d.data, d.horizontalImages)) }
    } catch (e: TimeoutCancellationException) {
        DevLog.log("HOME", "${api.name}: '${d.name}' timed out")
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        DevLog.log("HOME", "${api.name}: '${d.name}' failed: ${e.javaClass.simpleName}")
        null
    }

    /** APIRepository.getMainPage: one response (or null) per asked entry, in entry order. */
    suspend fun getMainPage(api: MainAPI, page: Int, entry: Int? = null): List<Pair<Int, HomePageResponse?>> = coroutineScope {
        api.lastHomepageRequest = System.currentTimeMillis()
        val all = api.mainPage.ifEmpty { listOf(MainPageData("", "", false)) }
        val indexed: List<Pair<Int, MainPageData>> =
            if (entry != null) listOfNotNull(all.getOrNull(entry)?.let { entry to it })
            else all.mapIndexed { i, d -> i to d }
        if (api.sequentialMainPage) {
            indexed.mapIndexed { n, (i, d) ->
                if (n > 0) delay(api.sequentialMainPageDelay) // not before the first request
                i to one(api, page, d)
            }
        } else {
            indexed.map { (i, d) -> async(Dispatchers.IO) { i to one(api, page, d) } }.awaitAll()
        }
    }

    /**
     * One extension's whole first home page, as rows (HomeViewModel.load): an extension without a home page gives
     * none; every list of every response is a row named by the extension; a later list with the same name replaces
     * the earlier one but keeps its place, exactly as CloudStream's `expandable[list.name] = ...` does.
     */
    suspend fun load(api: MainAPI): List<HomeCache.Row> {
        if (!api.hasMainPage) return emptyList()
        val responses = getMainPage(api, 1, null)
        val rows = LinkedHashMap<String, HomeCache.Row>()
        for ((_, response) in responses) {
            response ?: continue
            for (list in response.items) {
                val cards = list.list.map { Card.from(it) }
                if (cards.isEmpty()) continue
                // the entry this row pages from is found by NAME, as CloudStream does (-1 = no entry has that name)
                val entry = api.mainPage.indexOfFirst { it.name == list.name }
                rows[list.name] = HomeCache.Row(
                    list.name, cards, list.isHorizontalImages,
                    listOf(HomeCache.More(api.name, entry, 1, response.hasNext))
                )
            }
        }
        return rows.values.toList()
    }

    /**
     * Several extensions feed one Home. A row with the same name from two of them becomes ONE row with both of their
     * titles taken turn by turn (so neither hides the other) and both of their paging states.
     */
    fun merge(perExtension: List<List<HomeCache.Row>>): List<HomeCache.Row> {
        val out = LinkedHashMap<String, HomeCache.Row>()
        val order = perExtension.filter { it.isNotEmpty() }
        val depth = order.maxOfOrNull { it.size } ?: 0
        // rows are taken round-robin by position so the two extensions' first rows come first
        for (i in 0 until depth) for (rows in order) {
            val r = rows.getOrNull(i) ?: continue
            val key = r.name.trim().lowercase()
            val had = out[key]
            out[key] = if (had == null) r else had.copy(
                items = interleave(had.items, r.items),
                more = (had.more + r.more).distinct()
            )
        }
        return out.values.toList()
    }

    private fun interleave(a: List<Card>, b: List<Card>): List<Card> {
        val res = ArrayList<Card>(a.size + b.size)
        var i = 0
        while (i < a.size || i < b.size) {
            if (i < a.size) res.add(a[i])
            if (i < b.size) res.add(b[i])
            i++
        }
        return res.distinctBy { it.url }
    }

    /** True when scrolling this row further can still bring titles. */
    fun canLoadMore(row: HomeCache.Row): Boolean = row.more.any { it.hasNext && it.page < MAX_PAGES }

    /**
     * HomeViewModel.expandAndReturn: wait out the extension's scroll delay, ask page+1 for the entry that carries this
     * row's name (no such entry: every entry), and append every returned list that has this row's name to it. A page
     * that fails ends the row; so does one that brings nothing new (CloudStream would keep asking).
     */
    suspend fun loadMore(row: HomeCache.Row, apis: List<MainAPI>): HomeCache.Row = coroutineScope {
        val results = row.more.map { m ->
            async(Dispatchers.IO) {
                if (!m.hasNext || m.page >= MAX_PAGES) return@async Pair(m, emptyList<Card>())
                val api = apis.firstOrNull { it.name == m.api } ?: return@async Pair(m.copy(hasNext = false), emptyList<Card>())
                // APIRepository.waitForHomeDelay
                val wait = api.sequentialMainPageScrollDelay + api.lastHomepageRequest - System.currentTimeMillis()
                if (wait >= 0) delay(wait)
                val next = m.page + 1
                val got = getMainPage(api, next, m.entry.takeIf { it >= 0 })
                var hasNext = false
                val cards = ArrayList<Card>()
                var any = false
                for ((_, response) in got) {
                    response ?: continue
                    for (list in response.items) {
                        if (list.name != row.name) continue
                        any = true
                        hasNext = response.hasNext
                        list.list.forEach { cards.add(Card.from(it)) }
                    }
                }
                if (!any || cards.isEmpty()) Pair(m.copy(hasNext = false), emptyList<Card>())
                else Pair(m.copy(page = next, hasNext = hasNext), cards)
            }
        }.awaitAll()
        var items = row.items
        for ((_, cards) in results) items = interleave(items, cards)
        row.copy(items = items, more = results.map { it.first })
    }
}
