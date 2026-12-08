package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import java.time.Duration
import java.time.Instant

/**
 * How the guide loads: a page of channels at first, the next page as the list nears
 * its end, and the loaded channels again with fresh times once they're half an hour
 * old (a guide left open for a day still shows what's on).
 */
object GuidePaging {
    /** Channels a page. */
    const val PAGE = 100
    /** The most channels the guide holds. */
    const val MAX = 2000
    /** The most pages one load asks for. */
    const val MAX_PAGES = MAX / PAGE + 5
    /** The next page loads when the last row in view is this close to the end. */
    const val AHEAD = 20
    /** How far back the guide reaches (the archive) and how far ahead. */
    val BACK: Duration = Duration.ofHours(3)
    val FORWARD: Duration = Duration.ofHours(12)
    /** Loaded times older than this are asked for again. */
    val REFRESH_AFTER: Duration = Duration.ofMinutes(30)

    data class Loaded(val rows: List<GuideRow>, val next: String?)

    /** Whether the list, showing up to [lastVisible] of [loaded] rows, wants the next page. */
    fun wantsMore(lastVisible: Int, loaded: Int, hasNext: Boolean): Boolean =
        hasNext && loaded < MAX && lastVisible >= loaded - AHEAD

    /** When loaded times from [loadedAt] are due again, measured from [now]: zero if they're due. */
    fun refreshIn(loadedAt: Instant, now: Instant): Duration =
        Duration.between(now, loadedAt.plus(REFRESH_AFTER)).coerceAtLeast(Duration.ZERO)

    /**
     * Pages from [cursor] (null: the first page) added to [start] until there are [atLeast]
     * rows or no more pages. A channel can come on two pages when the lineup changes between
     * requests; the list's keys must be unique, so the first stays.
     */
    suspend fun load(
        start: List<GuideRow>,
        cursor: String?,
        atLeast: Int,
        fetch: suspend (cursor: String?) -> GuidePage,
    ): Loaded {
        val all = start.toMutableList()
        val seen = all.mapTo(HashSet()) { it.channel.ref }
        var next = cursor
        var first = true
        // A server that repeats a cursor (or a page of only repeats) mustn't keep the loop asking.
        val asked = HashSet<String?>()
        var pages = 0
        while (first || (next != null && all.size < atLeast.coerceAtMost(MAX) && next !in asked && pages < MAX_PAGES)) {
            first = false
            asked += next
            pages++
            val page = fetch(next)
            page.channels.filterTo(all) { seen.add(it.channel.ref) }
            next = page.next
        }
        // A repeated cursor ends the list: the screen won't ask for it again.
        return Loaded(all, next?.takeUnless { it in asked })
    }
}
