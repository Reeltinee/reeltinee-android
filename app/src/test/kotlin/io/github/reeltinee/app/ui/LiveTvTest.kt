package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.ItemPage
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.GuideCategoryEditor
import io.github.reeltinee.app.ui.screens.ChannelLineup
import io.github.reeltinee.app.ui.screens.LivePreview
import io.github.reeltinee.app.ui.screens.LiveTv
import io.github.reeltinee.app.ui.screens.channelPages
import io.github.reeltinee.app.ui.screens.categoryEntries
import io.github.reeltinee.app.ui.screens.followsRows
import io.github.reeltinee.app.ui.screens.sortedByName
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** The channels screen's lists and rows (Fjord parity, section A). */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveTvTest {
    @Test fun channelPagesPassTwoThousandAndKeepResultsOnBrokenCursor() = runTest {
        val sizes = mutableListOf<Int>()
        val failure = runCatching {
            channelPages({ cursor ->
                val start = cursor?.toInt() ?: 0
                val page = (start until start + 500).map { row("c$it").channel }
                page + row("c0").channel to minOf(start + 500, 2000).toString()
            }) { sizes += it.size }
        }
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf(500, 1000, 1500, 2000, 2500), sizes)
    }

    private fun row(ref: String, vararg programmes: Programme) = GuideRow(Channel(ref, title = ref.uppercase()), programmes.toList())
    private fun prog(title: String, start: String, stop: String) = Programme(start, stop, title)
    private fun channelItem(ref: String) = LibraryItem(ref = ref, kind = "channel", title = ref)

    private val home = HomeRows(listOf(
        HomeRow("favorites", items = listOf(channelItem("c3"), LibraryItem(ref = "m1", kind = "movie", title = "Film"), channelItem("c1"))),
        HomeRow("recent_channels", items = listOf(channelItem("c2"), channelItem("c2"))),
    ))

    /** Two pages of All channels (c1, c2 | c3, c4); a category asks for its own. */
    private class FakeGuide {
        val asked = mutableListOf<Pair<String?, String?>>()
        fun page(category: String?, cursor: String?): GuidePage {
            asked += category to cursor
            fun r(ref: String) = GuideRow(Channel(ref, title = ref), emptyList())
            return when {
                category == "news" -> GuidePage("a", "b", listOf(r("c2")))
                cursor == null -> GuidePage("a", "b", listOf(r("c1"), r("c2")), next = "p2")
                else -> GuidePage("a", "b", listOf(r("c3"), r("c4")))
            }
        }
    }

    private fun kotlinx.coroutines.test.TestScope.tv(guide: FakeGuide) = LiveTv(
        this,
        loadCategories = { listOf(Category("news", "News", items = 1), Category("kids", "Kids")) },
        loadHome = { home },
        loadGuide = { _, _, category, cursor -> guide.page(category, cursor) },
    )

    @Test fun savedChannelsPassTheHomeSampleAndRetryAPartialList() = runTest {
        var offline = true
        val tv = LiveTv(
            this, loadCategories = { emptyList() }, loadHome = { home },
            loadGuide = { _, _, _, _ -> GuidePage("a", "b", emptyList()) },
            loadFavorites = { cursor ->
                if (cursor == null) ItemPage((1..500).map { channelItem("c$it") }, next = "more")
                else if (offline) error("offline")
                else ItemPage(listOf(channelItem("c501")))
            },
        )
        tv.start()
        advanceUntilIdle()
        assertTrue(tv.savedFailed)
        assertEquals(500, tv.favorites.size)
        offline = false
        tv.refreshFavorites()
        advanceUntilIdle()
        assertFalse(tv.savedFailed)
        assertEquals("c501", tv.savedChannels?.last()?.ref)
        assertEquals(501, tv.favorites.size)
    }

    @Test fun personalRowsFollowTheMembersOrderBeforeAllAndTheCategories() {
        val entries = categoryEntries(listOf(Category("news", "News", items = 4), Category("kids", "Kids")), favorites = 3, recent = 2)
        assertEquals(listOf(LiveTv.RECENT, LiveTv.FAVORITES, null, "news", "kids"), entries.map { it.id })
        assertEquals(listOf(2, 3, null, 4, null), entries.map { it.count })
        val personal = categoryEntries(emptyList(), 2, 3, 4, listOf("your_channels", "favorite_channels"))
        assertEquals(listOf(LiveTv.YOURS, LiveTv.FAVORITES, null), personal.map { it.id })
        // Nothing watched lately: no Recently watched entry.
        assertEquals(listOf(LiveTv.FAVORITES, null, "news"), categoryEntries(listOf(Category("news", "News")), 0, 0).map { it.id })
    }

    @Test fun remoteKeysCrossPageBoundariesInBothDirections() = runTest {
        val t = tv(FakeGuide())
        t.reload()
        assertEquals("c3", t.acrossBoundary("c2", 1)?.ref)
        t.reload()
        assertEquals("c4", t.acrossBoundary("c1", -1)?.ref)
        assertEquals("c1", t.acrossBoundary("c4", 1)?.ref)
    }

    @Test fun guideContinuationKeepsTheWindowAndCategoryAcrossHandoffs() = runTest {
        val from = Instant.parse("2026-12-28T12:00:00Z")
        val to = from.plusSeconds(3600)
        val source = ChannelLineup(listOf(row("a")), "news", "second", from, to)
        val tv = LiveTv(this, { emptyList() }, { home }, { start, end, category, cursor ->
            assertEquals(from, start)
            assertEquals(to, end)
            assertEquals("news", category)
            when (cursor) {
                "second" -> GuidePage("x", "y", listOf(row("b")), next = "third")
                "third" -> GuidePage("x", "y", listOf(row("c")))
                else -> error("Unexpected cursor $cursor")
            }
        })
        val guide = tv.browser(this, source)
        assertEquals("b", guide.acrossBoundary("a", 1)?.ref)
        val restored = tv.browser(this, guide.snapshot())
        assertEquals("c", restored.acrossBoundary("a", -1)?.ref)
        assertEquals(listOf("a", "b", "c"), restored.lineup().map { it.ref })
        assertEquals("third", guide.snapshot().cursor)
        assertNull(restored.snapshot().cursor)
    }

    @Test fun surfingUsesTheOpenedListOrFallsBackToTheGuide() {
        val list = listOf("a", "b", "c").map { Channel(it, title = it) }
        assertTrue(LiveTv.needsGuide(list.take(1), "a"))
        assertTrue(LiveTv.needsGuide(list, "missing"))
        assertFalse(LiveTv.needsGuide(list, "b"))
        assertEquals("b", LiveTv.adjacent(list, "a", 1)?.ref)
        assertEquals("c", LiveTv.adjacent(list, "a", -1)?.ref)
        assertEquals("a", LiveTv.adjacent(list, "missing", 1)?.ref)
        assertEquals("c", LiveTv.adjacent(list, "missing", -1)?.ref)
    }

    @Test fun yourChannelsCombinesSavedAndRecentWithoutRepeatingVisibleRows() = runTest {
        val t = tv(FakeGuide())
        t.start()
        advanceUntilIdle()
        assertTrue(t.yours.isEmpty())
        t.updateOrder(listOf("your_channels", "recent_channels"))
        assertEquals(listOf("c3", "c1"), t.yours)
        t.choose(LiveTv.YOURS)
        advanceUntilIdle()
        assertEquals(t.yours, t.lineup().map { it.ref })
        t.updateOrder(listOf("recent_channels"))
        assertEquals(null, t.category)
    }

    @Test fun favoritesAndRecentComeFromHomesChannelRows() = runTest {
        val t = tv(FakeGuide())
        t.start()
        advanceUntilIdle()
        assertEquals(listOf("c3", "c1"), t.favorites)
        assertEquals(listOf("c2"), t.recent)
        assertEquals(listOf("news", "kids"), t.categories.map { it.id })
        // All channels first: one page, the next asked as the list nears its end.
        assertEquals(listOf("c1", "c2"), t.rows?.map { it.channel.ref })
        t.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2", "c3", "c4"), t.rows?.map { it.channel.ref })
    }

    @Test fun favoritesReadAllChannelsUntilEveryStarredOneCameInTheirOrder() = runTest {
        val guide = FakeGuide()
        val t = tv(guide)
        t.start()
        advanceUntilIdle()
        guide.asked.clear()
        t.choose(LiveTv.FAVORITES)
        advanceUntilIdle()
        assertEquals(listOf("c3", "c1"), t.rows?.map { it.channel.ref })
        assertEquals(listOf<Pair<String?, String?>>(null to null, null to "p2"), guide.asked)
    }

    @Test fun aCategoryAsksForItsOwnChannels() = runTest {
        val guide = FakeGuide()
        val t = tv(guide)
        t.start()
        advanceUntilIdle()
        val before = t.loads
        t.choose("news")
        advanceUntilIdle()
        assertEquals(listOf("c2"), t.rows?.map { it.channel.ref })
        assertEquals(before + 1, t.loads)
        assertNull(t.message)
    }

    @Test fun noFavoritesSaysHowToAddOne() = runTest {
        val t = LiveTv(this, loadCategories = { emptyList() }, loadHome = { HomeRows(emptyList()) }, loadGuide = { _, _, _, _ -> error("not asked") })
        t.start()
        advanceUntilIdle()
        t.choose(LiveTv.FAVORITES)
        advanceUntilIdle()
        assertEquals(emptyList<GuideRow>(), t.rows)
        assertEquals(LiveTv.emptyText(LiveTv.FAVORITES), t.message)
    }

    @Test fun theLineupCarriesWhatsOnNow() {
        val now = Instant.parse("2026-12-10T20:15:00Z")
        val r = row("c1", prog("Before", "2026-12-10T19:00:00Z", "2026-12-10T20:00:00Z"), prog("News", "2026-12-10T20:00:00Z", "2026-12-10T21:08:00Z"), prog("Late", "2026-12-10T21:08:00Z", "2026-12-10T22:00:00Z"))
        assertEquals("News", LiveTv.on(r, now)?.title)
        assertEquals("Late", LiveTv.upNext(r, now)?.title)
        val news = LiveTv.on(r, now)!!
        assertEquals("1 min left", LiveTv.minutesLeft(news, news.stopAt.minusMillis(1)))
        assertEquals("Ended", LiveTv.minutesLeft(news, news.stopAt))
        assertEquals("1 min left", Format.timeLeft(65_000, 64_999))
        assertEquals("1 h left", Format.timeLeft(3_600_000, null))
        assertNull(Format.timeLeft(65_000, 65_000))
        assertNull(Format.timeLeft(null, 0))
        assertEquals("1 h left", LiveTv.minutesLeft(news, news.stopAt.minusSeconds(3599)))
        assertEquals("1 h 1 min left", LiveTv.minutesLeft(news, news.stopAt.minusSeconds(3601)))
        assertEquals("1 h", Format.minutes(3_600_000))
        assertEquals("53 min left", LiveTv.minutesLeft(LiveTv.on(r, now)!!, now))
        assertEquals("1 h 8 min left", LiveTv.minutesLeft(LiveTv.on(r, now)!!, Instant.parse("2026-12-10T20:00:00Z")))
        assertEquals(15f / 68f, LiveTv.progress(LiveTv.on(r, now)!!, now), 0.001f)
    }

    @Test fun theWindowRunsFromTheHalfHourToFourHoursOn() {
        val (from, to) = LiveTv.window(Instant.parse("2026-12-10T20:47:10Z"))
        assertEquals(Instant.parse("2026-12-10T20:30:00Z"), from)
        assertEquals(Instant.parse("2026-12-11T00:47:10Z"), to)
    }

    @Test fun sortedByNameIgnoresCase() {
        assertTrue(sortedByName(listOf(Category("a", "kids"), Category("b", "News"))))
        assertFalse(sortedByName(listOf(Category("b", "News"), Category("a", "Kids"))))
    }

    @Test fun byNameKeepsHiddenOnesHiddenAndWithNoneHiddenSavesTheDefault() = runTest {
        val saves = mutableListOf<List<GuideCategoryPref>?>()
        var all = listOf(Category("news", "News", false), Category("kids", "Kids", true), Category("art", "Art", false))
        val editor = GuideCategoryEditor(this, loadPrefs = { Preferences(guideCategories = emptyList()) }, loadAll = { all }, save = { saves += it })
        editor.sortByName()
        advanceUntilIdle()
        assertEquals(listOf("art", "kids", "news"), editor.list?.map { it.id })
        assertEquals(listOf(GuideCategoryPref("art", false), GuideCategoryPref("kids", true), GuideCategoryPref("news", false)), saves.last())
        all = listOf(Category("news", "News", false), Category("art", "Art", false))
        val again = GuideCategoryEditor(this, loadPrefs = { Preferences(guideCategories = emptyList()) }, loadAll = { all }, save = { saves += it })
        again.sortByName()
        advanceUntilIdle()
        assertNull(saves.last())
    }

    @Test fun rowsAreFetchedAgainQuietlyBeforeTheirGuideWindowRunsOut() = runTest {
        val guide = FakeGuide()
        val t = tv(guide)
        t.start()
        advanceUntilIdle()
        t.loadMore()
        advanceUntilIdle()
        val loads = t.loads
        guide.asked.clear()
        // An hour on, the window still has hours left: nothing asked.
        t.freshen(Instant.now().plus(Duration.ofHours(1)))
        advanceUntilIdle()
        assertTrue(guide.asked.isEmpty())
        // Three and a half hours on (or the next day, back from the background): asked again,
        // both pages that were shown, with the old rows on screen meanwhile and focus left alone.
        t.freshen(Instant.now().plus(Duration.ofMinutes(210)))
        assertEquals(listOf("c1", "c2", "c3", "c4"), t.rows?.map { it.channel.ref })
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, String?>>(null to null, null to "p2"), guide.asked)
        assertEquals(listOf("c1", "c2", "c3", "c4"), t.rows?.map { it.channel.ref })
        assertEquals(loads, t.loads)
        // The new window counts from then: the next tick asks nothing.
        guide.asked.clear()
        t.freshen(Instant.now().plus(Duration.ofMinutes(211)))
        advanceUntilIdle()
        assertTrue(guide.asked.isEmpty())
    }

    @Test fun aFailedFirstPageRetriesOnReopenAndOnReselect() = runTest {
        var asked = 0
        val tv = LiveTv(
            this, loadCategories = { emptyList() }, loadHome = { HomeRows(emptyList()) },
            loadGuide = { _, _, _, _ ->
                if (++asked < 3) error("offline")
                GuidePage("a", "b", listOf(row("c1")))
            },
        )
        tv.start()
        advanceUntilIdle()
        assertEquals("offline", tv.message)
        tv.start()
        advanceUntilIdle()
        assertEquals(2, asked)
        tv.choose(tv.category)
        advanceUntilIdle()
        assertEquals(listOf("c1"), tv.rows?.map { it.channel.ref })
    }

    @Test fun aFailedFreshenKeepsTheRowsAndTriesAgainNextTick() = runTest {
        var fail = false
        var asked = 0
        val t = LiveTv(
            this, loadCategories = { emptyList() }, loadHome = { HomeRows(emptyList()) },
            loadGuide = { _, _, _, _ -> asked++; if (fail) error("offline") else GuidePage("a", "b", listOf(row("c1"))) },
        )
        t.start()
        advanceUntilIdle()
        fail = true
        t.freshen(Instant.now().plus(Duration.ofHours(5)))
        advanceUntilIdle()
        assertEquals(listOf("c1"), t.rows?.map { it.channel.ref })
        fail = false
        t.freshen(Instant.now().plus(Duration.ofHours(5)))
        advanceUntilIdle()
        assertEquals(3, asked)
    }

    @Test fun leavingRefusesPendingAndRestoredPreviewTunesUntilMoveOrSelect() {
        val one = Channel("one", title = "One")
        val two = Channel("two", title = "Two")
        var attempts = 0
        val preview = LivePreview { attempts++; error("decoder requested") }
        preview.last = one.ref
        preview.expanded = true
        preview.leave()
        preview.tune(two) // a pending dwell
        preview.navigating()
        preview.focused(one.ref) // even after a key press, the same row isn't a move
        preview.tune(one)
        preview.background()
        preview.resume()
        preview.tune(one)
        assertEquals(0, attempts)
        preview.focused(two.ref) // automatic restoration to a different row
        preview.tune(two)
        assertEquals(0, attempts)
        preview.navigating()
        preview.focused(two.ref)
        runCatching { preview.tune(two) }
        assertEquals(1, attempts)
        preview.leave()
        runCatching { preview.tune(one, selected = true) }
        assertEquals(2, attempts)
    }

    @Test fun aPreviewWaitingToTuneDoesNotStartInTheBackground() {
        var made = 0
        val preview = LivePreview { made++; error("no player in a unit test") }
        preview.background()
        preview.tune(Channel("c1", title = "C1"))
        assertEquals(0, made)
        assertNull(preview.channel)
        preview.resume()
        assertTrue(runCatching { preview.tune(Channel("c1", title = "C1")) }.isFailure)
        assertEquals(1, made)
    }

    @Test fun theSwitcherFollowsLiveTvsRowsOnlyWhenItShowsThem() {
        fun ch(vararg refs: String) = refs.map { Channel(it, title = it) }
        assertTrue(followsRows(ch("c1", "c2"), listOf("c1", "c2", "c3")))
        assertTrue(followsRows(ch("c1", "c2"), listOf("c1", "c2")))
        // Home's channels, or another category: not Live TV's list, so it doesn't page.
        assertFalse(followsRows(ch("c2", "c1"), listOf("c1", "c2", "c3")))
        assertFalse(followsRows(ch("c1", "c2", "c3"), listOf("c1", "c2")))
        assertFalse(followsRows(ch("c1"), null))
        assertFalse(followsRows(emptyList(), listOf("c1")))
    }
}
