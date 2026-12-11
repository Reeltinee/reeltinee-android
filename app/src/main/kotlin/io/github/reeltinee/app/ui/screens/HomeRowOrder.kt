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

    /** Every row Home has, in the order it shows them when the person chose nothing. */
    val DEFAULT: List<String> = listOf(
        CONTINUE_WATCHING, RECENT_CHANNELS, FAVORITE_CHANNELS, TRENDING_MOVIES, TRENDING_SHOWS, READY_FOR_YOU, UNFINISHED_SERIES, YOUR_CHANNELS, SPORTS_NOW, FAVORITES, TOP_RATED, NEW_FILMS, NEW_EPISODES,
        BECAUSE_YOU_WATCHED, TODAYS_PICK,
    )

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
        val out = mutableListOf<HomeRowPref>()
        for (row in saved.orEmpty()) {
            if (row.id in known && out.none { it.id == row.id }) out += row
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

    /** The rows a server has: every row, less Games on now without the sports view. */
    fun forServer(sports: Boolean): List<String> = if (sports) DEFAULT else DEFAULT - SPORTS_NOW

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
