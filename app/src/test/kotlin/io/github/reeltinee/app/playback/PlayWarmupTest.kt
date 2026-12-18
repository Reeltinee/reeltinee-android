package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.PlayRequest
import io.github.reeltinee.app.api.PrepareResult
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.HomeModel
import io.github.reeltinee.app.ui.screens.TitlePage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayWarmupTest {
    private var now = 1_000_000L
    private val sent = mutableListOf<PlayRequest>()
    private var answer: suspend () -> PrepareResult = { PrepareResult(true, "direct") }
    private var allowed = true
    private val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())

    private fun warmup(server: String = "https://a.example") =
        PlayWarmup(server, send = { sent += it; answer() }, allowed = { allowed }, clock = { now })

    private fun req(ref: String, at: Long = 0) = ReeltineeClient.titleRequest(ref, profile, at)

    @After fun forget() = PlayWarmup.forgetUnsupported()

    @Test fun oncePerItemEveryFiveMinutes() = runBlocking {
        val w = warmup()
        assertTrue(w.warm(req("m1")))
        now += 2_000
        assertFalse(w.warm(req("m1", 30_000)))
        now += PlayWarmup.ITEM_GAP_MS - 2_001
        assertFalse(w.warm(req("m1")))
        now += 1
        assertTrue(w.warm(req("m1")))
        assertEquals(2, sent.size)
    }

    @Test fun atMostTwoASecond() = runBlocking {
        val w = warmup()
        assertTrue(w.warm(req("a")))
        now += 100
        assertTrue(w.warm(req("b")))
        now += 100
        assertFalse(w.warm(req("c")))
        // A second after the first, one more may go; "c" wasn't counted, so it can.
        now += 800
        assertTrue(w.warm(req("c")))
        assertFalse(w.warm(req("d")))
        assertEquals(listOf("a", "b", "c"), sent.map { it.item })
    }

    @Test fun noneWhileTheGateIsShut() = runBlocking {
        val w = warmup()
        allowed = false
        assertFalse(w.warm(req("m1")))
        allowed = true
        // A refused warm-up isn't counted against the item.
        assertTrue(w.warm(req("m1")))
    }

    @Test fun theGate() {
        assertTrue(WarmupGate.allowed(metered = false, dataSaver = false, playing = false))
        assertFalse(WarmupGate.allowed(metered = true, dataSaver = false, playing = false))
        assertFalse(WarmupGate.allowed(metered = false, dataSaver = true, playing = false))
        assertFalse(WarmupGate.allowed(metered = false, dataSaver = false, playing = true))
        assertFalse(WarmupGate.allowed(metered = false, dataSaver = false, playing = false, casting = true))
    }

    @Test fun nowPlayingCountsEachPlayer() {
        val a = Any()
        val b = Any()
        NowPlaying.set(a, true)
        NowPlaying.set(b, true)
        NowPlaying.set(a, false)
        assertTrue(NowPlaying.any)
        NowPlaying.set(b, false)
        assertFalse(NowPlaying.any)
    }

    @Test fun anOlderServerIsNotAskedAgain() = runBlocking {
        for (status in listOf(404, 405)) {
            PlayWarmup.forgetUnsupported()
            sent.clear()
            answer = { throw ClientError.Server(status, "http", "no") }
            val w = warmup()
            assertTrue(w.warm(req("m1")))
            now += 1_000
            assertTrue(w.off)
            assertFalse(w.warm(req("m2")))
            // For the app session, across sign-ins to the same server; another server still is.
            assertFalse(warmup().warm(req("m3")))
            answer = { PrepareResult(true) }
            assertTrue(warmup("https://b.example").warm(req("m4")))
            assertEquals(listOf("m1", "m4"), sent.map { it.item })
            now += 1_000
        }
    }

    @Test fun otherFailuresAreIgnored() = runBlocking {
        val w = warmup()
        answer = { throw ClientError.Busy(3) }
        assertTrue(w.warm(req("m1")))
        answer = { throw ClientError.Server(500, "internal", "oops") }
        now += 1_000
        assertTrue(w.warm(req("m2")))
        answer = { throw java.io.IOException("offline") }
        now += 1_000
        assertTrue(w.warm(req("m3")))
        assertFalse(w.off)
    }

    @Test fun whatEachPlaceWarms() {
        // A title page: its Play (from where it was left; from the start once watched); a show's up next.
        assertEquals("m1" to 90_000L, TitlePage.warmTarget("movie", "m1", 90_000, null))
        assertEquals("e1" to 0L, TitlePage.warmTarget("episode", "e1", 0, null))
        val ep = LibraryItem(ref = "e7", kind = "episode", title = "Seven")
        assertEquals("e7" to 12_000L, TitlePage.warmTarget("series", "s1", 0, TitlePage.UpNext(ep, 12_000, 1)))
        assertNull(TitlePage.warmTarget("series", "s1", 0, null))
        // Continue Watching: where the card resumes, a next episode from its start, no channel.
        assertEquals("e7" to 0L, HomeModel.warmTarget(HomeModel.Card.Next(ep)))
        assertEquals("e7" to 5_000L, HomeModel.warmTarget(HomeModel.Card.Resume(ep.copy(positionMs = 5_000))))
    }
}
