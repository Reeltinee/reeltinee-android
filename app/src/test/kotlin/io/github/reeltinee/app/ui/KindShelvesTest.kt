package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.ui.screens.kindShelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Films and Shows tabs' first rows (issue 176): Trending now, Top rated and Because you watched of that kind, with counts. */
class KindShelvesTest {
    private fun film(ref: String) = LibraryItem(ref = ref, kind = "movie", title = ref)
    private fun show(ref: String) = LibraryItem(ref = ref, kind = "series", title = ref)

    private val home = HomeRows(listOf(
        HomeRow("shelf_aio_trending_movie", "Trending movies", listOf(film("m1"), film("m2"), film("m1"))),
        HomeRow("shelf_aio_trending_series", "Trending series", listOf(show("s1"))),
        HomeRow("because_you_watched", "Because you watched Heat", listOf(film("m3"), film("m4")), because = film("heat")),
        HomeRow("because_you_watched_2", "Because you watched Lost", listOf(show("s2")), because = show("lost")),
        HomeRow("because_you_watched_3", "Because you watched Empty", emptyList(), because = film("empty")),
    ))

    @Test fun filmsGetTheirTrendingTopRatedAndBecauseRowsWithCounts() {
        val rows = kindShelves(home, "movie", listOf(film("t1"), film("t2"), film("t3")))
        assertEquals(listOf("Trending now", "Top rated", "Because you watched Heat"), rows.map { it.title })
        assertEquals(listOf(2, 3, 2), rows.map { it.count })
        assertEquals(listOf("m1", "m2"), rows[0].items.map { it.ref })
    }

    @Test fun showsGetTheirsAndRowsWithNothingAreLeftOut() {
        val rows = kindShelves(home, "series", emptyList())
        assertEquals(listOf("Trending now", "Because you watched Lost"), rows.map { it.title })
        assertEquals(listOf(1, 1), rows.map { it.count })
        // No Home (an older or slow server): only Top rated.
        assertEquals(listOf("Top rated"), kindShelves(null, "series", listOf(show("x"))).map { it.title })
        assertTrue(kindShelves(null, "movie", emptyList()).isEmpty())
    }
}
