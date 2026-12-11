package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.GuideCategoryEditor
import io.github.reeltinee.app.ui.screens.LiveTv
import io.github.reeltinee.app.ui.screens.categoryEntries
import io.github.reeltinee.app.ui.screens.sortedByName
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The channels screen's lists and rows (Fjord parity, section A). */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveTvTest {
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

    @Test fun favoritesLeadThenRecentThenAllThenTheCategoriesWithCounts() {
        val entries = categoryEntries(listOf(Category("news", "News", items = 4), Category("kids", "Kids")), favorites = 3, recent = 2)
        assertEquals(listOf(LiveTv.FAVORITES, LiveTv.RECENT, null, "news", "kids"), entries.map { it.id })
        assertEquals(listOf(3, 2, null, 4, null), entries.map { it.count })
        // Nothing watched lately: no Recently watched entry.
        assertEquals(listOf(LiveTv.FAVORITES, null, "news"), categoryEntries(listOf(Category("news", "News")), 0, 0).map { it.id })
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
}
