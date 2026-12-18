package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.InstantToggle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstantToggleTest {
    @Test fun flipsAtOnceAndSavesOneAtATimeTheNewestLast() = runBlocking {
        val sent = mutableListOf<Boolean>()
        val gate = CompletableDeferred<Unit>()
        val t = InstantToggle(false, "Couldn't change Favorite.") { if (sent.isEmpty()) { sent += it; gate.await() } else sent += it }
        val first = t.toggle(this)
        assertTrue(t.shown)
        yield()
        // Three more presses while the first save is on its way: only the newest wanted state goes next.
        val queued = listOf(t.toggle(this), t.toggle(this), t.toggle(this))
        assertFalse(t.shown)
        yield()
        assertEquals(listOf(true), sent)
        gate.complete(Unit)
        first.join(); queued.forEach { it.join() }
        assertEquals(listOf(true, false), sent)
        assertFalse(t.shown)
        assertNull(t.error)
    }

    @Test fun aFailedSaveRollsBackAndSaysSo() = runBlocking {
        val failures = mutableListOf<Exception>()
        val t = InstantToggle(true, "Couldn't change Watched. Try again.") { throw java.io.IOException("offline") }
        t.toggle(this) { failures += it }.join()
        assertTrue(t.shown)
        assertEquals("Couldn't change Watched. Try again.", t.error)
        assertEquals(1, failures.size)
        // The next press clears the line.
        val again = t.toggle(this) { failures += it }
        assertNull(t.error)
        assertFalse(t.shown)
        again.join()
        assertTrue(t.shown)
    }

    @Test fun anOvertakenFailureLeavesTheNewerChoice() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val t = InstantToggle(false, "Couldn't change Favorite.") {
            calls++
            if (calls == 1) { gate.await(); throw java.io.IOException("offline") }
        }
        val first = t.toggle(this)
        yield()
        val second = t.toggle(this)
        gate.complete(Unit)
        first.join(); second.join()
        // The first save failed, but a newer one (back to off) was wanted and saved: no rollback, no error.
        assertFalse(t.shown)
        assertNull(t.error)
        assertEquals(2, calls)
    }
}
