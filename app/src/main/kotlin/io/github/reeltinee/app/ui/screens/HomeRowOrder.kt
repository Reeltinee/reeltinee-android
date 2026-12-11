package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.HomeRowPref

/**
 * The person's own Home rows (server 1.11.0): which rows, in what order, and
 * which they hid. The server sends them resolved; this resolves the same way for an older server
 * (no list: the default order, nothing hidden) and for a list that names rows this app doesn't
 * know or leaves some out. The ids are the server's and match the web app's.
 */
object HomeRowOrder {
    const val READY_FOR_YOU = "ready_for_you"
    const val CONTINUE_WATCHING = "continue_watching"
    const val UNFINISHED_SERIES = "unfinished_series"
    const val YOUR_CHANNELS = "your_channels"
    const val FAVORITES = "favorites"
    const val TOP_RATED = "top_rated"
    const val NEW_FILMS = "new_films"
    const val NEW_EPISODES = "new_episodes"
    const val BECAUSE_YOU_WATCHED = "because_you_watched"
    /** Games on now (server 1.17.0): live games on the person's channels, only when there are some. */
    const val SPORTS_NOW = "sports_now"
    /** Today's pick (server 1.17.0): the server's todays_pick row, last by default (owner, 2026-12-08). */
    const val TODAYS_PICK = "todays_pick"
    /**
     * The channel and trending rows (server PR 467, as on Apple TV): the channels watched last,
     * the favorite channels as logo tiles, and the sources' trending films and series. After
     * Continue Watching by default (owner, 2026-12-10).
     */
    const val RECENT_CHANNELS = "recent_channels"
    const val FAVORITE_CHANNELS = "favorite_channels"
    const val TRENDING_MOVIES = "trending_movies"
    const val TRENDING_SHOWS = "trending_shows"
    /**
     * The library's curated lists (server PR 514): each media server collection tagged as a shelf
     * (an MDBList list such as Christmas), from GET /library/landing's stream_source_ rows, each
     * its own shelf (owner, 2026-12-11: collections belong on Home, not in the library).
     */
    const val FEATURED_LISTS = "featured_lists"
    /** The library's collections (box sets, franchises): one row of cards that open the collection's page. */
    const val COLLECTIONS = "collections"

    /**
     * Every row Home has, in the order it shows them when the person chose nothing: what you were
     * in the middle of and your favorites, then what's new and picked for you, then the rest
     * (owner, 2026-12-11: favorites right after Continue watching, reeltinee-ios issue 212).
     */
    val DEFAULT: List<String> = listOf(
        CONTINUE_WATCHING, FAVORITES, READY_FOR_YOU, SPORTS_NOW, RECENT_CHANNELS, FAVORITE_CHANNELS, NEW_FILMS, NEW_EPISODES,
        BECAUSE_YOU_WATCHED, FEATURED_LISTS, TRENDING_MOVIES, TRENDING_SHOWS, UNFINISHED_SERIES, YOUR_CHANNELS, COLLECTIONS, TOP_RATED, TODAYS_PICK,
    )

    /**
     * The servers' earlier default orders: 1.18.0 and older, and PR 514's (featured lists and
     * collections, Favorites still low). A list exactly one of these with nothing hidden is a
     * person who never chose, sent by a server that hasn't the newest default yet: it gets [DEFAULT].
     */
    val PREVIOUS_DEFAULTS: List<List<String>> = listOf(
        listOf(
            CONTINUE_WATCHING, RECENT_CHANNELS, FAVORITE_CHANNELS, TRENDING_MOVIES, TRENDING_SHOWS, READY_FOR_YOU, UNFINISHED_SERIES, YOUR_CHANNELS, SPORTS_NOW, FAVORITES,
            TOP_RATED, NEW_FILMS, NEW_EPISODES, BECAUSE_YOU_WATCHED, TODAYS_PICK,
        ),
        listOf(
            CONTINUE_WATCHING, READY_FOR_YOU, SPORTS_NOW, RECENT_CHANNELS, FAVORITE_CHANNELS, NEW_FILMS, NEW_EPISODES, BECAUSE_YOU_WATCHED, FEATURED_LISTS,
            TRENDING_MOVIES, TRENDING_SHOWS, UNFINISHED_SERIES, YOUR_CHANNELS, FAVORITES, COLLECTIONS, TOP_RATED, TODAYS_PICK,
        ),
    )

    /** How many rows a server's list may leave out of a previous default and still count as it. */
    private const val PREVIOUS_DEFAULT_SLACK = 3

    /**
     * Rows Home shows whatever the server's list says (in their default place when it doesn't name
     * them), but that Settings offers only once the server names them: one before them couldn't
     * keep a choice of them.
     */
    val NEWER: Set<String> = setOf(FEATURED_LISTS, COLLECTIONS)

    /**
     * Rows a server must know to keep a person's choice of them: used only when its list names
     * them (a server from before them drops ids it doesn't know, so a hidden or moved row would
     * come back).
     */
    val NEED_SERVER: Set<String> = setOf(TODAYS_PICK, RECENT_CHANNELS, FAVORITE_CHANNELS, TRENDING_MOVIES, TRENDING_SHOWS)

