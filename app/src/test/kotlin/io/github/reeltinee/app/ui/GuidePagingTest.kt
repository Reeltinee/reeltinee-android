package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.ui.screens.GuidePaging
import io.github.reeltinee.app.ui.screens.guideGroups
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class GuidePagingTest {
    private fun row(ref: String) = GuideRow(channel = Channel(ref = ref, title = ref), programmes = emptyList())

    /** Five pages of two channels; page 2 repeats a channel from page 1 (the lineup changed between requests). */
    private val pages = mapOf(
        null to GuidePage("f", "t", listOf(row("a"), row("b")), next = "2"),
        "2" to GuidePage("f", "t", listOf(row("b"), row("c")), next = "3"),
        "3" to GuidePage("f", "t", listOf(row("d"), row("e")), next = "4"),
        "4" to GuidePage("f", "t", listOf(row("f"), row("g")), next = "5"),
        "5" to GuidePage("f", "t", listOf(row("h"), row("i")), next = null),
    )
    private val asked = mutableListOf<String?>()
    private val fetch: suspend (String?) -> GuidePage = { asked += it; pages.getValue(it) }

    @Test fun tvKeepsFiltersAndAvailableActionsBeforeServerGroups() {
        val server = listOf(Category("a", "Music"), Category("b", "Drama"))
        val groups = guideGroups(server, sports = true, recordings = true, editable = true)
        assertEquals(
            listOf("Recently watched", "Saved", "All channels", "Sports", "Recordings", "Edit categories", "Music", "Drama"),
            groups.map { it.label },
        )
        assertEquals(listOf("Sports", "Recordings", "Edit categories"), groups.filter { it.action }.map { it.label })
        assertEquals(groups.filterNot { it.action }, guideGroups(server, false, false, false))
    }

    @Test fun personalGroupsKeepMemberOrderAndSkipMissingChannels() = runBlocking {
        assertTrue(GuidePaging.personal(emptyList(), fetch).isEmpty())
        assertTrue(asked.isEmpty())
        val rows = GuidePaging.personal(listOf("d", "b", "b", "a"), fetch)
        assertEquals(listOf("d", "b", "a"), rows.map { it.channel.ref })
        assertEquals(listOf(null, "2", "3"), asked)
        assertEquals(listOf("a"), GuidePaging.personal(listOf("gone", "a"), fetch).map { it.channel.ref })
    }

    @Test fun startsWithOnePage() = runBlocking {
        val l = GuidePaging.load(emptyList(), null, 1, fetch)
        assertEquals(listOf("a", "b"), l.rows.map { it.channel.ref })
        assertEquals("2", l.next)
        assertEquals(listOf<String?>(null), asked)
    }

    @Test fun openingReachesTheFeaturedChannelAndKeepsTheNextCursor() = runBlocking {
        val found = GuidePaging.loadThrough(emptyList(), null, 1, "d", fetch)
        assertEquals(listOf(null, "2", "3"), asked)
        assertEquals("4", found.next)
        assertEquals(3, found.rows.indexOfFirst { it.channel.ref == "d" })
        val missing = GuidePaging.loadThrough(emptyList(), null, 1, "gone", fetch)
        assertEquals("a", missing.rows.first().channel.ref)
        assertNull(missing.next)
    }

    @Test fun moreAddsTheNextPageWithoutRepeatingAChannel() = runBlocking {
        val first = GuidePaging.load(emptyList(), null, 1, fetch)
        val more = GuidePaging.load(first.rows, first.next, first.rows.size + 1, fetch)
        assertEquals(listOf("a", "b", "c"), more.rows.map { it.channel.ref })
        assertEquals("3", more.next)
    }

    @Test fun aRefreshLoadsAsManyChannelsAsWereLoaded() = runBlocking {
        val l = GuidePaging.load(emptyList(), null, 5, fetch)
        assertEquals(listOf("a", "b", "c", "d", "e"), l.rows.map { it.channel.ref })
        assertEquals("4", l.next)
        assertEquals(listOf(null, "2", "3"), asked)
    }

    @Test fun theLastPageHasNoNext() = runBlocking {
        val l = GuidePaging.load(emptyList(), null, 100, fetch)
        assertEquals(9, l.rows.size)
        assertNull(l.next)
    }

    @Test fun wantsMoreNearTheEndOnly() {
        assertFalse(GuidePaging.wantsMore(lastVisible = 10, loaded = 100, hasNext = true))
        assertTrue(GuidePaging.wantsMore(lastVisible = 80, loaded = 100, hasNext = true))
        assertFalse(GuidePaging.wantsMore(lastVisible = 99, loaded = 100, hasNext = false))
        assertTrue(GuidePaging.wantsMore(lastVisible = 1999, loaded = 2000, hasNext = true))
    }

    @Test fun sparseRefreshReachesTheLastLoadedChannelBeyondTwentyFivePages() = runBlocking {
        val refreshed = GuidePaging.load(emptyList(), null, 2101) { cursor ->
            val offset = cursor?.toInt() ?: 0
            GuidePage("f", "t", (offset until offset + 70).map { row("c$it") }, next = (offset + 70).toString())
        }
        assertEquals(2170, refreshed.rows.size)
        assertEquals("2170", refreshed.next)
    }

    @Test fun refreshIsDueHalfAnHourAfterLoading() {
        val at = Instant.parse("2026-12-08T10:00:00Z")
        assertEquals(Duration.ofMinutes(20), GuidePaging.refreshIn(at, at.plusSeconds(600)))
        assertEquals(Duration.ZERO, GuidePaging.refreshIn(at, at.plus(Duration.ofHours(30))))
    }

    @Test fun aRepeatedCursorStopsTheLoad() = runBlocking {
        var calls = 0
        val l = GuidePaging.load(emptyList(), null, 100) { calls++; GuidePage("f", "t", listOf(row("a")), next = "same") }
        assertEquals(listOf("a"), l.rows.map { it.channel.ref })
        assertEquals(2, calls)
    }
}
