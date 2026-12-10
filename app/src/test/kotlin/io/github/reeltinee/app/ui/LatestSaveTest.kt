package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.LatestSave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatestSaveTest {
    @Test fun savesInOrderAndSkipsOneOvertaken() = runBlocking {
        val s = LatestSave("a")
        val sent = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val first = async { s.send(s.ask(), "b") { gate.await(); sent += it } }
        yield()
        val second = s.ask()
        val third = s.ask()
        val skipped = async { s.send(second, "c") { sent += it } }
        val last = async { s.send(third, "d") { sent += it } }
        gate.complete(Unit)
        assertNull(first.await()); assertNull(skipped.await()); assertNull(last.await())
        // "c" was overtaken by "d" before its turn: never sent.
        assertEquals(listOf("b", "d"), sent)
        assertEquals("d", s.confirmed)
    }

    @Test fun onlyTheNewestFailurePutsBackWhatTheServerTook() = runBlocking {
        val s = LatestSave("a")
        // A failure already overtaken changes nothing on screen.
        val old = s.ask()
        val newer = s.ask()
        assertNull(s.send(old, "b") { error("down") })
        // The newest failing goes back to the last value the server took.
        assertEquals("a", s.send(newer, "c") { error("down") })
        assertNull(s.send(s.ask(), "e") { })
        assertEquals("e", s.send(s.ask(), "f") { error("down") })
    }

    // Review: a lost sign-in reaches the screen (which signs the app out), not only "Couldn't save".
    @Test fun aFailureIsHeard() = runBlocking {
        val s = LatestSave("a")
        val heard = mutableListOf<String?>()
        assertEquals("a", s.send(s.ask(), "b", failed = { heard += it.message }) { error("signed out") })
        assertEquals(listOf<String?>("signed out"), heard)
    }
}
