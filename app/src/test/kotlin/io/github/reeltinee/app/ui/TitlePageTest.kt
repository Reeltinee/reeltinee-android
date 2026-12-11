package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.shownPeople
import io.github.reeltinee.app.ui.screens.TitlePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a title page shows (issue 176, section D): its people, logo, primary button and episodes. */
class TitlePageTest {
    private fun detail(json: String) = ReeltineeClient.json.decodeFromString(ItemDetail.serializer(), json)
    private fun ep(n: Int, at: Long? = null, of: Long? = 2_700_000) =
        LibraryItem(ref = "e$n", kind = "episode", title = "E$n", number = n.toDouble(), positionMs = at, durationMs = of)
    private fun state(ref: String, played: Boolean = false, resume: Long? = null) =
        ItemDetail(ref = ref, kind = "episode", title = ref, played = played, resumeSeconds = resume, runtimeSeconds = 2700)

    /** The server's people, directors first, with their roles and photos; the logo comes with them. */
    @Test fun peopleComeWithRolesAndPhotosDirectorsFirst() {
        val d = detail(
            """{"ref":"m","kind":"movie","title":"M","cast":["Ana"],"directors":["Bo"],"logo":"/img/logo",
               "people":[{"name":"Ana Ruiz","role":"Mara","kind":"actor","image":"/img/a"},{"name":"Bo Chen","kind":"director"},{"name":"","kind":"actor"}]}""",
        )
        assertEquals(listOf("Bo Chen", "Ana Ruiz"), d.shownPeople.map { it.name })
        assertEquals(listOf("Director", "Mara"), d.shownPeople.map { it.caption })
        assertEquals("/img/a", d.shownPeople.last().image)
        assertEquals("BC", d.shownPeople.first().initials)
        assertEquals("/img/logo", d.logo)
    }

    /** An older server's names alone still make the row, without photos or roles. */
    @Test fun namesAloneFromAnOlderServer() {
        val d = detail("""{"ref":"m","kind":"movie","title":"M","cast":["Sam Okafor","Lena"],"directors":["Ana Ruiz"]}""")
        assertEquals(listOf("Ana Ruiz", "Sam Okafor", "Lena"), d.shownPeople.map { it.name })
        assertNull(d.shownPeople[1].image)
        assertEquals("", d.shownPeople[1].caption)
        assertEquals("L", d.shownPeople[2].initials)
        assertNull(d.logo)
        assertTrue(detail("""{"ref":"m","kind":"movie","title":"M"}""").shownPeople.isEmpty())
    }

    /** One primary button: Play, "Play S1 · E4", "Resume S1 · E4", a film's "Resume from 32:06", or "Watch again". */
    @Test fun thePrimaryButtonsLabel() {
        assertEquals("Play", TitlePage.primaryLabel(0, ""))
        assertEquals("Play S1 · E4", TitlePage.primaryLabel(0, TitlePage.code(1, 4)))
        assertEquals("Resume S1 · E4", TitlePage.primaryLabel(51 * 60_000L, TitlePage.code(1, 4)))
        assertEquals("Resume from 32:06", TitlePage.primaryLabel(32 * 60_000L + 6_000, ""))
        assertEquals("Watch again", TitlePage.primaryLabel(0, "S1 · E1", again = true))
        assertEquals("E4", TitlePage.code(null, 4))
        assertEquals("S2E3", TitlePage.plate(2, 3))
        assertNull(TitlePage.plate(2, null))
    }

    /** Up next: the server's next episode; else the one in progress; else the one after the last watched; else the first again. */
    @Test fun upNextFollowsWhatWasWatched() {
        val fresh = listOf(ep(1), ep(2), ep(3))
        assertEquals("e1", TitlePage.upNext(null, fresh, emptyMap(), 1)?.episode?.ref)
        // The first watched (by its list position), the second part-way by its details.
        val states = mapOf("e2" to state("e2", resume = 600))
        val up = TitlePage.upNext(null, listOf(ep(1, at = 2_700_000), ep(2), ep(3)), states, 1)!!
        assertEquals("e2", up.episode.ref)
        assertEquals(600_000L, up.resumeMs)
        assertEquals("Resume S1 · E2", TitlePage.primaryLabel(up.resumeMs, TitlePage.code(up.season, up.episode.number?.toInt()), up.again))
        // Two watched: the third, from the start.
        val third = TitlePage.upNext(null, fresh, mapOf("e1" to state("e1", played = true), "e2" to state("e2", played = true)), 1)!!
        assertEquals("e3" to 0L, third.episode.ref to third.resumeMs)
        // All watched: the first again.
        val again = TitlePage.upNext(null, fresh, fresh.associate { it.ref to state(it.ref, played = true) }, 1)!!
        assertEquals("e1", again.episode.ref)
        assertTrue(again.again)
        // The server's next episode wins, with its own season.
        val next = LibraryItem(ref = "x", kind = "episode", title = "X", number = 1.0, season = 3.0, positionMs = 1000)
        assertEquals(TitlePage.UpNext(next, 1000, 3), TitlePage.upNext(next, fresh, emptyMap(), 1))
        assertNull(TitlePage.upNext(null, emptyList(), emptyMap(), 1))
    }

    /** An episode's bar: full once watched, how far through in progress, none before; its facts: aired day and runtime. */
    @Test fun anEpisodesProgressAndFacts() {
        assertEquals(1f, TitlePage.progress(ep(1, at = 2_700_000), null))
        assertEquals(0.5f, TitlePage.progress(ep(1, at = 1_350_000), null))
        assertNull(TitlePage.progress(ep(1), null))
        assertEquals(0L, TitlePage.resumeMs(ep(1, at = 1_000), state("e1", played = true)))
        assertEquals("Jan 20, 2008", TitlePage.airDate("2008-01-20"))
        assertNull(TitlePage.airDate("2008"))
        assertNull(TitlePage.airDate(null))
        assertNull(TitlePage.airDate("not a day"))
        assertEquals("Jan 20, 2008 · 45 min", TitlePage.episodeFacts(ep(1).copy(released = "2008-01-20"), null))
        assertEquals("45 min", TitlePage.episodeFacts(ep(1), null))
        assertNull(TitlePage.episodeFacts(ep(1, of = null), null))
        assertEquals("Season 2", TitlePage.seasonName(LibraryItem(ref = "s", kind = "season", title = "", number = 2.0)))
        assertEquals(TitlePage.initialsColor("Ana Ruiz"), TitlePage.initialsColor("Ana Ruiz"))
    }
}
