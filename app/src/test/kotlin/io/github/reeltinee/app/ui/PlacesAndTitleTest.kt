package io.github.reeltinee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.reeltinee.app.ThemeChoice
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LandingGenre
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.api.ReadyNote
import io.github.reeltinee.app.contrast
import io.github.reeltinee.app.ui.screens.HomeRowOrder
import io.github.reeltinee.app.ui.screens.LibrarySort
import io.github.reeltinee.app.ui.screens.LibraryWallModel
import io.github.reeltinee.app.ui.screens.SavedModel
import io.github.reeltinee.app.ui.screens.TitleTint
import io.github.reeltinee.app.ui.screens.buildSuggestionEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure model tests for places' pages (Movies, Shows, Suggestions, Saved) and title artwork tinting. */
class PlacesAndTitleTest {
    private fun ratio(fg: Color, bg: Color): Double =
        contrast(fg.toArgb().toLong() and 0xFFFFFFFFL, bg.toArgb().toLong() and 0xFFFFFFFFL)

    @Test fun libraryTabsStartWithAllThenTopGenresThenStreamAndCollections() {
        val genres = listOf(
            LandingGenre("Comedy", 2),
            LandingGenre("Drama", 9),
            LandingGenre("Mystery", 5),
        )
        val tabs = LibraryWallModel.tabs(genres, hasStreamNow = true, hasCollections = true)
        assertEquals(
            listOf("All", "Drama", "Mystery", "Comedy", "Stream now", "Collections"),
            tabs.map { it.label },
        )
        assertEquals("Drama", LibraryWallModel.genreForTab("genre:Drama"))
        assertEquals(null, LibraryWallModel.genreForTab(LibraryWallModel.TAB_ALL))
    }

    @Test fun libraryFiltersBySavedAndDecadeAndCountsActiveFilters() {
        val items = listOf(
            LibraryItem("m1", "movie", "A", year = 2024),
            LibraryItem("m2", "movie", "B", year = 2019),
            LibraryItem("m3", "movie", "C", year = 2021),
        )
        assertEquals(listOf(2020, 2010), LibraryWallModel.decades(items))
        assertEquals(
            listOf("m1"),
            LibraryWallModel.applyFilters(items, savedRefs = setOf("m1", "m2"), savedOnly = true, decade = 2020).map { it.ref },
        )
        assertEquals(0, LibraryWallModel.activeFilterCount(LibrarySort.Title, savedOnly = false, decade = null))
        assertEquals(3, LibraryWallModel.activeFilterCount(LibrarySort.Rating, savedOnly = true, decade = 2020))
    }

    @Test fun aShortOrEmptyPageDoesNotFetchAgainAtRest() {
        assertFalse(LibraryWallModel.nearEnd(false, 0, 1))
        assertFalse(LibraryWallModel.nearEnd(false, 59, 60))
        assertFalse(LibraryWallModel.nearEnd(true, null, 0))
        assertFalse(LibraryWallModel.nearEnd(true, 20, 60))
        assertTrue(LibraryWallModel.nearEnd(true, 52, 60))
        val old = LibraryItem("m", "movie", "A classic", year = 1969)
        assertEquals(listOf(0), LibraryWallModel.decades(listOf(old)))
        assertEquals(listOf(old), LibraryWallModel.applyFilters(listOf(old), emptySet(), false, 0))
    }

    @Test fun savedPagesRestoreTheTitleStackWithoutReopeningPlayback() {
        val pages = listOf(Route.Collection("c", "A collection"), Route.Detail("s"))
        val playing = Route.Player(Play.Title("e", "Episode", null, 5000L))
        assertEquals(pages, restoredPages(savedPages(pages + playing)))
        assertEquals(emptyList<Route>(), restoredPages(savedPages(listOf(playing))))
    }

    @Test fun savedAlwaysIncludesRecordings() {
        assertEquals(listOf("Movies and shows", "Channels", "Recordings"), SavedModel.tabs.map { it.label })
    }