    /** A row's name, as Home's heading and Settings show it. */
    fun label(id: String): String = when (id) {
        READY_FOR_YOU -> "Ready for you"
        CONTINUE_WATCHING -> "Continue Watching"
        UNFINISHED_SERIES -> "Unfinished series"
        YOUR_CHANNELS -> "Your channels"
        FAVORITES -> "Favorites"
        TOP_RATED -> "Top rated you haven't seen"
        NEW_FILMS -> "New films"
        BECAUSE_YOU_WATCHED -> "Because you watched"
        SPORTS_NOW -> "Games on now"
        TODAYS_PICK -> "Today's pick"
        RECENT_CHANNELS -> "Recent channels"
        FAVORITE_CHANNELS -> "Favorite channels"
        TRENDING_MOVIES -> "Trending movies"
        TRENDING_SHOWS -> "Trending shows"
        FEATURED_LISTS -> "Featured lists"
        COLLECTIONS -> "Collections"
        else -> "New episodes"
    }

    /**
     * Every known row once, in [saved]'s order: unknown ids and repeats dropped, a row the list
     * leaves out placed after the nearest default row before it that is there (else before the
     * nearest one after it), visible. Null [saved] is the default order, nothing hidden.
     * [known] is the rows this server has: [forServer] leaves Games on now out for a server
     * without the sports view. A row in [NEED_SERVER] is added only when [saved] names it.
     */
    fun resolve(saved: List<HomeRowPref>?, known: List<String> = DEFAULT): List<HomeRowPref> {
        var out = mutableListOf<HomeRowPref>()
        for (row in saved.orEmpty()) {
            if (row.id in known && out.none { it.id == row.id }) out += row
        }
        // A person who never chose, on a server whose default is an older one: today's order.
        if (isPreviousDefault(out)) {
            val named = out.map { it.id }.toSet()
            out = DEFAULT.filter { it in named }.map { HomeRowPref(it, hidden = false) }.toMutableList()
        }
        for ((i, id) in DEFAULT.withIndex()) {
            if (id !in known) continue
            if (id in NEED_SERVER && saved.orEmpty().none { it.id == id }) continue
            if (out.any { it.id == id }) continue
            val before = DEFAULT.subList(0, i).asReversed().firstNotNullOfOrNull { b -> out.indexOfFirst { it.id == b }.takeIf { it >= 0 } }
            val at = before?.plus(1)
                ?: DEFAULT.subList(i + 1, DEFAULT.size).firstNotNullOfOrNull { a -> out.indexOfFirst { it.id == a }.takeIf { it >= 0 } }
                ?: out.size
            out.add(at, HomeRowPref(id, hidden = false))
        }
        return out
    }

    /**
     * Whether [rows] are one of [PREVIOUS_DEFAULTS] with nothing hidden: the rows named, in that
     * order, none moved or hidden. A server leaves out the few rows it doesn't know (Games on now
     * without the sports view, Today's pick before it), so up to [PREVIOUS_DEFAULT_SLACK] may be missing.
     */
    fun isPreviousDefault(rows: List<HomeRowPref>): Boolean {
        if (rows.any { it.hidden }) return false
        val ids = rows.map { it.id }
        return PREVIOUS_DEFAULTS.any { d ->
            ids.size >= d.size - PREVIOUS_DEFAULT_SLACK && ids == d.filter { it in ids } && ids.all { it in d }
        }
    }

    /**
     * The rows a server has: every row, less Games on now without the sports view. For Settings
     * ([named], the server's own list), the newer rows only when that list names them.
     */
    fun forServer(sports: Boolean, named: Collection<String>? = null): List<String> =
        DEFAULT.filter { (sports || it != SPORTS_NOW) && (named == null || it !in NEWER || it in named) }

    /** The ids of the rows Home shows, in order. */
    fun visible(saved: List<HomeRowPref>?): List<String> = resolve(saved).filter { !it.hidden }.map { it.id }

    /** [rows] with [id] moved by [delta] places (-1 up, 1 down), stopping at the ends. */
    fun move(rows: List<HomeRowPref>, id: String, delta: Int): List<HomeRowPref> {
        val from = rows.indexOfFirst { it.id == id }
        if (from < 0) return rows
        val to = (from + delta).coerceIn(0, rows.lastIndex)
        if (to == from) return rows
        return rows.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    /**
     * What Settings sends after a change: the server's whole list, with Settings' rows ([edited], in
     * their new order and state) in the places Settings' rows held, and every row Settings doesn't
     * list (one this app doesn't know yet) left where it was, hidden or not. The server puts a row a
     * list leaves out back in, shown, so leaving one out would bring back a row the person hid on
     * another device.
     */
    fun merge(edited: List<HomeRowPref>, server: List<HomeRowPref>): List<HomeRowPref> {
        val ids = edited.map { it.id }.toSet()
        val next = edited.iterator()
        val seen = mutableSetOf<String>()
        val out = mutableListOf<HomeRowPref>()
        for (row in server) {
            if (!seen.add(row.id)) continue
            if (row.id in ids) { if (next.hasNext()) out += next.next() } else out += row
        }
        next.forEachRemaining { out += it }
        return out
    }

    /** [rows] with [id] shown or hidden. */
    fun setHidden(rows: List<HomeRowPref>, id: String, hidden: Boolean): List<HomeRowPref> =
        rows.map { if (it.id == id) it.copy(hidden = hidden) else it }
}
