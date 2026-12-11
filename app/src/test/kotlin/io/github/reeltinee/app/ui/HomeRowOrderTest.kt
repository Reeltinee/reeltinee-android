package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.HomeRowPref
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.HomeRowOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class HomeRowOrderTest {
    private val defaultIds = listOf(
        "continue_watching", "ready_for_you", "unfinished_series", "your_channels", "sports_now", "favorites", "top_rated", "new_films", "new_episodes",
        "because_you_watched",
    )

    private fun ids(rows: List<HomeRowPref>) = rows.map { it.id }

    @Test fun anOlderServerSendsNoRowsSoHomeKeepsItsOrderAndHidesNothing() {
        val prefs = ReeltineeClient.json.decodeFromString(Preferences.serializer(), """{"audio_language":"en"}""")
        assertNull(prefs.homeRows)
        assertEquals(defaultIds, HomeRowOrder.visible(prefs.homeRows))
        assertEquals(defaultIds, ids(HomeRowOrder.resolve(null)))
        assertEquals(emptyList<HomeRowPref>(), HomeRowOrder.resolve(null).filter { it.hidden })
    }

    @Test fun decodesTheServersRowsInOrderWithHidden() {
        val prefs = ReeltineeClient.json.decodeFromString(
            Preferences.serializer(),
            """{"skip_seconds":10,"home_rows":[{"id":"favorites","hidden":true},{"id":"new_films"}]}""",
        )
        assertEquals(listOf(HomeRowPref("favorites", true), HomeRowPref("new_films", false)), prefs.homeRows)
    }

    @Test fun unknownIdsAndRepeatsAreIgnored() {
        val saved = listOf(HomeRowPref("mystery"), HomeRowPref("new_films"), HomeRowPref("new_films", true), HomeRowPref("favorites"))
        val out = HomeRowOrder.resolve(saved)
        assertEquals(defaultIds.size, out.size)
        assertEquals(false, out.first { it.id == "new_films" }.hidden)
        assertEquals(listOf("new_films", "favorites"), ids(out).filter { it == "new_films" || it == "favorites" })
    }

    @Test fun aRowTheListLeavesOutKeepsItsDefaultPlaceAndIsShown() {
        // top_rated is missing: it follows favorites, its nearest default neighbor before it.
        val saved = defaultIds.filter { it != "top_rated" }.reversed().map { HomeRowPref(it) }
        val out = ids(HomeRowOrder.resolve(saved))
        assertEquals(out.indexOf("favorites") + 1, out.indexOf("top_rated"))
        // Rows missing from a short list are placed as the server places them, each shown.
        val short = HomeRowOrder.resolve(listOf(HomeRowPref("new_films"), HomeRowPref("favorites", true)))
        assertEquals(
            listOf("new_films", "new_episodes", "because_you_watched", "continue_watching", "ready_for_you", "unfinished_series", "your_channels", "sports_now", "favorites", "top_rated"),
            ids(short),
        )
        assertEquals(listOf("favorites"), short.filter { it.hidden }.map { it.id })
    }

    @Test fun hiddenRowsLeaveHomeAndTheOrderIsKept() {
        val saved = listOf(HomeRowPref("new_films"), HomeRowPref("continue_watching", true), HomeRowPref("favorites"))
        val shown = HomeRowOrder.visible(saved)
        assertEquals("new_films", shown.first())
        assertEquals(false, "continue_watching" in shown)
        assertEquals(defaultIds.size - 1, shown.size)
    }

    @Test fun moveUpAndDownStopAtTheEnds() {
        val rows = HomeRowOrder.resolve(null)
        assertEquals(rows, HomeRowOrder.move(rows, "continue_watching", -1))
        assertEquals(rows, HomeRowOrder.move(rows, "because_you_watched", 1))
        assertEquals(rows, HomeRowOrder.move(rows, "nope", 1))
        val down = HomeRowOrder.move(rows, "ready_for_you", 1)
        assertEquals(listOf("continue_watching", "unfinished_series", "ready_for_you", "your_channels"), ids(down).take(4))
        val up = HomeRowOrder.move(down, "ready_for_you", -1)
        assertEquals(rows, up)
    }

    @Test fun showingAndHidingOneRowChangesOnlyThatRow() {
        val rows = HomeRowOrder.resolve(null)
        val hidden = HomeRowOrder.setHidden(rows, "top_rated", true)
        assertEquals(ids(rows), ids(hidden))
        assertEquals(listOf("top_rated"), hidden.filter { it.hidden }.map { it.id })
        assertEquals(rows, HomeRowOrder.setHidden(hidden, "top_rated", false))
    }

    @Test fun becauseYouWatchedIsLastByDefaultAndAnOlderServerStillShowsIt() {
        assertEquals(listOf("because_you_watched", "todays_pick"), HomeRowOrder.DEFAULT.takeLast(2))
        assertEquals("Because you watched", HomeRowOrder.label("because_you_watched"))
        // A saved list from a server that predates the row: it lands last, shown.
        val saved = defaultIds.filter { it != "because_you_watched" }.map { HomeRowPref(it) }
        val out = HomeRowOrder.resolve(saved)
        assertEquals("because_you_watched", out.last().id)
        assertEquals(false, out.last().hidden)
        // Hidden and moved, as any row.
        val hidden = HomeRowOrder.setHidden(out, "because_you_watched", true)
        assertEquals(false, "because_you_watched" in HomeRowOrder.visible(hidden))
        assertEquals("because_you_watched", HomeRowOrder.move(out, "because_you_watched", -1)[out.size - 2].id)
    }

    /** Games on now follows Your channels (server 1.17.0), and a server without the sports view never lists it. */
    @Test fun gamesOnNowFollowsYourChannelsOnlyWithTheSportsView() {
        assertEquals("Games on now", HomeRowOrder.label("sports_now"))
        val withSports = ids(HomeRowOrder.resolve(null, HomeRowOrder.forServer(true)))
        assertEquals(withSports.indexOf("your_channels") + 1, withSports.indexOf("sports_now"))
        val without = ids(HomeRowOrder.resolve(listOf(HomeRowPref("sports_now"), HomeRowPref("favorites")), HomeRowOrder.forServer(false)))
        assertEquals(defaultIds.size - 1, without.size)
        assertEquals(false, "sports_now" in without)
        // A saved list from before the row: it takes its place after Your channels, shown.
        val old = HomeRowOrder.resolve(listOf(HomeRowPref("your_channels"), HomeRowPref("favorites", true)))
        assertEquals(listOf("your_channels", "sports_now", "favorites"), ids(old).filter { it in setOf("your_channels", "sports_now", "favorites") })
        assertEquals(false, old.first { it.id == "sports_now" }.hidden)
    }

    /** Today's pick (server 1.17.0): listed only when the server's list names it, last by default. */
    @Test fun todaysPickNeedsAServerThatListsIt() {
        assertEquals("Today's pick", HomeRowOrder.label("todays_pick"))
        assertFalse("todays_pick" in ids(HomeRowOrder.resolve(null)))
        assertFalse("todays_pick" in ids(HomeRowOrder.resolve(listOf(HomeRowPref("favorites")))))
        val listed = HomeRowOrder.resolve(defaultIds.map { HomeRowPref(it) } + HomeRowPref("todays_pick"))
        assertEquals("todays_pick", listed.last().id)
        assertEquals(false, "todays_pick" in HomeRowOrder.visible(HomeRowOrder.setHidden(listed, "todays_pick", true)))
    }

    /** Settings' change goes back with every row the server listed, each in its place. */
    @Test fun mergeKeepsRowsSettingsDoesNotList() {
        val server = listOf(HomeRowPref("continue_watching"), HomeRowPref("future_row", true), HomeRowPref("favorites"), HomeRowPref("todays_pick", true))
        val shown = HomeRowOrder.resolve(server)
        val moved = HomeRowOrder.move(shown, "favorites", -1)
        val sent = HomeRowOrder.merge(moved, server)
        assertEquals(HomeRowPref("future_row", true), sent[1])
        assertEquals(moved, sent.filter { it.id != "future_row" })
        assertEquals(setOf("future_row", "todays_pick"), sent.filter { it.hidden }.map { it.id }.toSet())
    }

    /**
     * The channel and trending rows (issue 176, server PR 467): straight after Continue Watching on a
     * server whose list names them, never on one that doesn't (it would drop a person's choice of
     * them), labeled in American English, and hidden and moved like any row.
     */
    @Test fun channelAndTrendingRowsNeedAServerThatKnowsThem() {
        val four = listOf("recent_channels", "favorite_channels", "trending_movies", "trending_shows")
        assertEquals(listOf("Recent channels", "Favorite channels", "Trending movies", "Trending shows"), four.map(HomeRowOrder::label))
        assertEquals(four, HomeRowOrder.DEFAULT.subList(1, 5))
        assertEquals(emptyList<String>(), ids(HomeRowOrder.resolve(null)).filter { it in four })
        assertEquals(emptyList<String>(), ids(HomeRowOrder.resolve(defaultIds.map { HomeRowPref(it) })).filter { it in four })
        // The server's own list: its default order, the four after Continue Watching and Ready for you after them.
        val server = HomeRowOrder.DEFAULT.map { HomeRowPref(it) }
        val shown = HomeRowOrder.visible(server)
        assertEquals(listOf("continue_watching") + four + "ready_for_you", shown.take(6))
        assertEquals("favorites", shown[shown.indexOf("sports_now") + 1])
        // Hidden and moved, and the server's list round-trips with every id in its place.
        val hidden = HomeRowOrder.setHidden(HomeRowOrder.resolve(server), "favorite_channels", true)
        assertFalse("favorite_channels" in HomeRowOrder.visible(hidden))
        val moved = HomeRowOrder.move(hidden, "trending_shows", -1)
        assertEquals(listOf("recent_channels", "favorite_channels", "trending_shows", "trending_movies"), ids(moved).subList(1, 5))
        assertEquals(moved, HomeRowOrder.merge(moved, server))
        // A server list that names only some of them keeps those, in their places.
        val some = HomeRowOrder.resolve(listOf(HomeRowPref("continue_watching"), HomeRowPref("trending_movies", true)))
        assertEquals(listOf("trending_movies"), ids(some).filter { it in four })
        assertEquals(1, ids(some).indexOf("trending_movies"))
    }

    @Test fun readyForYouFollowsTheNewRowsByDefaultAndIsHideableAndMovableLikeAnyRow() {
        // Second on a server without the channel and trending rows; after them on one that lists them.
        assertEquals(listOf("continue_watching", "ready_for_you"), HomeRowOrder.visible(null).take(2))
        assertEquals(HomeRowOrder.DEFAULT.indexOf("trending_shows") + 1, HomeRowOrder.DEFAULT.indexOf("ready_for_you"))
        assertEquals("Ready for you", HomeRowOrder.label("ready_for_you"))
        val prefs = ReeltineeClient.json.decodeFromString(
            Preferences.serializer(),
            """{"home_rows":[{"id":"favorites"},{"id":"ready_for_you","hidden":true},{"id":"continue_watching"}]}""",
        )
        val out = HomeRowOrder.resolve(prefs.homeRows)
        val named = listOf("favorites", "ready_for_you", "continue_watching")
        assertEquals(named, ids(out).filter { it in named })
        assertEquals(false, "ready_for_you" in HomeRowOrder.visible(prefs.homeRows))
        // A list saved before the row existed: it lands just after Continue Watching, shown.
        val saved = defaultIds.filter { it != "ready_for_you" }.reversed().map { HomeRowPref(it) }
        val older = ids(HomeRowOrder.resolve(saved))
        assertEquals(older.indexOf("continue_watching") + 1, older.indexOf("ready_for_you"))
        assertEquals(true, "ready_for_you" in HomeRowOrder.visible(saved))
        // Moved and shown again, as any row.
        val moved = HomeRowOrder.move(HomeRowOrder.resolve(null), "ready_for_you", -1)
        assertEquals(listOf("ready_for_you", "continue_watching"), ids(moved).take(2))
        assertEquals(true, "ready_for_you" in HomeRowOrder.visible(HomeRowOrder.setHidden(out, "ready_for_you", false)))
    }
}
