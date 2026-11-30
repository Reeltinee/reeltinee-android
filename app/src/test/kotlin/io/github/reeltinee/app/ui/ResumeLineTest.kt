package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.ui.screens.resumeLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Continue Watching's line ("Hades" alone didn't say whose episode it was). */
class ResumeLineTest {
    private val min = 60_000L

    @Test fun anEpisodeSaysWhichOneAndTheTimeLeft() {
        val hades = LibraryItem(ref = "e", kind = "episode", title = "Hades", seriesTitle = "Blade Runner 2099",
            season = 1.0, number = 3.0, positionMs = 10 * min, durationMs = 72 * min)
        val line = resumeLine(hades)!!
        assertTrue(line, line.startsWith("S1 · E3 · Hades · "))
        assertTrue(line, line.endsWith(" left"))
    }

    @Test fun aFilmIsTheTimeLeftOnly() {
        val film = LibraryItem(ref = "f", kind = "movie", title = "Heat", positionMs = 10 * min, durationMs = 40 * min)
        assertEquals(false, resumeLine(film)!!.contains("Heat"))
    }

    @Test fun anEpisodeWithoutItsShowKeepsTheOldLine() {
        // An older server names no series: the title is the episode's, so it isn't repeated.
        val ep = LibraryItem(ref = "e", kind = "episode", title = "Hades", season = 1.0, number = 3.0, positionMs = 1, durationMs = 10 * min)
        assertEquals(false, resumeLine(ep)!!.contains("Hades"))
    }
}
