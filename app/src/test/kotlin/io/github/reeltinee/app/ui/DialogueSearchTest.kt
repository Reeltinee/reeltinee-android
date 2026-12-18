package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DialogueHit
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.ui.screens.DATA_SOURCES
import io.github.reeltinee.app.ui.screens.DialogueSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueSearchTest {
    private val episode = LibraryItem(ref = "e1", kind = "episode", title = "The Lighthouse", seriesTitle = "Harbor Lights", season = 2.0, number = 3.0, image = "/img/e1")
    private val film = LibraryItem(ref = "m1", kind = "movie", title = "June Rain", year = 1999)

    @Test fun onlyQueriesTheServerTakes() {
        assertFalse(DialogueSearch.valid("ab"))
        assertTrue(DialogueSearch.valid("abc"))
        // At least two letters.
        assertFalse(DialogueSearch.valid("1 2 3"))
        assertTrue(DialogueSearch.valid("a 1 b"))
        assertTrue(DialogueSearch.valid("x".repeat(200)))
        assertFalse(DialogueSearch.valid("x".repeat(201)))
    }

    @Test fun playFromHereStartsTwoSecondsBeforeTheLine() {
        val p = DialogueSearch.play(DialogueHit(episode, 754_000, 757_000, "Keep the lamp lit, Ada."))
        assertEquals("e1", p.ref)
        assertEquals(752_000L, p.startMs)
        assertTrue(p.episode)
        assertEquals("Harbor Lights", p.subtitle)
        // Clamped at the start.
        assertEquals(0L, DialogueSearch.play(DialogueHit(film, 1_200, 2_000, "Hello, Sam.")).startMs)
        assertEquals(0L, DialogueSearch.play(DialogueHit(film, 2_000, 3_000, "Hello, Sam.")).startMs)
        assertFalse(DialogueSearch.play(DialogueHit(film, 9_000, 10_000, "Hello, Sam.")).episode)
    }

    @Test fun eachLineSaysWhereItIsFrom() {
        assertEquals("Harbor Lights · S2 · E3 · The Lighthouse", DialogueSearch.heading(episode))
        assertEquals("June Rain (1999)", DialogueSearch.heading(film))
        assertEquals("June Rain", DialogueSearch.heading(film.copy(year = null)))
    }

    @Test fun offIsA404() {
        assertTrue(DialogueSearch.off(ClientError.Server(404, "dialogue_search_off", "off")))
        assertFalse(DialogueSearch.off(ClientError.Server(500, "internal", "oops")))
        assertFalse(DialogueSearch.off(ClientError.Busy(3)))
    }

    @Test fun settingsCreditsBothDatabases() {
        assertEquals(
            listOf(
                "Contains data from IntroDB (introdb.app), available under the ODbL.",
                "Contains data from SkipDB (skipdb.tv), available under the ODbL.",
            ),
            DATA_SOURCES,
        )
    }
}
