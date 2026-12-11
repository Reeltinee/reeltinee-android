package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.FollowedTeam
import io.github.reeltinee.app.api.SportsChannel
import io.github.reeltinee.app.api.SportsGame
import io.github.reeltinee.app.api.SportsTeam
import io.github.reeltinee.app.api.SportsView
import io.github.reeltinee.app.ui.screens.SportsModel
import io.github.reeltinee.app.ui.screens.SportsModel.Filter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class SportsModelTest {
    private val zone = ZoneId.of("America/Chicago")

    private fun game(
        id: String, sport: String = "football", state: String = "live", scored: Boolean = true,
        away: SportsTeam = SportsTeam("Harbor City Gulls", abbr = "HCG", score = "24"),
        home: SportsTeam = SportsTeam("Ridgeback Foxes", abbr = "RBF", score = "17"),
        start: String = "2026-12-09T01:30:00Z",
    ) = SportsGame(
        id = id, sport = sport, league = "Pro Football", state = state, scored = scored, start = start,
        teams = listOf(away, home), detail = if (scored) "4:12 - 3rd" else null, clock = if (scored) "4:12" else null, period = if (scored) 3 else 0,
    )

    @Test fun badgeUsesTheTeamsOwnColorElseAStableOneFromItsName() {
        assertEquals(0xFF203731L, SportsModel.badgeColor("Harbor City Gulls", "#203731"))
        assertEquals(0xFF0B162AL, SportsModel.badgeColor("Ridgeback Foxes", "0b162a"))
        // No color, or one the app can't read: picked from the name, the same each time and whatever the case.
        val a = SportsModel.badgeColor("Summit Elks", null)
        assertEquals(a, SportsModel.badgeColor("summit elks ", ""))
        assertEquals(a, SportsModel.badgeColor("Summit Elks", "red"))
        assertEquals(0xFF000000L, a and 0xFF000000L)
        // Different names spread across the palette.
        val names = listOf("Harbor City Gulls", "Ridgeback Foxes", "Lakeshore Comets", "Valley Ironworks", "Bayview Pilots", "Summit Elks", "Northgate Owls", "Mesa Rattlers")
        assertTrue(names.map { SportsModel.nameColor(it) }.toSet().size >= 4)
    }

    @Test fun badgeLettersAreTheAbbrElseTheInitials() {
        assertEquals("HCG", SportsModel.abbr("Harbor City Gulls", "hcg"))
        assertEquals("HCG", SportsModel.abbr("Harbor City Gulls", null))
        assertEquals("VI", SportsModel.abbr("Valley Ironworks", " "))
        assertEquals("MES", SportsModel.abbr("Mesa", null))
        assertEquals("?", SportsModel.abbr("", null))
    }

    @Test fun laterLabelsSayTomorrowAndTheWeekdayInTheDevicesClock() {
        val now = Instant.parse("2026-12-09T20:00:00Z") // 2:00 PM in Chicago, a Wednesday
        val tonight = Instant.parse("2026-12-10T03:00:00Z") // 9:00 PM
        val tomorrow = Instant.parse("2026-12-10T19:00:00Z") // 1:00 PM Thursday
        val friday = Instant.parse("2026-12-11T19:00:00Z")
        assertEquals("21:00", SportsModel.laterLabel(tonight, now, zone, true, Locale.US))
        assertEquals("9:00 PM", SportsModel.laterLabel(tonight, now, zone, false, Locale.US))
        assertEquals("Tomorrow 13:00", SportsModel.laterLabel(tomorrow, now, zone, true, Locale.US))
        assertEquals("Tomorrow 1:00 PM", SportsModel.laterLabel(tomorrow, now, zone, false, Locale.US))
        assertEquals("Fri 13:00", SportsModel.laterLabel(friday, now, zone, true, Locale.US))
    }

    @Test fun aGuideOnlyGameSaysWhenItStartedAndTheNoScoreNoteNeedsASource() {
        val g = game("g4", sport = "soccer", scored = false, start = "2026-12-10T01:30:00Z")
        assertEquals("Started 19:30 · from the guide", SportsModel.guideHeader(g, zone, true))
        assertNull(SportsModel.noScoreNote(SportsView(scoresSource = ""), g))
        assertEquals("No score: no data source covers this league", SportsModel.noScoreNote(SportsView(scoresSource = "espn"), g))
        assertNull(SportsModel.noScoreNote(SportsView(scoresSource = "espn"), game("g1")))
        assertEquals("Channels matched from your guide", SportsModel.footnote(SportsView()))
        assertEquals("Channels matched from your guide · stats from the server's sports data source", SportsModel.footnote(SportsView(scoresSource = "espn")))
    }

    @Test fun hideScoresHidesScoresStatsAndDetailButKeepsTheClockUntilRevealed() {
        val g = game("g1")
        assertTrue(SportsModel.scoresShown(g, hide = false, revealed = emptySet()))
        assertFalse(SportsModel.scoresShown(g, hide = true, revealed = emptySet()))
        assertNull(SportsModel.score(g, g.away, shown = false))
        assertEquals("24", SportsModel.score(g, g.away, shown = true))
        // The source's status shows with scores; hidden, only the clock.
        assertEquals("4:12 - 3rd", SportsModel.status(g, shown = true))
        assertEquals("3rd · 4:12", SportsModel.status(g, shown = false))
        assertFalse(SportsModel.wantsStats(g.copy(event = "nfl/1"), shown = false))
        assertTrue(SportsModel.wantsStats(g.copy(event = "nfl/1"), shown = true))
        assertFalse(SportsModel.wantsStats(g, shown = true)) // no event
        // A long press reveals that one game only, for as long as the screen is up.
        val revealed = SportsModel.reveal(emptySet(), "g1")
        assertTrue(SportsModel.scoresShown(g, hide = true, revealed = revealed))
        assertFalse(SportsModel.scoresShown(game("g2"), hide = true, revealed = revealed))
        // A game without a score has nothing to hide.
        assertFalse(SportsModel.hasScore(game("g4", scored = false)))
        assertTrue(SportsModel.hasScore(g))
    }

    @Test fun ordinals() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 22).map(SportsModel::ordinal))
    }

    @Test fun filtersAreLiveNowMyTeamsThenTheServersSports() {
        val view = SportsView(
            sports = listOf("football", "hockey", "curling", "football"),
            games = listOf(
                game("g1"),
                game("g3", sport = "hockey", away = SportsTeam("Bayview Pilots"), home = SportsTeam("Summit Elks", followed = true)),
                game("g5", state = "pre", start = "2026-12-10T03:00:00Z"),
                game("g6", sport = "hockey", state = "pre", start = "2026-12-10T01:00:00Z"),
                game("g9", state = "post"),
            ),
        )
        val filters = SportsModel.filters(view)
        assertEquals(listOf(Filter.LiveNow, Filter.MyTeams, Filter.Sport("football"), Filter.Sport("hockey")), filters)
        assertEquals(listOf("Live now", "★ My teams", "Football", "Hockey"), filters.map(SportsModel::filterLabel))
        assertEquals(listOf("g1", "g3"), SportsModel.live(view, Filter.LiveNow).map { it.id })
        assertEquals(listOf("g3"), SportsModel.live(view, Filter.MyTeams).map { it.id })
        assertEquals(listOf("g1"), SportsModel.live(view, Filter.Sport("football")).map { it.id })
        // Later: still to come, soonest first; a finished game is in neither.
        assertEquals(listOf("g6", "g5"), SportsModel.later(view, Filter.LiveNow).map { it.id })
        assertEquals(listOf("g6"), SportsModel.later(view, Filter.Sport("hockey")).map { it.id })
        assertEquals("Live now · 1 game on your channels", SportsModel.liveHeading(1))
        assertEquals("Live now · 4 games on your channels", SportsModel.liveHeading(4))
    }

    @Test fun refreshesEveryThirtySecondsWhileGamesAreLive() {
        assertEquals(30_000L, SportsModel.refreshMs(SportsView(games = listOf(game("g1")))))
        assertEquals(120_000L, SportsModel.refreshMs(SportsView(games = listOf(game("g5", state = "pre")))))
        assertEquals(120_000L, SportsModel.refreshMs(SportsView()))
        assertNotEquals(120_000L, SportsModel.refreshMs(SportsView(incomplete = true)))
    }

    @Test fun followingTogglesByNameAndMarksTheGames() {
        val gulls = FollowedTeam("Harbor City Gulls", "HCG", "#2e6f8e", "football")
        val one = SportsModel.toggle(emptyList(), gulls)
        assertEquals(listOf(gulls), one)
        assertTrue(SportsModel.isFollowed(one, "harbor city gulls"))
        assertEquals(emptyList<FollowedTeam>(), SportsModel.toggle(one, gulls.copy(name = "Harbor City GULLS")))
        val view = SportsModel.withFollowed(SportsView(games = listOf(game("g1"))), one)
        assertTrue(view.games[0].followed)
        assertTrue(view.games[0].away.followed)
        assertFalse(view.games[0].home.followed)
        assertEquals(listOf("g1"), SportsModel.live(view, Filter.MyTeams).map { it.id })
    }

    @Test fun finalsKeepTheServersOrderUnderTheFilterAndFollowsMarkThem() {
        val f1 = game("f1", sport = "hockey", state = "post")
        val f2 = game("f2", sport = "football", state = "post")
        val v = SportsView(games = listOf(game("g1")), finals = listOf(f1, f2))
        assertEquals(listOf("f1", "f2"), SportsModel.finals(v, Filter.LiveNow).map { it.id })
        assertEquals(listOf("f2"), SportsModel.finals(v, Filter.Sport("football")).map { it.id })
        // Finals never show as live or later games.
        assertEquals(listOf("g1"), SportsModel.live(v, Filter.LiveNow).map { it.id })
        assertEquals(emptyList<String>(), SportsModel.later(v, Filter.LiveNow).map { it.id })
        // A server before 1.18.0: no finals.
        assertEquals(emptyList<SportsGame>(), SportsModel.finals(SportsView(games = listOf(game("g1"))), Filter.LiveNow))
        val followed = SportsModel.withFollowed(v, listOf(FollowedTeam("Harbor City Gulls")))
        assertEquals(listOf("f1", "f2"), SportsModel.finals(followed, Filter.MyTeams).map { it.id })
    }

    @Test fun aFinalPlaysOnlyWhereAChannelKeptItAndHidesItsResult() {
        val ch = { title: String, catchup: Boolean? ->
            SportsChannel(io.github.reeltinee.app.api.LibraryItem(ref = title, kind = "channel", title = title), title = "Game", catchup = catchup)
        }
        val g = game("f1", state = "post").copy(detail = "Final/OT", channels = listOf(ch("Rink Two", null), ch("Ice Net", true)))
        assertEquals(listOf("Ice Net"), SportsModel.replayable(g).map { it.channel.title })
        assertEquals("From the start on Ice Net", SportsModel.replayLine(g))
        assertEquals("No replay on your channels", SportsModel.replayLine(g.copy(channels = listOf(ch("Rink Two", false)))))
        val now = Instant.parse("2026-12-09T15:00:00Z")
        // Shown: the source's result. Hidden: only when it started, which gives nothing away.
        assertEquals("Final/OT", SportsModel.finalStatus(g, shown = true, now = now, zone = zone, is24 = true, locale = Locale.US))
        assertEquals("Ended · Tue 19:30", SportsModel.finalStatus(g, shown = false, now = now, zone = zone, is24 = true, locale = Locale.US))
        assertEquals("Ended · Tue 19:30", SportsModel.finalStatus(g.copy(detail = null), shown = true, now = now, zone = zone, is24 = true, locale = Locale.US))
    }

    @Test fun logosAreAskedForAtTheSmallestSizeThatCoversTheBadge() {
        assertEquals(64, SportsModel.logoPixels(40))
        assertEquals(64, SportsModel.logoPixels(64))
        assertEquals(128, SportsModel.logoPixels(65))
        assertEquals(128, SportsModel.logoPixels(112))
        assertEquals(256, SportsModel.logoPixels(129))
        assertEquals(256, SportsModel.logoPixels(900))
        assertEquals("/api/v1/sports/logos/nhl/sme.png?size=128", SportsModel.logoPath("/api/v1/sports/logos/nhl/sme.png", 100))
        assertEquals("/x.png?v=2&size=64", SportsModel.logoPath("/x.png?v=2", 40))
        assertNull(SportsModel.logoPath(null, 40))
        assertNull(SportsModel.logoPath(" ", 40))
        val a = SportsTeam("Summit Elks", logo = "/l/sme.png")
        val b = SportsTeam("Bayside Herons")
        val games = listOf(game("g1", away = a, home = b), game("g2", away = b, home = a))
        // Each logo once per size, teams without one skipped.
        assertEquals(listOf("/l/sme.png?size=64", "/l/sme.png?size=128"), SportsModel.logoPaths(games, listOf(60, 120, 100)))
    }
}
