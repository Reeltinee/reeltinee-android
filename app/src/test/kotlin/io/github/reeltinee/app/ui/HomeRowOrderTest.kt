package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.HomeRowPref
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.HomeRowOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeRowOrderTest {
    private val defaultIds = listOf(
        "continue_watching", "unfinished_series", "your_channels", "sports_now", "favorites", "top_rated", "new_films", "new_episodes",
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
            listOf("new_films", "new_episodes", "because_you_watched", "continue_watching", "unfinished_series", "your_channels", "sports_now", "favorites", "top_rated"),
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
        val down = HomeRowOrder.move(rows, "continue_watching", 1)
        assertEquals(listOf("unfinished_series", "continue_watching", "your_channels"), ids(down).take(3))
        val up = HomeRowOrder.move(down, "continue_watching", -1)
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
        assertEquals("because_you_watched", HomeRowOrder.DEFAULT.last())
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
}