    @Test fun suggestionEntriesFollowHomeRowOrderAndDeduplicateWithEarliestReason() {
        val ready = LibraryItem("m1", "movie", "Long Light", ready = ReadyNote("n1", "requested", "Just arrived"))
        val m1 = LibraryItem("m1", "movie", "Long Light")
        val m2 = LibraryItem("m2", "movie", "Saltmarsh")
        val home = HomeRows(
            listOf(
                HomeRow("ready_for_you", "Ready for you", listOf(ready)),
                HomeRow("new_films", "New films", listOf(m1, m2)),
                HomeRow("because_you_watched", "Because you watched Starfall", listOf(m2)),
            ),
        )
        val landing = LibraryLanding(collections = listOf(LibraryCollection("col-1", "Lighthouse Stories", count = 3)))
        val order = listOf(HomeRowOrder.READY_FOR_YOU, HomeRowOrder.NEW_FILMS, HomeRowOrder.COLLECTIONS)
        val entries = buildSuggestionEntries(home, landing, order, dismissed = emptySet())
        assertEquals(listOf("Just arrived", "New movie", "Collection"), entries.map { it.why })
        assertEquals(listOf("m1", "m2", "col-1"), entries.map { it.item.ref })

        val reversed = buildSuggestionEntries(home, landing, order.reversed(), emptySet())
        assertEquals("n1", reversed.single { it.item.ref == "m1" }.readyItem?.ready?.id)

        // Dismissing the Ready notice removes it from Ready so New films becomes m1's reason.
        val afterDismiss = buildSuggestionEntries(home, landing, order, dismissed = setOf("n1"))
        assertEquals(listOf("New movie", "New movie", "Collection"), afterDismiss.map { it.why })
    }

    @Test fun titleTintAlwaysMeetsSevenToOneContrastForCreamText() {
        val testSwatches = listOf(
            0xFFFFEB3B.toInt(), // bright yellow
            0xFFE53935.toInt(), // vivid red
            0xFF29B6F6.toInt(), // sky blue
            0xFF66BB6A.toInt(), // light green
            0xFFFFFFFF.toInt(), // pure white
            0xFF000000.toInt(), // pure black
            0xFF7B1FA2.toInt(), // rich purple
        )
        for (choice in ThemeChoice.entries) {
            val brand = brandFor(choice)
            for (swatch in testSwatches) {
                val pixels = IntArray(16) { swatch }
                val ground = TitleTint.extractFromPixels(pixels, brand.surface, brand.text, 7.0)
                val r = ratio(brand.text, ground)
                assertTrue("${choice.name} swatch=${swatch.toUInt().toString(16)} ratio=%.2f".format(r), r >= 7.0)
            }
        }
        // Distinct poster hues yield distinct tinted grounds.
        val redGround = TitleTint.extractFromPixels(IntArray(16) { 0xFFD32F2F.toInt() }, ColorTiles.surface, ColorTiles.text, 7.0)
        val blueGround = TitleTint.extractFromPixels(IntArray(16) { 0xFF1976D2.toInt() }, ColorTiles.surface, ColorTiles.text, 7.0)
        assertNotEquals(redGround, blueGround)
    }

    @Test fun titleFactsFormatsMovieShowAndOmitsMissingFields() {
        assertEquals(
            "2024 · 1 h 47 min · Drama · Ana Ruiz · IMDb 7.8",
            TitleFacts.of(2024, runtimeSeconds = 107 * 60L, genres = listOf("Drama"), director = "Ana Ruiz", imdb = 7.8),
        )
        assertEquals(
            "2023 · 6 episodes · Drama, Mystery",
            TitleFacts.of(2023, episodeCount = 6, genres = listOf("Drama", "Mystery", "Thriller")),
        )
        assertEquals(null, TitleFacts.of(null))
    }
}
