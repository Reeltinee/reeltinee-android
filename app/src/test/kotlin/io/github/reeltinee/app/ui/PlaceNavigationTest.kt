package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.HomeTileLayout
import io.github.reeltinee.app.ui.screens.LibrarySort
import io.github.reeltinee.app.ui.screens.LibraryWallModel
import io.github.reeltinee.app.ui.screens.TileKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Assert.assertTrue

class PlaceNavigationTest {
    @Test fun replacingPlaybackLeavesOnlyTheOriginalPageOnBackOrMinimize() {
        val channel = io.github.reeltinee.app.api.Channel("a", title = "A")
        val original = Route.Favorites(null)
        val routes = mutableListOf<Route>(original)
        routes.openRoute(Route.Player(Play.Live(channel, listOf(channel))))
        routes.openRoute(Route.Player(Play.Live(channel.copy(ref = "b"), listOf(channel))))
        assertEquals(2, routes.size)
        routes.openRoute(Route.Player(Play.Title("r", "Recording", null, 0)))
        routes.removeAt(routes.lastIndex)
        assertEquals(listOf(original), routes)
    }

    @Test fun backDuringCloseFinishesAtHome() {
        assertEquals(BackAction.PopRoute, resolveBackAction(true, true, false))
        assertEquals(BackAction.ClosePlace, resolveBackAction(false, true, false))
        assertEquals(BackAction.FinishClosingPlace, resolveBackAction(false, true, true))
        assertEquals(BackAction.ExitApp, resolveBackAction(false, false, false))
    }

    @Test fun aMissingTileRestoresToTheFirstVisibleTile() {
        val visible = setOf(TileKind.Movies, TileKind.Search)
        for (missing in listOf(TileKind.Live, TileKind.Continue)) {
            assertEquals(TileKind.Movies, HomeTileLayout.resolveFocusTarget(missing, visible, visible.first()))
        }
        assertEquals(TileKind.Search, HomeTileLayout.resolveFocusTarget(TileKind.Search, visible, visible.first()))
        assertEquals("settings", HomeTileLayout.resolveFocusTarget("settings", visible, visible.first()))
    }

    @Test fun upcomingAndCollectionsFollowTheKinds() {
        val tabs = LibraryWallModel.tabs(emptyList(), true, true, true)
        assertEquals(listOf("All", "Stream now", "Coming soon", "Collections"), tabs.map { it.label })
        assertEquals(1, LibraryWallModel.activeFilterCount(LibrarySort.Title, false, null, true))
    }

    @Test fun aTouchWindowUsesItsShapeAndSize() {
        assertEquals(LayoutPlan.TallTablet, layoutPlanFor(false, 800, 1200))
        assertEquals(LayoutPlan.Tv, layoutPlanFor(false, 1200, 800))
        assertEquals(LayoutPlan.CompactPhone, layoutPlanFor(false, 390, 844))
        assertEquals(LayoutPlan.CompactPhone, layoutPlanFor(false, 844, 390))
    }

    @Test fun interactiveBackStartsAtTheCurrentFrameForBothSprings() {
        for (distance in listOf(0.45f, 0.5f)) {
            assertEquals(0.12f, backProgress(0.12f, 0f, distance), 0.001f)
            assertTrue(backProgress(0.12f, 0.5f, distance) < 0.12f)
        }
    }
}
