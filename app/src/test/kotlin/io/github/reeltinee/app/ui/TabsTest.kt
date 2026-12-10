package io.github.reeltinee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The top bar's tabs (owner decision); Sports only on a TV, with a server that has the sports view. */
class TabsTest {
    @Test fun tabsAreHomeLiveTvLibrarySearchThenTheSettingsGear() {
        assertEquals(
            listOf("Home", "Live TV", "Sports", "Library", "Search", "Settings"),
            Section.entries.map { it.label },
        )
        assertEquals(listOf("Home", "Live TV", "Sports", "Library", "Search", "Settings"), sections(phone = false, sports = true).map { it.label })
        // An older server (no sports view), or a phone (Sports is a part of Live TV there).
        assertEquals(listOf("Home", "Live TV", "Library", "Search", "Settings"), sections(phone = false, sports = false).map { it.label })
        assertEquals(listOf("Home", "Live TV", "Library", "Search", "Settings"), sections(phone = true, sports = true).map { it.label })
    }
}
