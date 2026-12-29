package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.shownPeople
import io.github.reeltinee.app.ui.screens.TitlePage
import io.github.reeltinee.app.ui.screens.trailerUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a title page shows: its people, logo, primary button and episodes. */
class TitlePageTest {
    @Test fun openTheUpcomingSeasonUnlessReturningToAChosenSeason() {
        val seasons = (1..3).map { LibraryItem("s$it", "season", "Season $it", number = it.toDouble()) }
        val next = ep(2).copy(season = 3.0)
        assertEquals("s3", TitlePage.seasonFor(seasons, null, next)?.ref)
        assertEquals("s2", TitlePage.seasonFor(seasons, "s2", next)?.ref)
        assertEquals("s3", TitlePage.seasonFor(seasons, "gone", next)?.ref)
        assertEquals("s1", TitlePage.seasonFor(seasons, null, null)?.ref)
    }

    @Test fun moreUsesOnlySupportedTrailerLinksAndAllRatings() {
        val d = detail("""{"ref":"m","kind":"movie","title":"Film","trailer":"https://youtube.com/watch?v=abc_def-123&list=4",
            "keep":true,"local_trailers":[{"ref":"tr"}],"ratings":{"rt_critic":90,"rt_audience":82,"tmdb":7.8}}""")
        assertTrue(d.keep)
        assertEquals("tr", d.localTrailers!!.single().ref)
        assertEquals("https://www.youtube.com/watch?v=abc_def-123", trailerUrl(d.trailer))
        assertNull(trailerUrl("https://notyoutube.com/watch?v=abc_def-123"))
        assertNull(trailerUrl("https://youtube.com/watch?v=..."))
        assertEquals("RT 90% · Audience 82% · TMDb 7.8", TitlePage.ratings(d.ratings))
    }

    @Test fun futureMoviesUseTheReleaseDayBeforeTheFallbackYear() {
        val today = java.time.LocalDate.of(2026, 4, 1)
        val movie = ItemDetail("m", "movie", "Coming soon", year = 2027)
        assertEquals("Coming 2027", TitlePage.coming(movie, today))
        assertEquals("Coming Apr 2, 2026", TitlePage.coming(movie.copy(released = "2026-04-02"), today))
        assertNull(TitlePage.coming(movie.copy(released = "2026-04-01"), today))
        assertNull(TitlePage.coming(movie.copy(kind = "series"), today))
    }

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

    /** One primary button: Play, "Play S1 · E4", "Resume from 51:00 · S1 · E4", a film's "Resume from 32:06", or "Watch again". */
    @Test fun thePrimaryButtonsLabel() {
        assertEquals("Play", TitlePage.primaryLabel(0, ""))
        assertEquals("Play S1 · E4", TitlePage.primaryLabel(0, TitlePage.code(1, 4)))
        assertEquals("Resume from 51:00 · S1 · E4", TitlePage.primaryLabel(51 * 60_000L, TitlePage.code(1, 4)))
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
        assertEquals("Resume from 10:00 · S1 · E2", TitlePage.primaryLabel(up.resumeMs, TitlePage.code(up.season, up.episode.number?.toInt()), up.again))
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
