package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.ReadyNote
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

    @Test fun continueWatchingResumesThenNextEpisodesWithoutLiveChannels() {
        val h = home(
            "continue_watching" to listOf(film("a"), ep("e1", "s1")),
            "up_next" to listOf(ep("e1", "s1"), ep("e2", "s2")),
            "recent_channels" to listOf(ch("c1"), ch("c2"), ch("c3")),
            "on_now" to listOf(ch("x")),
        )
        val cards = HomeModel.continueCards(h)
        assertEquals(listOf("r-a", "r-e1", "n-e2"), cards.map { it.key })
        assertEquals("c1", HomeModel.lastChannelRef(h))
        assertTrue(HomeModel.hasChannels(h))
    }

    @Test fun lastChannelFallsBackFromRecentToFavoritesWithoutGuessingGuideOrder() {
        assertEquals("f1", HomeModel.lastChannelRef(home("favorites" to listOf(ch("f1")), "on_now" to listOf(ch("o1")))))
        assertEquals(null, HomeModel.lastChannelRef(home("on_now" to listOf(ch("o1")))))
        assertEquals(null, HomeModel.lastChannelRef(home("favorites" to listOf(film("m1")))))
        assertFalse(HomeModel.hasChannels(home("favorites" to listOf(film("m1")))))
    }

    @Test fun liveCardsFallBackToOnNowWithoutRecentChannels() {
        val h = home("on_now" to listOf(ch("o1"), ch("o2")))
        assertEquals(listOf("o1", "o2"), HomeModel.liveRefs(h))
    }

    @Test fun unfinishedSeriesHasOneCardPerSeries() {
        val h = home("up_next" to listOf(ep("e1", "s1"), ep("e2", "s1"), ep("e3", "s2"), film("f")))
        assertEquals(listOf("e1", "e3"), HomeModel.unfinishedSeries(h).map { it.ref })
    }

    /** Favorites, then the channels watched most, then the most watched; one live in Continue Watching stays. */
    @Test fun yourChannelsFallBackAndKeepThoseInContinueWatching() {
        val h = home(
            "favorites" to listOf(ch("c1"), film("m1")),
            "recent_channels" to listOf(ch("c2"), ch("c1")),
            "on_now" to listOf(ch("c1"), ch("c3"), ch("c4")),
        )
        assertEquals(listOf("c1", "c2", "c3", "c4"), HomeModel.yourChannelRefs(h))
        val got = HomeModel.yourChannels(h, mapOf(nn("c1"), nn("c2"), nn("c3", on = false), nn("c4")), now)
        assertEquals(listOf("c1", "c2", "c4"), got.map { it.channel.ref })
        // No favorites: still filled.
        assertEquals(listOf("c3"), HomeModel.yourChannelRefs(home("favorites" to emptyList(), "on_now" to listOf(ch("c3")))))
    }

    private fun show(ref: String, rating: Double? = null) = LibraryItem(ref = ref, kind = "series", title = ref, rating = rating)

    /** Start a series follows the unfinished ones, less those already unfinished. */
    @Test fun startASeriesFollowsUnfinishedSeries() {
        val h = home("up_next" to listOf(ep("e1", "s1")), "start_series" to listOf(show("s1", 9.1), show("s2", 8.5), show("s3")))
        assertEquals(listOf("s2", "s3"), HomeModel.startSeries(h).map { it.ref })
        assertEquals(listOf("Start S1 E1 · ★ 8.5", "Start S1 E1"), HomeModel.startSeries(h).map(HomeModel::startLine))
        assertEquals("Start S1 E1 · ★ 9.0", HomeModel.startLine(show("x", 9.0)))
        // Nothing in progress: the row still has series.
        assertEquals(listOf("s2"), HomeModel.startSeries(home("start_series" to listOf(show("s2", 8.5)))).map { it.ref })
    }

    /** Favorites are the favorites row's films and shows; its channels lead Your channels. */
    @Test fun favoritesAreTitlesOnly() {
        val h = home("favorites" to listOf(ch("c1"), film("m1"), show("s1")))
        assertEquals(listOf("m1", "s1"), HomeModel.favoriteTitles(h).map { it.ref })
    }

    /** Top rated you haven't seen, less anything in Continue Watching. */
    @Test fun topRatedUnseen() {
        val h = home("continue_watching" to listOf(film("m1")), "top_rated" to listOf(film("m1"), film("m2")))
        assertEquals(listOf("m2"), HomeModel.topRatedUnseen(h).map { it.ref })
    }

    /** New films and New episodes; an older server's recently_added is split by kind. */
    @Test fun newFilmsAndNewEpisodes() {
        val old = home("recently_added" to listOf(film("m1"), show("s1"), film("m2")))
        assertEquals(listOf("m1", "m2"), HomeModel.newFilms(old).map { it.ref })
        assertEquals(listOf("s1"), HomeModel.newEpisodes(old).map { it.ref })
        val new = home("recently_added" to listOf(film("m1")), "new_films" to listOf(film("m9")), "new_series" to listOf(show("s9")))
        assertEquals(listOf("m9"), HomeModel.newFilms(new).map { it.ref })
        assertEquals(listOf("s9"), HomeModel.newEpisodes(new).map { it.ref })
    }

    @Test fun airtimeIsHowFarThroughTheProgramme() {
        val live = HomeModel.liveCards(listOf("c1"), mapOf(nn("c1")), now).single()
        assertEquals(0.4f, HomeModel.fraction(live.now, now), 0.001f)
        assertEquals(Card.Live::class, live::class)
    }

    /** Coming soon is Library's, never Home's. */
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
        val onHome = HomeModel.continueCards(h).map { it.key } +
            HomeModel.unfinishedSeries(h).map { it.ref } +
            HomeModel.yourChannels(h, live, now).map { it.channel.ref } +
            HomeModel.newFilms(h).map { it.ref }
        assertEquals(listOf("r-a", "n-e1", "e1", "c2", "c1", "r"), onHome)
    }

    /** Wide cards and Home's backdrop never show a portrait poster. */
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

    /** Every because_you_watched row, in the server's order, channels and empty rows dropped. */
    @Test fun becauseRowsKeepTheServersOrderTitlesAndOrderOfItems() {
        val h = HomeRows(listOf(
            HomeRow("favorites", "Favorites", listOf(film("f"))),
            HomeRow("because_you_watched", "Because you watched Alpha", listOf(film("a"), ch("c"), film("b"))),
            HomeRow("because_you_watched_2", "", listOf(film("d"))),
            HomeRow("because_you_watched_3", "Because you watched Gamma", listOf(ch("c2"))),
            HomeRow("because_you_watchedX", "Not ours", listOf(film("x"))),
        ))
        val rows = HomeModel.becauseRows(h)
        assertEquals(listOf("because_you_watched", "because_you_watched_2"), rows.map { it.id })
        assertEquals(listOf("Because you watched Alpha", "Because you watched"), rows.map { it.title })
        assertEquals(listOf("a", "b"), rows[0].items.map { it.ref })
    }

    @Test fun todaysPickIsTheServersRowWithItsTitle() {
        val h = HomeRows(listOf(HomeRow("todays_pick", "Today's pick: heists", listOf(film("a"), ch("c"), show("s")))))
        val pick = HomeModel.todaysPick(h)!!
        assertEquals("Today's pick: heists", pick.title)
        assertEquals(listOf("a", "s"), pick.items.map { it.ref })
        assertEquals("Today's pick", HomeModel.todaysPick(HomeRows(listOf(HomeRow("todays_pick", "", listOf(film("a"))))))?.title)
        assertEquals(null, HomeModel.todaysPick(home("todays_pick" to listOf(ch("c")))))
        assertEquals(null, HomeModel.todaysPick(null))
    }

    @Test fun becauseRowsAreEmptyWhenTheServerSendsNone() {
        assertTrue(HomeModel.becauseRows(null).isEmpty())
        assertTrue(HomeModel.becauseRows(home("favorites" to listOf(film("f")))).isEmpty())
    }

    @Test fun readyForYouKeepsOnlyItemsWithTheirNoticeAndLeavesDismissedOnesOut() {
        val ready = { ref: String, id: String -> film(ref).copy(ready = ReadyNote(id, "requested", "In the library now")) }
        val h = home(
            "ready_for_you" to listOf(ready("a", "n1"), film("plain"), ch("c1"), ready("b", "n2"), ep("e1", "Show").copy(ready = ReadyNote("n3", "episode", "New episode: S2 E5 · Pilot"))),
        )
        assertEquals(listOf("a", "b", "e1"), HomeModel.readyForYou(h).map { it.ref })
        assertEquals(listOf("a", "e1"), HomeModel.readyForYou(h, dismissed = setOf("n2")).map { it.ref })
        assertTrue(HomeModel.readyForYou(null).isEmpty())
        assertTrue(HomeModel.readyForYou(home("favorites" to listOf(ready("f", "n9")))).isEmpty())
    }

    @Test fun aReadyCardIsNamedByItsSeriesElseItsTitle() {
        assertEquals("Show", HomeModel.readyName(ep("e1", "Show")))
        assertEquals("Film", HomeModel.readyName(LibraryItem(ref = "m", kind = "movie", title = "Film")))
        assertEquals("Pilot", HomeModel.readyName(LibraryItem(ref = "e", kind = "episode", title = "Pilot", seriesTitle = " ")))
    }

    @Test fun aFailedNowNextKeepsTheCardItHad() {
        val held = mapOf(nn("a"), nn("b"))
        val fresh = mapOf(nn("a", on = false))
        val merged = HomeModel.mergeNowNext(listOf("a", "b", "c"), held, fresh)
        assertEquals(listOf("a", "b"), merged.keys.toList())
        assertEquals(fresh["a"], merged["a"])
        assertEquals(held["b"], merged["b"])
        // A ref no longer shown is dropped.
        assertEquals(listOf("b"), HomeModel.mergeNowNext(listOf("b"), held, emptyMap()).keys.toList())
    }

    @Test fun aFailureOrAStaleEndAsksAgainInAMinute() {
        // Nothing answered: a minute, not 10.
        assertEquals(HomeModel.RETRY_MS, HomeModel.refreshInMs(emptyList(), now, failed = true))
        // The server's program ended 42 min ago (its guide is behind): a minute, not every 5 s.
        assertEquals(HomeModel.RETRY_MS, HomeModel.refreshInMs(listOf(nn("a", on = false).second), now))
        // One that ends in 8 min still sets the time; one that just ended is asked about at once (5 s floor).
        val soon = NowNext(Channel(ref = "s", title = "s"), now = Programme("2026-11-29T17:30:00Z", "2026-11-29T17:50:00Z", "Soon"))
        assertEquals(8 * 60_000L + 1000, HomeModel.refreshInMs(listOf(soon), now))
        val justEnded = NowNext(Channel(ref = "x", title = "x"), now = Programme("2026-11-29T17:00:00Z", "2026-11-29T17:41:58Z", "Ended"))
        assertEquals(5_000L, HomeModel.refreshInMs(listOf(justEnded), now))
    }

    /** Trending movies and shows: the sources' trending shelves' items of each kind, once each; other shelves aren't trending. */
    @Test fun trendingTakesTheSourcesTrendingShelvesByKind() {
        val h = HomeRows(listOf(
            HomeRow("shelf_aio_trending_movie", "Trending movies", listOf(film("m1"), film("m2"))),
            HomeRow("shelf_aio_trending_series", "Trending series", listOf(LibraryItem("s1", "series", "s1"), film("m1"))),
            HomeRow("shelf_aio_popular", "Popular movies", listOf(film("p1"))),
            HomeRow("top_rated", "Trending? no, top rated", listOf(film("t1"))),
        ))
        assertEquals(listOf("m1", "m2"), HomeModel.trending(h, "movie").map { it.ref })
        assertEquals(listOf("s1"), HomeModel.trending(h, "series").map { it.ref })
        assertTrue("no trending shelves, no row", HomeModel.trending(home("top_rated" to listOf(film("t1"))), "movie").isEmpty())
    }

    /**
     * Recent channels come from recent_channels, Favorite channels from the favorites row's channels,
     * and Your channels leaves out what those rows show while they're shown.
     */
    @Test fun channelRowsAndYourChannelsShareNoChannel() {
        val h = home(
            "favorites" to listOf(ch("f1"), film("a"), ch("f2")),
            "recent_channels" to listOf(ch("r1"), ch("f1"), ch("r1")),
            "on_now" to listOf(ch("o1"), ch("r1")),
        )
        assertEquals(listOf("r1", "f1"), HomeModel.recentChannelRefs(h))
        assertEquals(listOf("f1", "f2"), HomeModel.favoriteChannelRefs(h))
        assertEquals(listOf("f1", "f2", "r1", "o1"), HomeModel.yourChannelRefs(h))
        val both = HomeModel.channelsTaken(h, listOf("continue_watching", "recent_channels", "favorite_channels", "your_channels"))
        assertEquals(listOf("o1"), HomeModel.yourChannelRefs(h, both))
        val recentOnly = HomeModel.channelsTaken(h, listOf("recent_channels", "your_channels"))
        assertEquals(listOf("f2", "o1"), HomeModel.yourChannelRefs(h, recentOnly))
        assertEquals(emptySet<String>(), HomeModel.channelsTaken(h, listOf("your_channels")))
        // Live now only, as every channel row.
        val live = mapOf(nn("f1"), nn("f2", on = false))
        assertEquals(listOf("l-f1"), HomeModel.liveCards(HomeModel.favoriteChannelRefs(h), live, now).map { it.key })
    }

    @Test fun featuredChannelFollowsRecentThenSavedThenFirstAndWorksBeforeNowNextLoads() {
        val withRecent = home("recent_channels" to listOf(ch("r1")), "favorites" to listOf(ch("f1")), "on_now" to listOf(ch("o1")))
        assertEquals("r1", HomeModel.featuredChannel(withRecent, emptyMap())?.ref)
        val live = mapOf(nn("r1"))
        assertEquals("Show on r1", HomeModel.featuredChannel(withRecent, live, now = now)?.now?.title)

        val savedFallback = home("favorites" to listOf(ch("f1")), "on_now" to listOf(ch("o1")))
        assertEquals("f1", HomeModel.featuredChannel(savedFallback, emptyMap())?.ref)

        val firstFallback = home("on_now" to listOf(ch("o1"), ch("o2")))
        assertEquals(null, HomeModel.featuredChannel(firstFallback, emptyMap()))
        val first = io.github.reeltinee.app.api.Channel("guide", title = "First")
        assertEquals(first, HomeModel.featuredChannel(firstFallback, emptyMap(), first))
        val listing = nn(first.ref).second
        val yesterday = first.copy(now = listing.now)
        val nextHour = now.plusSeconds(30 * 60)
        assertEquals("Next on ${first.ref}", HomeModel.featuredChannel(firstFallback, mapOf(first.ref to listing), yesterday, nextHour)?.now?.title)
        assertEquals(null, HomeModel.featuredChannel(firstFallback, emptyMap(), yesterday, nextHour)?.now)

        assertEquals(null, HomeModel.featuredChannel(home("continue_watching" to listOf(film("m1"))), emptyMap()))
    }
}
