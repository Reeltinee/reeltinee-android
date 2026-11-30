package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.HomeModel
import io.github.reeltinee.app.ui.screens.HomeModel.Card
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HomeModelTest {
    private val now = Instant.parse("2026-11-29T17:42:00Z")
    private fun film(ref: String) = LibraryItem(ref = ref, kind = "movie", title = ref)
    private fun ep(ref: String, series: String) = LibraryItem(ref = ref, kind = "episode", title = ref, series = series, seriesTitle = series)
    private fun ch(ref: String) = LibraryItem(ref = ref, kind = "channel", title = ref)
    private fun nn(ref: String, on: Boolean = true) = ref to NowNext(
        Channel(ref = ref, title = ref),
        now = Programme(if (on) "2026-11-29T17:30:00Z" else "2026-11-29T16:00:00Z", if (on) "2026-11-29T18:00:00Z" else "2026-11-29T17:00:00Z", "Show on $ref"),
        next = Programme("2026-11-29T18:00:00Z", "2026-11-29T18:30:00Z", "Next on $ref"),
    )
    private fun home(vararg rows: Pair<String, List<LibraryItem>>) = HomeRows(rows.map { (id, items) -> HomeRow(id, id, items) })

    @Test fun continueWatchingResumesThenNextEpisodesThenUpToThreeLiveChannels() {
        val h = home(
            "continue_watching" to listOf(film("a"), ep("e1", "s1")),
            "up_next" to listOf(ep("e1", "s1"), ep("e2", "s2")),
            "recent_channels" to listOf(ch("c1"), ch("c2"), ch("c3"), ch("c4"), ch("c5")),
            "on_now" to listOf(ch("x")),
        )
        val live = mapOf(nn("c1"), nn("c2", on = false), nn("c3"), nn("c4"), nn("c5"))
        val cards = HomeModel.continueCards(h, live, now)
        assertEquals(listOf("r-a", "r-e1", "n-e2", "l-c1", "l-c3", "l-c4"), cards.map { it.key })
    }

    @Test fun liveCardsFallBackToOnNowWithoutRecentChannels() {
        val h = home("on_now" to listOf(ch("o1"), ch("o2")))
        assertEquals(listOf("o1", "o2"), HomeModel.liveRefs(h))
    }

    @Test fun unfinishedSeriesHasOneCardPerSeries() {
        val h = home("up_next" to listOf(ep("e1", "s1"), ep("e2", "s1"), ep("e3", "s2"), film("f")))
        assertEquals(listOf("e1", "e3"), HomeModel.unfinishedSeries(h).map { it.ref })
    }

    @Test fun yourChannelsLeaveOutThoseInContinueWatching() {
        val h = home("favorites" to listOf(ch("c1"), ch("c2"), ch("c3")))
        val got = HomeModel.yourChannels(h, mapOf(nn("c1"), nn("c2"), nn("c3", on = false)), now, inRow = setOf("c1"))
        assertEquals(listOf("c2"), got.map { it.channel.ref })
    }

    @Test fun airtimeIsHowFarThroughTheProgramme() {
        val live = HomeModel.liveCards(listOf("c1"), mapOf(nn("c1")), now).single()
        assertEquals(0.4f, HomeModel.fraction(live.now, now), 0.001f)
        assertEquals(Card.Live::class, live::class)
    }

    /** Coming soon is Library's, never Home's (owner decision). */
    @Test fun noComingSoonOnHome() {
        val soon = listOf(film("soon-1"), ep("soon-2", "soon-s"), ch("soon-c"))
        val h = home(
            "continue_watching" to listOf(film("a")),
            "up_next" to listOf(ep("e1", "s1")),
            "recent_channels" to listOf(ch("c1")),
            "favorites" to listOf(ch("c2")),
            "recently_added" to listOf(film("r")),
            "coming_soon" to soon,
        )
        val live = mapOf(nn("c1"), nn("c2"), nn("soon-c"))
        val onHome = HomeModel.continueCards(h, live, now).map { it.key } +
            HomeModel.unfinishedSeries(h).map { it.ref } +
            HomeModel.yourChannels(h, live, now, inRow = emptySet()).map { it.channel.ref } +
            HomeModel.recentlyAdded(h).map { it.ref }
        assertEquals(listOf("r-a", "n-e1", "l-c1", "e1", "c2", "r"), onHome)
    }

    /** Owner decision: wide cards and Home's backdrop never show a portrait poster. */
    @Test fun wideLiveArtIsTheBackdropElseALandscapeOnlyImage() {
        val p = Programme("2026-11-29T17:30:00Z", "2026-11-29T18:00:00Z", "Film", image = "/poster", backdrop = "/backdrop")
        assertEquals(HomeModel.Art("/backdrop", false), HomeModel.liveArt(p))
        assertEquals(HomeModel.Art("/poster", true), HomeModel.liveArt(p.copy(backdrop = null)))
        assertEquals(HomeModel.Art(null, true), HomeModel.liveArt(p.copy(image = null, backdrop = null)))
        assertEquals(HomeModel.Art("/poster", true), HomeModel.liveArt(p.copy(backdrop = "")))
    }

    @Test fun onlyAPictureClearlyWiderThanTallIsLandscape() {
        assertTrue(HomeModel.isLandscape(1920, 1080))
        assertTrue(HomeModel.isLandscape(640, 480)) // 4:3 guide art
        assertFalse(HomeModel.isLandscape(680, 1000)) // a poster
        assertFalse(HomeModel.isLandscape(500, 500)) // a square channel icon
        assertFalse(HomeModel.isLandscape(0, 0)) // nothing decoded
    }
}
