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
    /** The next page loads when the last row in view is this close to the end. */
    const val AHEAD = 20
    /** How far back the guide reaches (the archive) and how far ahead. */
    val BACK: Duration = Duration.ofHours(3)
    val FORWARD: Duration = Duration.ofHours(12)
    /** Loaded times older than this are asked for again. */
    val REFRESH_AFTER: Duration = Duration.ofMinutes(30)

    data class Loaded(val rows: List<GuideRow>, val next: String?)

    /** Pages of All channels until every one of [targets] has come (or the pages end), in [targets]' order. */
    internal suspend fun personal(targets: List<String>, fetch: suspend (String?) -> GuidePage): List<GuideRow> {
        if (targets.isEmpty()) return emptyList()
        val want = targets.toSet()
        val found = HashMap<String, GuideRow>()
        var cursor: String? = null
        val seen = mutableSetOf<String>()
        do {
            val page = fetch(cursor)
            for (r in page.channels) if (r.channel.ref in want) found[r.channel.ref] = r
            cursor = page.next?.ifEmpty { null }
            check(cursor == null || seen.add(cursor)) { "The guide repeated a page." }
        } while (cursor != null && found.size < want.size)
        return targets.distinct().mapNotNull { found[it] }
    }

    /** Whether the list, showing up to [lastVisible] of [loaded] rows, wants the next page. */
    fun wantsMore(lastVisible: Int, loaded: Int, hasNext: Boolean): Boolean =
        hasNext && lastVisible >= loaded - AHEAD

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
    ): Loaded = loadThrough(start, cursor, atLeast, null, fetch)

    /** Opening the guide may need a later page to reach the channel named on Home. */
    internal suspend fun loadThrough(
        start: List<GuideRow>,
        cursor: String?,
        atLeast: Int,
        channel: String?,
        fetch: suspend (cursor: String?) -> GuidePage,
    ): Loaded {
        val all = start.toMutableList()
        val seen = all.mapTo(HashSet()) { it.channel.ref }
        var next = cursor
        val asked = HashSet<String?>()
        do {
            asked += next
            val page = fetch(next)
            page.channels.filterTo(all) { seen.add(it.channel.ref) }
            next = page.next?.takeUnless { it.isBlank() || it in asked }
        } while (next != null && (all.size < atLeast || (channel != null && channel !in seen)))
        return Loaded(all, next)
    }
}
