package io.github.reeltinee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The top bar's tabs (owner decision). */
class TabsTest {
    @Test fun tabsAreHomeLiveTvLibrarySearchThenTheSettingsGear() {
        assertEquals(
            listOf("Home", "Live TV", "Library", "Search", "Settings"),
            Section.entries.map { it.label },
        )
    }
}
