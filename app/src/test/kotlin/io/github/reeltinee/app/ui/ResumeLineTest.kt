package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.ui.screens.resumeLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Continue Watching's line (an episode's title alone doesn't say whose it is). */
class ResumeLineTest {
    private val min = 60_000L

    @Test fun anEpisodeSaysWhichOneAndTheTimeLeft() {
        val episode = LibraryItem(ref = "e", kind = "episode", title = "Low Tide", seriesTitle = "Harbor Lights",
            season = 1.0, number = 3.0, positionMs = 10 * min, durationMs = 72 * min)
        val line = resumeLine(episode)!!
        assertTrue(line, line.startsWith("S1 · E3 · Low Tide · "))
        assertTrue(line, line.endsWith(" left"))
    }

    @Test fun aFilmIsTheTimeLeftOnly() {
        val film = LibraryItem(ref = "f", kind = "movie", title = "Heat", positionMs = 10 * min, durationMs = 40 * min)
        assertEquals(false, resumeLine(film)!!.contains("Heat"))
    }

    @Test fun postersIdentifyEpisodesEvenWhenTheSeasonComesFromTheSelectedTab() {
        val item = LibraryItem("e", "episode", "Low Tide", number = 3.0)
        assertEquals("S2 E3 · Low Tide", item.cardTitle(2))
        assertEquals("S1 E3 · Low Tide", item.copy(season = 1.0).cardTitle())
        assertEquals("Low Tide", item.copy(kind = "movie").cardTitle())
    }

    @Test fun blankCardPartsLeaveNoSeparators() {
        val ep = LibraryItem("e", "episode", "  ", season = 1.0, number = 3.0, seriesTitle = "Show")
        assertEquals("S1 E3", ep.cardTitle())
        assertEquals("S1 · E3", resumeLine(ep))
        assertEquals("Caption", cardDescription(" ", "Caption", null, "", "Caption"))
        assertEquals("Untitled", cardDescription("", null))
    }

    @Test fun anEpisodeWithoutItsShowKeepsTheNumberAndDoesNotRepeatTheTitle() {
        // An older server names no series: the title is the episode's, so it isn't repeated.
        val ep = LibraryItem(ref = "e", kind = "episode", title = "Low Tide", season = 1.0, number = 3.0, positionMs = 1, durationMs = 10 * min)
        assertTrue(resumeLine(ep)!!.startsWith("S1 · E3 · "))
        assertEquals(false, resumeLine(ep)!!.contains("Low Tide"))
    }
}
