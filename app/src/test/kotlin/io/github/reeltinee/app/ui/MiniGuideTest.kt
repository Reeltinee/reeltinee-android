package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.MiniWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class MiniGuideTest {
    private val start = Instant.parse("2026-12-01T12:00:00Z")
    private val now = start.plusSeconds(600)
    private val window = MiniWindow(now)
    private fun program(from: Long, to: Long) =
        Programme(start.plusSeconds(from * 60).toString(), start.plusSeconds(to * 60).toString(), "Program $from")

    private fun row(ref: String, vararg programs: Programme) =
        GuideRow(Channel(ref, title = ref), programs.toList())

    @Test fun openingUsesTheAdjacentChannelAndKeepsThreeRowsAtEitherEnd() {
        val rows = listOf(row("a"), row("b"), row("c"), row("d"))
        assertEquals(0, window.opening(rows, "b", -1))
        assertEquals(2, window.opening(rows, "b", 1))
        assertEquals(0, window.opening(rows, "a", -1))
        assertEquals(3, window.opening(rows, "d", 1))
        assertEquals(0..2, window.visible(4, 0))
        assertEquals(1..3, window.visible(4, 2))
        assertEquals(1..3, window.visible(4, 3))
        assertEquals(0..0, window.visible(1, 0))
        assertEquals(IntRange.EMPTY, window.visible(0, 0))
    }

    @Test fun anIncompletePageNeverSelectsAnUnrelatedChannel() {
        val first = listOf(row("a"), row("b"))
        assertNull(window.opening(first, "c", -1, hasMore = true))
        assertNull(window.opening(first, "b", 1, hasMore = true))
        assertEquals(1, window.opening(first + row("c"), "c", -1, hasMore = true))
    }

    @Test fun timeStaysBetweenNowAndTheEndOfTheTwoHourWindow() {
        val first = program(-30, 30)
        val second = program(30, 60)
        val last = program(60, 120)
        val a = row("a", program(-60, -30), first, second, last, program(120, 180))
        assertEquals(listOf(first, second, last), window.blocks(a))
        assertEquals(now, window.move(a, now, -1))
        val next = window.move(a, now, 1)
        assertEquals(second, window.selected(a, next))
        assertEquals(now, window.move(a, next, -1))
        val later = window.move(a, next, 1)
        assertEquals(last, window.selected(a, later))
        assertEquals(later, window.move(a, later, 1))
        val b = row("b", program(0, 45), program(45, 150))
        assertEquals(program(45, 150), window.selected(b, later))
        assertNull(window.selected(row("empty"), now))
        assertEquals(0.5f, window.fraction(later), 0.001f)
    }
}
