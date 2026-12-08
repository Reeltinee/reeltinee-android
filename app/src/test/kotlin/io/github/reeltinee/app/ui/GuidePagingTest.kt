package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.ui.screens.GuidePaging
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

    @Test fun startsWithOnePage() = runBlocking {
        val l = GuidePaging.load(emptyList(), null, 1, fetch)
        assertEquals(listOf("a", "b"), l.rows.map { it.channel.ref })
        assertEquals("2", l.next)
        assertEquals(listOf<String?>(null), asked)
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
        assertFalse(GuidePaging.wantsMore(lastVisible = 1999, loaded = GuidePaging.MAX, hasNext = true))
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
