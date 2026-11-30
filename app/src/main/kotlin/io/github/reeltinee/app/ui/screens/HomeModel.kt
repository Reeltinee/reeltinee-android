package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.Immutable
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Programme
import java.time.Instant

/**
 * Home's rows, built as the web app builds them
 * (reeltinee web/src/lib/home.ts): Continue Watching (titles to resume, next
 * episodes, then channels live now), Unfinished series, Your channels and
 * Recently added. Nothing else from the server's home goes on Home.
 */
object HomeModel {
    /** At most this many LIVE cards in Continue Watching. */
    const val LIVE_IN_ROW = 3
    const val YOUR_CHANNELS_MAX = 12

    @Immutable
    sealed interface Card {
        val key: String
        data class Resume(val item: LibraryItem) : Card { override val key get() = "r-${item.ref}" }
        data class Next(val item: LibraryItem) : Card { override val key get() = "n-${item.ref}" }
        data class Live(val channel: Channel, val now: Programme, val next: Programme?) : Card { override val key get() = "l-${channel.ref}" }
    }

    private fun row(home: HomeRows?, id: String) = home?.rows?.firstOrNull { it.id == id }?.items.orEmpty()
    private fun titles(home: HomeRows?, id: String) = row(home, id).filter { !it.isChannel }
    private fun channels(home: HomeRows?, id: String) = row(home, id).filter { it.isChannel }.map { it.ref }

    /** The channels Continue Watching's LIVE cards may come from: recent_channels, else on_now. Twice the cards, as some have nothing on. */
    fun liveRefs(home: HomeRows?): List<String> {
        val recent = channels(home, "recent_channels").distinct()
        return (recent.ifEmpty { channels(home, "on_now").distinct() }).take(LIVE_IN_ROW * 2)
    }

    /** Your channels: the favourite channels. */
    fun yourChannelRefs(home: HomeRows?): List<String> = channels(home, "favorites").distinct().take(YOUR_CHANNELS_MAX)

    /** Wider than tall by this much counts as landscape (a 4:3 frame is 1.33), as on the web. */
    const val LANDSCAPE = 1.2f

    /** Whether a picture width by height is landscape enough for a 16:9 card. */
    fun isLandscape(width: Int, height: Int): Boolean = width > 0 && height > 0 && width >= height * LANDSCAPE

    /**
     * A picture for 16:9 art, and whether it may be shown only once measured landscape. Wide
     * cards and Home's backdrop never show a portrait poster (owner decision).
     */
    data class Art(val path: String?, val landscapeOnly: Boolean)

    /**
     * A LIVE card's art: the programme's backdrop, else its image, which is the guide's icon or
     * the matched film's or series' poster, so it counts only if it turns out landscape.
     */
    fun liveArt(p: Programme): Art =
        p.backdrop?.takeIf { it.isNotBlank() }?.let { Art(it, false) } ?: Art(p.image?.takeIf { it.isNotBlank() }, true)

    /** The programme p, if it is on at now. */
    fun airing(p: Programme?, now: Instant): Programme? = p?.takeIf { !it.startAt.isAfter(now) && now.isBefore(it.stopAt) }

    /** The channels of refs with something on at now, in refs' order, at most max. */
    fun liveCards(refs: List<String>, nn: Map<String, NowNext>, now: Instant, max: Int = refs.size): List<Card.Live> {
        val out = mutableListOf<Card.Live>()
        for (ref in refs) {
            val d = nn[ref] ?: continue
            val on = airing(d.now, now) ?: continue
            if (out.size < max) out += Card.Live(d.channel, on, d.next)
        }
        return out
    }

    /** Continue Watching: continue_watching in the server's order, up_next episodes not already there, then up to LIVE_IN_ROW live channels. */
    fun continueCards(home: HomeRows?, nn: Map<String, NowNext>, now: Instant): List<Card> {
        val cont = titles(home, "continue_watching")
        val seen = cont.map { it.ref }.toSet()
        val next = titles(home, "up_next").filter { it.ref !in seen }
        return cont.map { Card.Resume(it) } + next.map { Card.Next(it) } + liveCards(liveRefs(home), nn, now, LIVE_IN_ROW)
    }

    /** Unfinished series: from up_next, one card per series (the server sends one next episode per series). */
    fun unfinishedSeries(home: HomeRows?): List<LibraryItem> {
        val seen = mutableSetOf<String>()
        return titles(home, "up_next").filter { val s = it.series; s != null && seen.add(s) }
    }

    /** Your channels live now, leaving out those already live in Continue Watching. */
    fun yourChannels(home: HomeRows?, nn: Map<String, NowNext>, now: Instant, inRow: Set<String>): List<Card.Live> =
        liveCards(yourChannelRefs(home).filter { it !in inRow }, nn, now)

    fun recentlyAdded(home: HomeRows?): List<LibraryItem> = titles(home, "recently_added")

    /** How far through p is at now, 0 to 1. */
    fun fraction(p: Programme, now: Instant): Float {
        val total = (p.stopAt.toEpochMilli() - p.startAt.toEpochMilli()).toFloat()
        if (total <= 0) return 0f
        return ((now.toEpochMilli() - p.startAt.toEpochMilli()) / total).coerceIn(0f, 1f)
    }

    /** When to ask the now-and-nexts again: just after the first programme on now ends, within 5 s and 10 min. */
    fun refreshInMs(nn: Collection<NowNext>, now: Instant): Long {
        var wait = 10 * 60_000L
        for (d in nn) {
            val ends = d.now?.stopAt ?: d.next?.startAt ?: continue
            wait = minOf(wait, ends.toEpochMilli() - now.toEpochMilli() + 1000)
        }
        return wait.coerceIn(5_000L, 10 * 60_000L)
    }
}
