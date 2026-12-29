package io.github.reeltinee.app.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.test.utils.FakeMediaSource
import androidx.media3.test.utils.FakeTimeline
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * The controller on the device against a fake server (MockWebServer) and
 * Media3's fake player and sources: a ticket the server lost is asked for
 * again where the play was, with "Reconnecting…" meanwhile; a deliberate end
 * is shown, not undone; and the schedule gives up into Try again. Timings are
 * shortened ([timing]); the real ones are RetuneScheduleTest's.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PlayerControllerRecoveryTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<Pair<String, String>>()
    private val tickets = AtomicInteger()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val controllers = mutableListOf<PlayerController>()

    private val timing = RecoveryTiming(
        delaysMs = listOf(0, 200, 300, 400),
        minimumSpacingMs = 200,
        patienceMs = 6_000,
        patienceBeforePictureMs = 4_000,
        healthyAfterMs = 1_000,
        liveStallMs = 1_000,
        liveStartStallMs = 1_500,
        progressEveryMs = 300,
        watchEveryMs = 100,
    )

    /** The play request's answer for the first [playFailures] tries, instead of a ticket. */
    @Volatile private var playFailure: (() -> MockResponse)? = null
    @Volatile private var playFailures = 0
    /** After the first ticket, the play request answers 502 (the server never comes back). */
    @Volatile private var deadServer = false
    @Volatile private var progressGone = false
    @Volatile private var progressEnded = false
    @Volatile private var live = false
    /** The seek request's answer: a refusal ([seekRefusal] status) instead of the server's move. */
    @Volatile private var seekRefusal: Int? = null
    /** Every ticket's media fails with an older server's 404. */
    @Volatile private var legacy404 = false
    /** Tickets whose media fails with the server's 410. */
    private val deadTickets: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    /** Tickets whose media never prepares (a stalled channel). */
    private val stalledTickets: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += "${request.method} $path" to (request.body?.utf8() ?: "")
                return when {
                    path == "/api/v1/me/preferences" -> json(200, "{}")
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/playback" -> {
                        val failure = playFailure
                        if (failure != null && playFailures-- > 0) return failure()
                        if (deadServer && tickets.get() > 0) return json(502, "")
                        val id = "t${tickets.incrementAndGet()}"
                        json(200, """{"id":"$id","method":"hls","url":"/api/v1/playback/$id/main.m3u8","live":$live}""")
                    }
                    path.endsWith("/seek") && seekRefusal != null ->
                        json(seekRefusal!!, """{"error":{"code":"forbidden","message":"that part isn't kept"}}""")
                    path.endsWith("/progress") && progressEnded ->
                        json(409, """{"error":{"code":"ticket_ended","message":"your account started another play, so this one stopped"}}""")
                    path.endsWith("/progress") && progressGone ->
                        json(410, """{"error":{"code":"ticket_gone","message":"this playback session has ended; start it again"}}""")
                    else -> MockResponse.Builder().code(204).build()
                }
            }
        }
        server.start()
    }

    @After fun stop() {
        main { controllers.forEach { it.release() } }
        scope.cancel()
        server.close()
    }

    /** A Media3 source per ticket: dead tickets fail as the server answers, stalled ones never prepare. */
    private inner class Sources : MediaSource.Factory {
        override fun setDrmSessionManagerProvider(p: DrmSessionManagerProvider) = this
        override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = this
        override fun getSupportedTypes() = intArrayOf(C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_OTHER)
        override fun createMediaSource(item: MediaItem): MediaSource {
            val uri = item.localConfiguration!!.uri
            val id = uri.pathSegments[3]
            val status = if (legacy404) 404 else 410
            return when {
                legacy404 || id in deadTickets -> object : FakeMediaSource(null) {
                    override fun maybeThrowSourceInfoRefreshError() {
                        throw HttpDataSource.InvalidResponseCodeException(status, "Gone", null, emptyMap(), DataSpec(uri), ByteArray(0))
                    }
                }
                id in stalledTickets -> FakeMediaSource(null)
                else -> FakeMediaSource(FakeTimeline(FakeTimeline.TimelineWindowDefinition.Builder()
                    .setDurationUs(3_600_000_000L).setLive(live).setDynamic(live).build()))
            }
        }
    }

    private fun <T> main(block: () -> T): T {
        var out: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { out = runCatching(block) }
        return out!!.getOrThrow()
    }

    private fun controller(): PlayerController = main {
        val client = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        PlayerController(
            context, client, DeviceProfile("t", listOf("hls"), emptyList(), emptyList()), scope,
            newPlayer = { TestExoPlayerBuilder(it).setClock(Clock.DEFAULT).setMediaSourceFactory(Sources()).build() },
            timing = timing,
        ).also { controllers += it }
    }

    private fun until(timeoutMs: Long = 15_000, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!main(done)) {
            assertTrue("timed out", System.currentTimeMillis() < deadline)
            Thread.sleep(20)
        }
    }

    private fun plays() = requests.filter { it.first == "POST /api/v1/playback" }
    private fun ready(c: PlayerController) = c.player.playbackState == Player.STATE_READY

    @Test fun aGoneTicketIsAskedForAgainWhereThePlayWas() {
        deadTickets += "t1"
        val c = controller()
        main { c.play(Source.Title("m1", 60_000)) }
        until { plays().size >= 2 && ready(c) && !c.reconnecting }
        assertTrue(plays()[1].second, plays()[1].second.contains("\"start_ms\":60000"))
        assertTrue(requests.any { it.first == "DELETE /api/v1/playback/t1" && it.second.contains("60000") })
        assertEquals("t2", c.ticket?.id)
        assertFalse(c.failed)
        assertNull("Reconnecting… goes once the new ticket plays", c.message)
    }

    @Test fun aProgressReportSayingTicketGoneReTicketsAndStaysPaused() {
        val c = controller()
        main { c.play(Source.Title("m1", 0)) }
        until { ready(c) }
        main { c.player.pause() }
        progressGone = true
        until { plays().size >= 2 }
        progressGone = false
        until { c.ticket?.id == "t2" && ready(c) && !c.reconnecting }
        assertFalse(c.failed)
        assertFalse(main { c.player.playWhenReady })
        assertNull(c.message)
    }

    @Test fun aDeliberateEndShowsTheServersMessageAndStops() {
        val c = controller()
        main { c.play(Source.Title("m1", 0)) }
        until { ready(c) }
        progressEnded = true
        until { c.failed }
        assertEquals("your account started another play, so this one stopped", c.message)
        // Not asked for again: two devices of one account would keep replacing each other.
        Thread.sleep(2_000)
        assertEquals(1, plays().size)
        assertFalse(c.reconnecting)
    }

    @Test fun anOlderServers404IsReTicketedOnlyTwice() {
        legacy404 = true
        val c = controller()
        main { c.play(Source.Title("m1", 0)) }
        until { c.failed }
        assertEquals(3, plays().size)
        assertEquals("This play stopped on the server.", c.message)
    }

    @Test fun aDrainingServerIsWaitedFor() {
        playFailure = { json(503, """{"error":{"code":"draining","message":"the server is restarting"}}""").newBuilder().addHeader("Retry-After", "1").build() }
        playFailures = 2
        val c = controller()
        main { c.play(Source.Title("m1", 0)) }
        until { c.message == "Your server is restarting. Trying again…" }
        until { c.ticket?.id == "t1" && ready(c) }
        assertEquals(3, plays().size)
        assertFalse(c.failed)
    }

    @Test fun aServerThatNeverComesBackIsGivenUpOnWithTryAgain() {
        deadTickets += "t1"
        deadServer = true
        val c = controller()
        main { c.play(Source.Title("m1", 30_000)) }
        until { c.failed }
        assertFalse(c.reconnecting)
        val tries = plays().size
        assertTrue("$tries", tries in 3..30)
        Thread.sleep(1_000)
        assertEquals("nothing after it gave up", tries, plays().size)
        deadServer = false
        main { c.retry() }
        until { c.ticket?.id == "t2" && ready(c) }
        assertTrue(plays().last().second, plays().last().second.contains("\"start_ms\":30000"))
        assertFalse(c.failed)
    }

    @Test fun aStalledChannelIsRetunedAgainUntilItPlays() {
        live = true
        stalledTickets += listOf("t1", "t2")
        val c = controller()
        main { c.play(Source.Live(Channel(ref = "ch1", title = "One"))) }
        until { c.ticket?.id == "t1" }
        until { plays().size >= 2 }
        // The retuned ticket stalls too: it's watched while "Reconnecting…" is up, and retuned again.
        until { c.ticket?.id == "t3" && ready(c) && !c.reconnecting }
        assertFalse(plays()[1].second.contains("start_ms"))
        assertNull(c.message)
    }

    @Test fun homeEndsTheTicketAndComingBackResumesPausedWhereItWas() {
        val c = controller()
        main { c.play(Source.Title("m1", 90_000)) }
        until { ready(c) }
        main { c.park() }
        until { requests.any { it.first == "DELETE /api/v1/playback/t1" } }
        val stop = requests.first { it.first == "DELETE /api/v1/playback/t1" }.second
        assertTrue(stop, stop.contains("90"))
        assertEquals(Player.STATE_IDLE, main { c.player.playbackState })
        // Nothing reported against the ended ticket while parked.
        val before = requests.size
        Thread.sleep(1_000)
        assertEquals(requests.drop(before).toString(), before, requests.size)
        main { c.unpark() }
        until { c.ticket?.id == "t2" && ready(c) }
        assertTrue(plays()[1].second, plays()[1].second.contains("\"start_ms\":9"))
        assertFalse("a film comes back paused", main { c.player.playWhenReady })
    }

    @Test fun aStartWaitingOnABusyServerStopsAtHome() {
        playFailure = { json(503, """{"error":{"code":"draining","message":"the server is restarting"}}""").newBuilder().addHeader("Retry-After", "1").build() }
        playFailures = 1
        val c = controller()
        main { c.play(Source.Title("m1", 0)) }
        until { plays().isNotEmpty() }
        main { c.park() }
        Thread.sleep(2_000)
        assertEquals("no new ticket asked for in the background", 1, plays().size)
        assertNull(c.ticket)
        main { c.unpark() }
        until { c.ticket?.id == "t1" && ready(c) }
    }

    @Test fun aChannelComesBackAtItsLiveEdgeAndPlays() {
        live = true
        val c = controller()
        main { c.play(Source.Live(Channel(ref = "ch1", title = "One"))) }
        until { ready(c) }
        main { c.park() }
        until { requests.any { it.first == "DELETE /api/v1/playback/t1" } }
        main { c.unpark() }
        until { c.ticket?.id == "t2" && ready(c) }
        assertFalse(plays()[1].second.contains("start_ms"))
        assertTrue(main { c.player.playWhenReady })
    }

    /**
     * A catch-up seek the server refuses: the hold stayed, paused
     * behind the spinner, until another seek or leaving. It plays on where it was, and says why.
     */
    @Test fun aRefusedCatchupSeekPlaysOnWhereItWasAndSaysWhy() {
        seekRefusal = 403
        val c = controller()
        val now = java.time.Instant.now()
        val past = io.github.reeltinee.app.api.Programme(now.minusSeconds(7_200).toString(), now.minusSeconds(3_600).toString(), "Earlier")
        main { c.play(Source.Catchup(Channel("c1", title = "C1"), past)) }
        until { ready(c) && c.player.isPlaying }
        main { c.seekTo(20 * 60_000L) }
        // A fake server refuses at once: the hold can come and go between two looks, so wait for the outcome.
        until { requests.any { it.first.endsWith("/seek") } && c.message != null }
        assertFalse("no spinner left behind", c.seekWaiting)
        assertFalse(c.failed)
        assertTrue("it plays on", main { c.player.playWhenReady })
        assertTrue(c.playing)
        assertEquals("Couldn't jump there: that part isn't kept.", c.message)
        assertEquals("no new ticket", 1, plays().size)
        // The word goes after a while; another seek still works.
        until(PlayerController.NOTE_MS + 3_000) { c.message == null }
    }
}
