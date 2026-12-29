package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Programme
import java.time.Instant

/**
 * Home's rows, built as the web app builds them (reeltinee web/src/lib/home.ts):
 * Continue Watching (titles to resume,
 * next episodes, then channels live now), Ready for you (what the person
 * waited for: a title they asked for, their recording, a new episode of a
 * favorite), Unfinished series then Start a
 * series, Your channels, Favorites, Top rated you haven't seen, New films and
 * New episodes, then "Because you watched" rows (last by default,
 * hideable and movable in Settings);
 * nothing else from the server's home goes on Home.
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

    /**
     * What a Continue Watching card's warm-up asks for: the play its open() starts (a title where
     * it was left, a next episode from its start); a channel warms nothing.
     */
    fun warmTarget(c: Card): Pair<String, Long>? = when (c) {
        is Card.Resume -> c.item.ref to (c.item.positionMs ?: 0)
        is Card.Next -> c.item.ref to 0L
        is Card.Live -> null
    }

    private fun row(home: HomeRows?, id: String) = home?.rows?.firstOrNull { it.id == id }?.items.orEmpty()
    private fun titles(home: HomeRows?, id: String) = row(home, id).filter { !it.isChannel }
    /** A row's titles, or null when the server didn't send that row (an older server). */
    private fun titlesOrNull(home: HomeRows?, id: String) =
        home?.rows?.firstOrNull { it.id == id }?.items?.filter { !it.isChannel }
    private fun channels(home: HomeRows?, id: String) = row(home, id).filter { it.isChannel }.map { it.ref }

    /** The last watched channel ref (newest recent channel), falling back to saved channels. On now is popularity order, not guide order. */
    fun lastChannelRef(home: HomeRows?): String? =
        channels(home, "recent_channels").firstOrNull()
            ?: channels(home, "favorites").firstOrNull()

    /**
     * The channel Home's Live TV tile shows and plays: newest recent channel, else first saved
     * channel, else first channel. Uses fresh [nn] data when loaded and falls back to Home's
     * channel entry so playback can start at once even while program info is still loading.
     */
    fun featuredChannel(
        home: HomeRows?,
        nn: Map<String, NowNext>,
        guideFirst: Channel? = null,
        now: Instant = Instant.now(),
    ): Channel? {
        val ref = lastChannelRef(home) ?: guideFirst?.ref ?: return null
        nn[ref]?.let { return it.channel.copy(now = airing(it.now, now) ?: airing(it.next, now)) }
        if (guideFirst?.ref == ref) return guideFirst.copy(now = airing(guideFirst.now, now))
        val entry = listOf("recent_channels", "favorites", "on_now")
            .asSequence()
            .flatMap { row(home, it).asSequence() }
            .firstOrNull { it.isChannel && it.ref == ref }
        return entry?.asChannel()?.let { it.copy(now = airing(it.now, now)) }
    }

    /** Whether Home's server answer includes any live channel. */
    fun hasChannels(home: HomeRows?): Boolean =
        channels(home, "recent_channels").isNotEmpty() ||
            channels(home, "favorites").isNotEmpty() ||
            channels(home, "on_now").isNotEmpty()

    /** The channels Live TV's lineup may come from: recent_channels, else on_now. */
    fun liveRefs(home: HomeRows?): List<String> {
        val recent = channels(home, "recent_channels").distinct()
        return (recent.ifEmpty { channels(home, "on_now").distinct() }).take(LIVE_IN_ROW * 2)
    }

    /**
     * Your channels: the favorite channels, then the ones watched most
     * (recent_channels), then the most watched (on_now's order), so the row stays filled.
     */
    fun yourChannelRefs(home: HomeRows?, taken: Set<String> = emptySet()): List<String> =
        (channels(home, "favorites") + channels(home, "recent_channels") + channels(home, "on_now"))
            .distinct().filter { it !in taken }.take(YOUR_CHANNELS_MAX)

    /** Recent channels: the server's recent_channels (watched last, on every device). */
    fun recentChannelRefs(home: HomeRows?): List<String> = channels(home, "recent_channels").distinct().take(YOUR_CHANNELS_MAX)

    /** Favorite channels: the favorites row's channels. */
    fun favoriteChannelRefs(home: HomeRows?): List<String> = channels(home, "favorites").distinct().take(YOUR_CHANNELS_MAX * 2)

    /**
     * The channels Your channels leaves out: those the Recent and Favorite channels rows show,
     * when they're shown, so no channel is in two of these rows (as on Apple TV).
     */
    fun channelsTaken(home: HomeRows?, shown: Collection<String>): Set<String> =
        ((if (HomeRowOrder.RECENT_CHANNELS in shown) recentChannelRefs(home) else emptyList()) +
            (if (HomeRowOrder.FAVORITE_CHANNELS in shown) favoriteChannelRefs(home) else emptyList())).toSet()

    /**
     * Trending movies (kind "movie") or shows ("series"): the items of that kind in the sources'
     * trending shelves (Home's shelf_<source>_<shelf> rows whose name says trending, such as
     * AIOStreams's), once each, in the server's order. Empty when no source has trending shelves.
     */
    fun trending(home: HomeRows?, kind: String): List<LibraryItem> =
        home?.rows.orEmpty()
            .filter { it.id.startsWith("shelf_") && it.title.contains("trending", ignoreCase = true) }
            .flatMap { it.items }
            .filter { it.kind == kind }
            .distinctBy { it.ref }

    /** Wider than tall by this much counts as landscape (a 4:3 frame is 1.33), as on the web. */
    const val LANDSCAPE = 1.2f

    /** Whether a picture width by height is landscape enough for a 16:9 card. */
    fun isLandscape(width: Int, height: Int): Boolean = width > 0 && height > 0 && width >= height * LANDSCAPE

    /**
     * A picture for 16:9 art, and whether it may be shown only once measured landscape. Wide
     * cards and Home's backdrop never show a portrait poster.
     */
    data class Art(val path: String?, val landscapeOnly: Boolean)

    /**
     * A LIVE card's art: the program's backdrop, else its image, which is the guide's icon or
     * the matched film's or series' poster, so it counts only if it turns out landscape.
     */
    fun liveArt(p: Programme): Art =
        p.backdrop?.takeIf { it.isNotBlank() }?.let { Art(it, false) } ?: Art(p.image?.takeIf { it.isNotBlank() }, true)

    /** The program p, if it is on at now. */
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

    /** Continue watching: resumed titles in the server's order, then next episodes not already there. Channels live in Live TV. */
    fun continueCards(home: HomeRows?): List<Card> {
        val cont = titles(home, "continue_watching")
        val seen = cont.map { it.ref }.toSet()
        val next = titles(home, "up_next").filter { it.ref !in seen }
        return cont.map { Card.Resume(it) } + next.map { Card.Next(it) }
    }

    /** Row ids that belong to the Suggestions place (ordered by the person's home_rows). */
    val SUGGESTION_ROWS: Set<String> = setOf(
        HomeRowOrder.READY_FOR_YOU,
        HomeRowOrder.BECAUSE_YOU_WATCHED,
        HomeRowOrder.NEW_FILMS,
        HomeRowOrder.NEW_EPISODES,
        HomeRowOrder.TRENDING_MOVIES,
        HomeRowOrder.TRENDING_SHOWS,
        HomeRowOrder.TOP_RATED,
        HomeRowOrder.UNFINISHED_SERIES,
        HomeRowOrder.TODAYS_PICK,
        HomeRowOrder.FEATURED_LISTS,
        HomeRowOrder.COLLECTIONS,
    )

    /** Whether at least one Suggestions row is unhidden in [shown]. */
    fun hasSuggestionRows(shown: Collection<String>): Boolean = shown.any { it in SUGGESTION_ROWS }

    /** Distinct posters for the Suggestions tile's fanned artwork, respecting [shown] row order. */
    fun suggestionsPosters(
        home: HomeRows?,
        shown: List<String>,
        dismissed: Set<String> = emptySet(),
        limit: Int = 3,
        landing: io.github.reeltinee.app.api.LibraryLanding? = null,
    ): List<LibraryItem> {
        if (home == null) return emptyList()
        val out = LinkedHashMap<String, LibraryItem>()
        fun addAll(items: List<LibraryItem>) {
            for (it in items) {
                if (out.size >= limit) return
                if (!it.isChannel && !it.image.isNullOrBlank()) out.putIfAbsent(it.ref, it)
            }
        }
        for (id in shown) {
            if (out.size >= limit) break
            when (id) {
                HomeRowOrder.READY_FOR_YOU -> addAll(readyForYou(home, dismissed))
                HomeRowOrder.BECAUSE_YOU_WATCHED -> becauseRows(home).forEach { addAll(it.items) }
                HomeRowOrder.NEW_FILMS -> addAll(newFilms(home))
                HomeRowOrder.NEW_EPISODES -> addAll(newEpisodes(home))
                HomeRowOrder.TRENDING_MOVIES -> addAll(trending(home, "movie"))
                HomeRowOrder.TRENDING_SHOWS -> addAll(trending(home, "series"))
                HomeRowOrder.TOP_RATED -> addAll(topRatedUnseen(home))
                HomeRowOrder.TODAYS_PICK -> todaysPick(home)?.let { addAll(it.items) }
                HomeRowOrder.UNFINISHED_SERIES -> {
                    addAll(unfinishedSeries(home))
                    addAll(startSeries(home))
                }
                HomeRowOrder.FEATURED_LISTS -> FavoritesModel.featuredLists(landing).forEach { addAll(it.items) }
                HomeRowOrder.COLLECTIONS -> FavoritesModel.collections(landing).forEach { col ->
                    val poster = col.poster
                    if (!poster.isNullOrBlank() && out.size < limit) {
                        out.putIfAbsent("col:${col.ref}", LibraryItem(ref = col.ref, kind = "collection", title = col.name, image = poster))
                    }
                }
            }
        }
        return out.values.toList()
    }

    /** Unfinished series: from up_next, one card per series (the server sends one next episode per series). */
    fun unfinishedSeries(home: HomeRows?): List<LibraryItem> {
        val seen = mutableSetOf<String>()
        return titles(home, "up_next").filter { val s = it.series; s != null && seen.add(s) }
    }

    /** Your channels live now. A channel live in Continue Watching stays here too. */
    fun yourChannels(home: HomeRows?, nn: Map<String, NowNext>, now: Instant, taken: Set<String> = emptySet()): List<Card.Live> =
        liveCards(yourChannelRefs(home, taken), nn, now)

    /** Start a series: start_series (unwatched series from the libraries, best rated first), less those unfinished. */
    fun startSeries(home: HomeRows?): List<LibraryItem> {
        val begun = unfinishedSeries(home).mapNotNull { it.series }.toSet()
        return titles(home, "start_series").filter { it.ref !in begun }
    }

    /** A Start a series card's line: "Start S1 E1 · ★ 8.5", the rating left out when unknown. */
    fun startLine(item: LibraryItem): String {
        val r = item.rating
        return if (r != null && r > 0) "Start S1 E1 · ★ " + String.format(java.util.Locale.US, "%.1f", r) else "Start S1 E1"
    }

    /** Favorites: the favorites row's films and shows (its channels lead Your channels). */
    fun favoriteTitles(home: HomeRows?): List<LibraryItem> = titles(home, "favorites")

    /** Top rated you haven't seen: top_rated (which leaves out what was started or finished), less Continue Watching's. */
    fun topRatedUnseen(home: HomeRows?): List<LibraryItem> {
        val cont = titles(home, "continue_watching").map { it.ref }.toSet()
        return titles(home, "top_rated").filter { it.ref !in cont }
    }

    /** New films: new_films; from an older server, recently_added's films. */
    fun newFilms(home: HomeRows?): List<LibraryItem> =
        titlesOrNull(home, "new_films") ?: titles(home, "recently_added").filter { it.kind == "movie" }

    /** New episodes: new_series; from an older server, recently_added's series. */
    fun newEpisodes(home: HomeRows?): List<LibraryItem> =
        titlesOrNull(home, "new_series") ?: titles(home, "recently_added").filter { it.kind == "series" }

    /** One "Because you watched <Title>" shelf: the server row's id and title, and its titles. */
    data class BecauseRow(val id: String, val title: String, val items: List<LibraryItem>)

    /**
     * Because you watched: every row whose id is because_you_watched or because_you_watched_N, in
     * the server's order, titled as the server titled it ("Because you watched" when empty). The
     * server already left out what was played; only channels are dropped, and a row with no
     * titles is skipped.
     */
    fun becauseRows(home: HomeRows?): List<BecauseRow> =
        home?.rows.orEmpty()
            .filter { it.id == HomeRowOrder.BECAUSE_YOU_WATCHED || it.id.startsWith(HomeRowOrder.BECAUSE_YOU_WATCHED + "_") }
            .mapNotNull { r ->
                val items = r.items.filter { !it.isChannel }
                if (items.isEmpty()) null
                else BecauseRow(r.id, r.title.ifBlank { HomeRowOrder.label(HomeRowOrder.BECAUSE_YOU_WATCHED) }, items)
            }

    /**
     * Today's pick: the server's todays_pick row, titled as the server titled it (the day's theme;
     * "Today's pick" when empty), channels dropped; null when it sent none or no titles.
     */
    fun todaysPick(home: HomeRows?): BecauseRow? =
        home?.rows.orEmpty().firstOrNull { it.id == HomeRowOrder.TODAYS_PICK }?.let { r ->
            val items = r.items.filter { !it.isChannel }
            if (items.isEmpty()) null else BecauseRow(r.id, r.title.ifBlank { HomeRowOrder.label(HomeRowOrder.TODAYS_PICK) }, items)
        }

    /**
     * Ready for you: the server's ready_for_you row, in its order. Only items that carry their
     * notice (ready) count, and channels never do; [dismissed] notices are left out at once.
     */
    fun readyForYou(home: HomeRows?, dismissed: Set<String> = emptySet()): List<LibraryItem> =
        titles(home, HomeRowOrder.READY_FOR_YOU).filter { val r = it.ready; r != null && r.id.isNotEmpty() && r.id !in dismissed }

    /** A Ready for you card's name: an episode's series, else the title itself. */
    fun readyName(item: LibraryItem): String = item.seriesTitle?.takeIf { it.isNotBlank() } ?: item.title

    /** How far through p is at now, 0 to 1. */
    fun fraction(p: Programme, now: Instant): Float {
        val total = (p.stopAt.toEpochMilli() - p.startAt.toEpochMilli()).toFloat()
        if (total <= 0) return 0f
        return ((now.toEpochMilli() - p.startAt.toEpochMilli()) / total).coerceIn(0f, 1f)
    }

    /** How soon to ask again after a failed now-and-next, or about a program the server says ended a while ago. */
    const val RETRY_MS = 60_000L

    /**
     * When to ask the now-and-nexts again: just after the first program on now ends, within 5 s
     * and 10 min. An end more than 10 s past (the server's guide is behind) and a channel that
     * failed ([failed]) are asked about again in [RETRY_MS], not every 5 s or only in 10 min.
     */
    fun refreshInMs(nn: Collection<NowNext>, now: Instant, failed: Boolean = false): Long {
        var wait = if (failed) RETRY_MS else 10 * 60_000L
        for (d in nn) {
            val ends = d.now?.stopAt ?: d.next?.startAt ?: continue
            val until = ends.toEpochMilli() - now.toEpochMilli()
            wait = minOf(wait, if (until < -10_000) RETRY_MS else until + 1000)
        }
        return wait.coerceIn(5_000L, 10 * 60_000L)
    }

    /**
     * The now-and-nexts for refs after a round of asking: each fresh answer, else the one held
     * before (a failed request keeps the card rather than emptying the row until the next round).
     */
    fun mergeNowNext(refs: List<String>, held: Map<String, NowNext>, fresh: Map<String, NowNext>): Map<String, NowNext> =
        refs.mapNotNull { r -> (fresh[r] ?: held[r])?.let { r to it } }.toMap()
}

/**
 * Ready for you cards dismissed on Home: each leaves at once, before the server answers, and
 * comes back with [error] said when the server doesn't take it (a lost sign-in is the app's to
 * handle, so the card stays gone then). [scope] runs on the main thread.
 */
@androidx.compose.runtime.Stable
class ReadyDismissals(private val scope: kotlinx.coroutines.CoroutineScope, private val send: suspend (String) -> Unit) {
    var dismissed by androidx.compose.runtime.mutableStateOf(emptySet<String>())
        private set
    var error by androidx.compose.runtime.mutableStateOf<String?>(null)

    fun dismiss(id: String) {
        dismissed = dismissed + id
        error = null
        scope.launch {
            try {
                send(id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: io.github.reeltinee.app.api.ClientError.SignedOut) {
                // Signed out: the app goes to sign-in.
            } catch (e: Exception) {
                dismissed = dismissed - id
                error = "Couldn't dismiss that. Try again."
            }
        }
    }
}
