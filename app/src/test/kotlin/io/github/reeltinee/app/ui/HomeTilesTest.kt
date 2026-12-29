package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.HomeTileLayout
import io.github.reeltinee.app.ui.screens.LiveTvPrefs
import io.github.reeltinee.app.ui.screens.liveTilePage
import io.github.reeltinee.app.ui.screens.MoveDirection
import io.github.reeltinee.app.ui.screens.TileKind
import io.github.reeltinee.app.ui.screens.TilePresence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTilesTest {
    @Test fun liveTileSelectsTheTvStartWhilePlayAndPhoneTapsWatch() {
        assertEquals(listOf("Guide", "Channels", "Last channel"), LiveTvPrefs.STARTS)
        assertEquals("Guide", liveTilePage(false, null, true))
        assertEquals("Guide", liveTilePage(false, "Guide", true))
        assertEquals("Channels", liveTilePage(false, "Channels", true))
        assertNull(liveTilePage(false, "Last channel", true))
        for (choice in LiveTvPrefs.STARTS) {
            assertNull(liveTilePage(false, choice, true, playKey = true))
            assertNull(liveTilePage(true, choice, true))
            assertEquals("Guide", liveTilePage(true, choice, false))
        }
        assertEquals("Guide", liveTilePage(false, "Last channel", false))
    }

    @Test fun tvAllSevenTilesMatchExact1080Plan() {
        val rects = HomeTileLayout.tvTiles(TilePresence())
        assertEquals(7, rects.size)
        val live = rects.getValue(TileKind.Live)
        assertEquals(72f, live.x, 0.01f); assertEquals(118f, live.y, 0.01f)
        assertEquals(968f, live.w, 0.01f); assertEquals(548f, live.h, 0.01f)

        val cont = rects.getValue(TileKind.Continue)
        assertEquals(1060f, cont.x, 0.01f); assertEquals(118f, cont.y, 0.01f)
        assertEquals(384f, cont.w, 0.01f); assertEquals(548f, cont.h, 0.01f)

        val sugg = rects.getValue(TileKind.Suggestions)
        assertEquals(1464f, sugg.x, 0.01f); assertEquals(118f, sugg.y, 0.01f)
        assertEquals(384f, sugg.w, 0.01f); assertEquals(548f, sugg.h, 0.01f)

        val movies = rects.getValue(TileKind.Movies)
        assertEquals(72f, movies.x, 0.01f); assertEquals(686f, movies.y, 0.01f)
        assertEquals(560f, movies.w, 0.01f); assertEquals(334f, movies.h, 0.01f)

        val shows = rects.getValue(TileKind.Shows)
        assertEquals(652f, shows.x, 0.01f); assertEquals(430f, shows.w, 0.01f)

        val saved = rects.getValue(TileKind.Saved)
        assertEquals(1102f, saved.x, 0.01f); assertEquals(400f, saved.w, 0.01f)

        val search = rects.getValue(TileKind.Search)
        assertEquals(1522f, search.x, 0.01f); assertEquals(326f, search.w, 0.01f)
        assertEquals(1848f, search.right, 0.01f)
    }

    @Test fun noLiveTvGivesTopRowEquallyToContinueAndSuggestions() {
        val rects = HomeTileLayout.tvTiles(TilePresence(live = false))
        assertFalse(TileKind.Live in rects)
        val cont = rects.getValue(TileKind.Continue)
        val sugg = rects.getValue(TileKind.Suggestions)
        assertEquals(72f, cont.x, 0.01f)
        assertEquals(878f, cont.w, 0.01f)
        assertEquals(970f, sugg.x, 0.01f)
        assertEquals(878f, sugg.w, 0.01f)
        assertEquals(1848f, sugg.right, 0.01f)
    }

    @Test fun noLibraryLetsLiveTvFillTopWithSavedAndSearchBelow() {
        val rects = HomeTileLayout.tvTiles(
            TilePresence(live = true, cont = false, suggestions = false, movies = false, shows = false, saved = true),
        )
        assertEquals(setOf(TileKind.Live, TileKind.Saved, TileKind.Search), rects.keys)
        val live = rects.getValue(TileKind.Live)
        assertEquals(72f, live.x, 0.01f)
        assertEquals(1776f, live.w, 0.01f)
        val saved = rects.getValue(TileKind.Saved)
        val search = rects.getValue(TileKind.Search)
        assertEquals(72f, saved.x, 0.01f)
        assertEquals(1848f, search.right, 0.01f)
        assertEquals(20f, search.x - saved.right, 0.01f)
    }

    @Test fun emptyContinueWatchingLetsSuggestionsTakeBothColumns() {
        val rects = HomeTileLayout.tvTiles(TilePresence(cont = false))
        assertFalse(TileKind.Continue in rects)
        val live = rects.getValue(TileKind.Live)
        val sugg = rects.getValue(TileKind.Suggestions)
        assertEquals(968f, live.w, 0.01f)
        assertEquals(1060f, sugg.x, 0.01f)
        assertEquals(788f, sugg.w, 0.01f)
        assertEquals(1848f, sugg.right, 0.01f)
    }

    @Test fun allRowsHiddenHidesSuggestionsAndExpandsContinue() {
        val rects = HomeTileLayout.tvTiles(TilePresence(suggestions = false))
        assertFalse(TileKind.Suggestions in rects)
        val cont = rects.getValue(TileKind.Continue)
        assertEquals(1060f, cont.x, 0.01f)
        assertEquals(788f, cont.w, 0.01f)
    }

    @Test fun phoneRowsExpandNeighborsWhenPlacesAreMissing() {
        val full = HomeTileLayout.phoneRows(TilePresence())
        assertEquals(4, full.size)
        assertEquals(listOf(TileKind.Live), full[0].tiles.map { it.first })
        assertEquals(listOf(TileKind.Continue, TileKind.Suggestions), full[1].tiles.map { it.first })
        assertEquals(listOf(TileKind.Movies, TileKind.Shows), full[2].tiles.map { it.first })
        assertEquals(listOf(TileKind.Saved, TileKind.Search), full[3].tiles.map { it.first })

        // Empty Continue watching -> Suggestions takes full row width.
        val noCont = HomeTileLayout.phoneRows(TilePresence(cont = false))
        assertEquals(listOf(TileKind.Suggestions to 1f), noCont[1].tiles)

        // No library -> Live TV on top, Saved + Search under it (2 rows total).
        val noLib = HomeTileLayout.phoneRows(
            TilePresence(live = true, cont = false, suggestions = false, movies = false, shows = false, saved = true),
        )
        assertEquals(2, noLib.size)
        assertEquals(listOf(TileKind.Live), noLib[0].tiles.map { it.first })
        assertEquals(listOf(TileKind.Saved, TileKind.Search), noLib[1].tiles.map { it.first })
    }

    @Test fun omitIncompleteLibraryCounts() {
        assertEquals(null, HomeTileLayout.countLine(40, "movie", "movies", more = true))
        assertEquals("40 movies", HomeTileLayout.countLine(40, "movie", "movies"))
    }

    @Test fun searchSubtitleReflectsAvailablePlaces() {
        assertEquals("Movies, shows and channels", HomeTileLayout.searchSubtitle(hasLive = true, hasLibrary = true))
        assertEquals("Movies and shows", HomeTileLayout.searchSubtitle(hasLive = false, hasLibrary = true))
        assertEquals("Channels", HomeTileLayout.searchSubtitle(hasLive = true, hasLibrary = false))
    }

    @Test fun talkBackDescriptionsIncludeTileContentAndErrors() {
        assertEquals(
            "Live TV, Midnight Noir, Detour",
            HomeTileLayout.tileDescription(TileKind.Live, channelName = "Midnight Noir", programTitle = "Detour"),
        )
        assertEquals(
            "Suggestions, 3 new for you",
            HomeTileLayout.tileDescription(TileKind.Suggestions, readyUnseen = 3),
        )
        assertEquals(
            "Movies, 8 movies",
            HomeTileLayout.tileDescription(TileKind.Movies, countLabel = "8 movies"),
        )
        assertEquals(
            "Movies, couldn't load, press to try again",
            HomeTileLayout.tileDescription(TileKind.Movies, failed = true),
        )
        assertTrue(HomeTileLayout.tileDescription(TileKind.Search, searchLine = "Movies, shows and channels", failed = true).startsWith("Search"))
    }

    @Test fun tvSpatialNavigationMovesBetweenAllSevenTilesWithoutGettingStuck() {
        val rects = HomeTileLayout.tvTiles(TilePresence())
        assertEquals(TileKind.Continue, HomeTileLayout.nearestTile(rects, TileKind.Live, MoveDirection.Right))
        assertEquals(TileKind.Suggestions, HomeTileLayout.nearestTile(rects, TileKind.Continue, MoveDirection.Right))
        assertNull(HomeTileLayout.nearestTile(rects, TileKind.Suggestions, MoveDirection.Right))
        assertNull(HomeTileLayout.nearestTile(rects, TileKind.Live, MoveDirection.Up))
        assertEquals(TileKind.Movies, HomeTileLayout.nearestTile(rects, TileKind.Live, MoveDirection.Down))
        assertEquals(TileKind.Saved, HomeTileLayout.nearestTile(rects, TileKind.Continue, MoveDirection.Down))
        assertEquals(TileKind.Search, HomeTileLayout.nearestTile(rects, TileKind.Suggestions, MoveDirection.Down))
        assertEquals(TileKind.Live, HomeTileLayout.nearestTile(rects, TileKind.Movies, MoveDirection.Up))
        assertEquals(TileKind.Live, HomeTileLayout.nearestTile(rects, TileKind.Shows, MoveDirection.Up))
        assertEquals(TileKind.Continue, HomeTileLayout.nearestTile(rects, TileKind.Saved, MoveDirection.Up))
        assertEquals(TileKind.Suggestions, HomeTileLayout.nearestTile(rects, TileKind.Search, MoveDirection.Up))
    }
}
