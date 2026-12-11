package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.firstName
import io.github.reeltinee.app.ui.screens.liveParts
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The top bar modeled on Fjord (owner, 2026-12-11, reeltinee-ios issue 212): Home, Live TV, Movies
 * and Shows in the pill (a phone's tabs), Search and Settings on their own; Sports in Live TV.
 */
class TabsTest {
    @Test fun thePillIsHomeLiveTvMoviesShowsThenSearchAndSettings() {
        assertEquals(listOf("Home", "Live TV", "Movies", "Shows"), PILL.map { it.label })
        assertEquals(listOf("Home", "Live TV", "Movies", "Shows", "Search", "Settings"), Section.entries.map { it.label })
    }

    @Test fun oldAddressesLandWhereTheirPlaceMoved() {
        assertEquals(Section.Movies to null, sectionFor("Library"))
        assertEquals(Section.Live to "Sports", sectionFor("Sports"))
        assertEquals(Section.Shows to null, sectionFor("Shows"))
        assertEquals(Section.Settings to null, sectionFor("Settings"))
        assertEquals(Section.Home to null, sectionFor("People"))
        assertEquals(Section.Home to null, sectionFor(null))
    }

    @Test fun liveTvHoldsSportsBesideTheGuideAndRecordings() {
        assertEquals(listOf("Channels", "Guide", "Sports", "Recordings", "Series Rules"), liveParts(phone = false, sports = true))
        assertEquals(listOf("Guide", "Sports", "Recordings", "Series Rules"), liveParts(phone = true, sports = true))
        // A server without the sports view.
        assertEquals(listOf("Channels", "Guide", "Recordings", "Series Rules"), liveParts(phone = false, sports = false))
    }

    @Test fun theBarShowsThePersonsFirstName() {
        assertEquals("Alex", firstName("Alex Morgan"))
        assertEquals("Morgan", firstName("  Morgan "))
        assertEquals("Someone", firstName("Someone"))
    }
}
