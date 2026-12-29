package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.TileKind
import io.github.reeltinee.app.ui.screens.TilePresence
import io.github.reeltinee.app.ui.screens.firstName
import io.github.reeltinee.app.ui.screens.liveParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Navigation places, the phone dock, legacy addresses, and Live TV tabs.
 */
class TabsTest {
    @Test fun thePhoneDockIsHomeLiveMoviesShowsSavedSearchAndDropsMissingPlaces() {
        assertEquals(listOf("Home", "Live TV", "Movies", "Shows", "Saved", "Search"), DOCK.map { it.label })
        assertEquals(
            listOf(Section.Home, Section.Movies, Section.Shows, Section.Saved, Section.Search),
            dockItems(TilePresence(live = false)),
        )
        assertEquals(
            listOf(Section.Home, Section.Live, Section.Saved, Section.Search),
            dockItems(TilePresence(live = true, cont = false, suggestions = false, movies = false, shows = false, saved = true)),
        )
    }

    @Test fun oldAddressesLandWhereTheirPlaceMoved() {
        assertEquals(Section.Movies to null, sectionFor("Library"))
        assertEquals(Section.Live to "Sports", sectionFor("Sports"))
        assertEquals(Section.Saved to null, sectionFor("Favorites"))
        assertEquals(Section.Shows to null, sectionFor("Shows"))
        assertEquals(Section.Settings to null, sectionFor("Settings"))
        assertEquals(Section.Home to null, sectionFor("People"))
        assertEquals(Section.Home to null, sectionFor(null))
    }

    @Test fun everyTileMapsToItsPlaceAndBack() {
        for (tile in TileKind.entries) {
            assertEquals(tile, tileOf(sectionOf(tile)))
        }
        assertNull(tileOf(Section.Home))
        assertNull(tileOf(Section.Settings))
    }

    @Test fun dockSlideDirectionReflectsDockOrder() {
        assertEquals(1, dockSlideDirection(Section.Movies, Section.Shows))
        assertEquals(-1, dockSlideDirection(Section.Search, Section.Movies))
        assertEquals(0, dockSlideDirection(Section.Home, Section.Movies))
        assertEquals(0, dockSlideDirection(Section.Movies, Section.Movies))
    }

    @Test fun liveTvHoldsSportsBesideTheGuideAndRecordings() {
        for (sports in listOf(true, false)) {
            val watching = listOf("Channels", "Guide") + (if (sports) listOf("Sports") else emptyList()) + "Recordings"
            assertEquals(watching, liveParts(sports, recordings = null))
            assertEquals(watching, liveParts(sports, recordings = true))
            assertEquals(watching - "Recordings", liveParts(sports, recordings = false))
        }
    }

    @Test fun theBarShowsThePersonsFirstName() {
        assertEquals("Alex", firstName("Alex Morgan"))
        assertEquals("Morgan", firstName("  Morgan "))
        assertEquals("Someone", firstName("Someone"))
    }
}
