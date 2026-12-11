package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.ui.screens.FAVORITES_ON_HOME
import io.github.reeltinee.app.ui.screens.FavoritesModel
import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's Favorites row and See all, the Favorites page's chips, and Home's library rows (reeltinee-ios issue 212). */
class FavoritesModelTest {
    private fun film(n: Int) = LibraryItem(ref = "m$n", kind = "movie", title = "Film $n")

    @Test fun homeShowsAboutEightThenSeeAll() {
        assertEquals(8, FAVORITES_ON_HOME)
        val (row, seeAll) = FavoritesModel.homeRow((1..20).map(::film))
        assertEquals((1..8).map { "m$it" }, row.map { it.ref })
        assertEquals(true, seeAll)
        // A few: all of them, and See all still opens the page with Films and Shows.
        assertEquals(3 to true, FavoritesModel.homeRow((1..3).map(::film)).let { it.first.size to it.second })
        // None: no row at all.
        assertEquals(emptyList<LibraryItem>() to false, FavoritesModel.homeRow(emptyList()))
    }

    @Test fun thePageOpensOnFilmsUnlessThereAreOnlyShows() {
        assertEquals("movie", FavoritesModel.part(null, 4, 2))
        assertEquals("series", FavoritesModel.part(null, 0, 2))
        assertEquals("movie", FavoritesModel.part(null, 0, 0))
        assertEquals("series", FavoritesModel.part("series", 4, 2))
        assertEquals("movie", FavoritesModel.part("bogus", 4, 2))
    }

    @Test fun homesLibraryRowsComeFromTheLanding() {
        val landing = LibraryLanding(
            streamNow = listOf(
                HomeRow("stream_top_rated", "Top rated to stream", listOf(film(1))),
                HomeRow("stream_source_1", "Holiday Classics", listOf(film(2))),
                HomeRow("stream_source_2", "Empty list"),
                HomeRow("stream_genre_3", "Comedy", listOf(film(3))),
            ),
            collections = listOf(
                LibraryCollection("c1", "Lighthouse Stories", count = 3),
                LibraryCollection("c1", "Lighthouse Stories again"),
                LibraryCollection("c2", "Nothing yet", count = 0),
                LibraryCollection("c3", "Unknown count"),
            ),
        )
        assertEquals(listOf("Holiday Classics"), FavoritesModel.featuredLists(landing).map { it.title })
        assertEquals(listOf("c1", "c3"), FavoritesModel.collections(landing).map { it.ref })
        assertEquals(emptyList<HomeRow>(), FavoritesModel.featuredLists(null))
        assertEquals(emptyList<LibraryCollection>(), FavoritesModel.collections(LibraryLanding()))
    }
}
