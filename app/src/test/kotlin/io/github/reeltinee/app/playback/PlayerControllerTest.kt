package io.github.reeltinee.app.playback

import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.Ticket
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PlayerControllerTest {
    @Test fun leavingDuringSignInPreventsTheFirstPlaybackPost() = leaveDuringAuth(false)

    @Test fun leavingDuringA401RefreshPreventsThePlaybackRetry() = leaveDuringAuth(true)

    private fun leaveDuringAuth(retry: Boolean) = runBlocking {
        val owner = PlaybackOwner()
        val refreshing = CompletableDeferred<Unit>()
        val resume = java.util.concurrent.CountDownLatch(1)
        val posts = java.util.concurrent.atomic.AtomicInteger()
        mockwebserver3.MockWebServer().use { server ->
            server.dispatcher = object : mockwebserver3.Dispatcher() {
                override fun dispatch(request: mockwebserver3.RecordedRequest): mockwebserver3.MockResponse {
                    val response = mockwebserver3.MockResponse.Builder()
                    return when (request.url.encodedPath) {
                        "/api/v1/auth/refresh" -> {
                            refreshing.complete(Unit)
                            resume.await(10, java.util.concurrent.TimeUnit.SECONDS)
                            response.body("""{"access_token":"new","refresh_token":"r","expires_in":900}""").build()
                        }
                        "/api/v1/playback" -> response.code(if (posts.incrementAndGet() == 1 && retry) 401 else 400).build()
                        else -> response.code(404).build()
                    }
                }
            }
            server.start()
            val client = ReeltineeClient(server.url("/"), io.github.reeltinee.app.api.TokenStore.Memory("r"))
            if (retry) client.prime("old", 900)
            val controller = PlayerController(
                ApplicationProvider.getApplicationContext(), client,
                io.github.reeltinee.app.api.DeviceProfile("test", listOf("hls"), emptyList(), emptyList()), this,
                newPlayer = { mockk<ExoPlayer>(relaxed = true) }, ownership = owner,
            )
            controller.play(Source.Title("movie", 0))
            try {
                kotlinx.coroutines.withTimeout(8_000) { refreshing.await() }
                controller.release()
            } finally {
                resume.countDown()
            }
            owner.finish()
            assertEquals(if (retry) 1 else 0, posts.get())
        }
    }

    private fun TestScope.slowChannel(owner: PlaybackOwner, calls: MutableList<String>): PlayerController {
        val client = mockk<ReeltineeClient>()
        coEvery { client.playChannel(any(), any()) } coAnswers {
            calls += "start"
            delay(90_000)
            Ticket("late", "direct", "asset:///demo/clip.mp4", true)
        }
        coEvery { client.stop(any(), any()) } coAnswers { calls += "stop ${firstArg<String>()}" }
        val c = PlayerController(
            ApplicationProvider.getApplicationContext(), client, mockk(), this,
            newPlayer = { mockk<ExoPlayer>(relaxed = true) }, ownership = owner,
        )
        c.play(Source.Live(Channel("slow", title = "Slow")))
        runCurrent()
        assertEquals(listOf("start"), calls)
        return c
    }

    @Test fun aPlayingChannelLeavesOnlyItsDeleteForTheNextStartToWaitFor() = runTest {
        val client = mockk<ReeltineeClient>()
        io.mockk.every { client.url(any()) } answers { firstArg<String>() }
        val owner = PlaybackOwner()
        val calls = mutableListOf<String>()
        coEvery { client.playChannel(any(), any()) } coAnswers {
            val ref = firstArg<String>()
            calls += "start $ref at $currentTime"
            Ticket(ref, "direct", "asset:///demo/clip.mp4", true)
        }
        coEvery { client.stop(any(), any()) } coAnswers {
            delay(125)
            calls += "deleted ${firstArg<String>()} at $currentTime"
        }
        fun controller() = PlayerController(
            ApplicationProvider.getApplicationContext(), client, mockk(), this,
            newPlayer = { mockk<ExoPlayer>(relaxed = true) }, ownership = owner,
        )
        val first = controller()
        first.play(Source.Live(Channel("a", title = "A")))
        runCurrent()
        assertEquals("a", first.ticket?.id)
        // The watchdog is running. A ticket operation must still be able to enter immediately.
        owner.launch(this) {}.join()
        assertEquals(0L, currentTime)

        val second = controller()
        second.play(Source.Live(Channel("b", title = "B")))
        runCurrent()
        assertEquals(listOf("start a at 0"), calls)
        testScheduler.advanceTimeBy(125)
        runCurrent()
        assertEquals(listOf("start a at 0", "deleted a at 125", "start b at 125"), calls)
        owner.finish()
    }

    @Test fun aSlowCanceledStartCanOnlyDelayTheNextPlayFiveSeconds() = runTest {
        val owner = PlaybackOwner()
        val calls = mutableListOf<String>()
        slowChannel(owner, calls).release()
        owner.launch(this) { calls += "next $currentTime" }.join()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("start", "next 5000", "stop late"), calls)
    }

    private fun switchDeadline(park: Boolean) = runTest {
        val calls = mutableListOf<String>()
        val owner = PlaybackOwner()
        val c = slowChannel(owner, calls)
        owner.launch(this) { delay(80_000) }
        val exit = async { if (park) owner.parkForSwitch() else owner.finish() }
        runCurrent()
        assertTrue(if (park) c.parked else !c.canMinimize)
        exit.await()
        val duration = currentTime
        c.release()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("start", "stop late"), calls)
        assertEquals(5_000L, duration)
    }

    @Test fun parkHasOneFiveSecondDeadline() = switchDeadline(true)

    @Test fun finishHasOneFiveSecondDeadline() = switchDeadline(false)

    @Test fun episodeLimitAndIntroHistorySurviveBothPresentations() {
        val c = PlayerController(
            ApplicationProvider.getApplicationContext(), mockk(), mockk(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
            newPlayer = { mockk<ExoPlayer>(relaxed = true) },
        )
        val mini = io.github.reeltinee.app.ui.MiniPlayerState()
        val title = io.github.reeltinee.app.ui.Play.Title("episode", "Episode", null, 0, episode = true)
        val watch = c.watch
        watch.timer.input(0)
        watch.timer.episodeAutoPlayed()
        watch.done.add(1000)
        mini.adopt(title, c)
        repeat(2) { mini.controller!!.watch.timer.episodeAutoPlayed() }
        val expanded = mini.claimExpanded(mini.beginExpand()!!)!!
        assertTrue(expanded.watch.timer.shouldPrompt(10_000, live = false))
        assertTrue(1000L in expanded.watch.done)
        expanded.release()
    }

    @Test fun rejectedSwitchCanResumeTheCoveredSourceAfterDrainingTheOldTicket() = runBlocking {
        val client = mockk<ReeltineeClient>()
        io.mockk.every { client.url(any()) } answers { firstArg<String>() }
        val owner = PlaybackOwner()
        val calls = mutableListOf<String>()
        val started = kotlinx.coroutines.channels.Channel<Unit>(2)
        coEvery { client.playChannel(any(), any()) } coAnswers {
            calls += "start ${firstArg<String>()}"
            started.send(Unit)
            Ticket("ticket-${calls.size}", "direct", "asset:///demo/clip.mp4", true)
        }
        coEvery { client.stop(any(), any()) } coAnswers { calls += "stop ${firstArg<String>()}" }
        val controller = PlayerController(
            ApplicationProvider.getApplicationContext(), client, mockk(), this,
            newPlayer = { mockk<ExoPlayer>(relaxed = true) }, ownership = owner,
        )
        val live = io.github.reeltinee.app.ui.Play.Live(Channel("a", title = "A"), emptyList())
        val mini = io.github.reeltinee.app.ui.MiniPlayerState(wantsPlayback = { true })
        controller.play(Source.Live(live.channel))
        kotlinx.coroutines.withTimeout(5_000) { started.receive() }
        mini.adopt(live, controller)
        mini.pauseForCover()
        owner.parkForSwitch()
        assertEquals(listOf("start a", "stop ticket-1"), calls)
        assertTrue(controller.parked)
        mini.resumeAfterCover()
        kotlinx.coroutines.withTimeout(5_000) { started.receive() }
        assertFalse(controller.failed)
        assertEquals("ticket-3", controller.ticket?.id)
        owner.finish()
        assertEquals(listOf("start a", "stop ticket-1", "start a", "stop ticket-3"), calls)
    }

    @Test fun replacingAndSigningOutDrainEvenLateTicketsExactlyOnce() = runBlocking {
        val client = mockk<ReeltineeClient>()
        io.mockk.every { client.url(any()) } answers { firstArg<String>() }
        val owner = PlaybackOwner()
        val calls = mutableListOf<String>()
        val started = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        coEvery { client.playChannel(any(), any()) } coAnswers {
            val id = firstArg<String>()
            calls += "start $id"
            if (id == "a") { started.complete(Unit); reply.await() } else second.complete(Unit)
            Ticket(id, "direct", "asset:///demo/clip.mp4", true)
        }
        coEvery { client.stop(any(), any()) } coAnswers { calls += "stop ${firstArg<String>()}" }
        fun controller() = PlayerController(
            ApplicationProvider.getApplicationContext(), client, mockk(), this,
            newPlayer = { mockk<ExoPlayer>(relaxed = true) }, ownership = owner,
        )
        val a = controller()
        assertFalse(a.canMinimize)
        a.play(Source.Live(Channel("a", title = "A")))
        started.await()
        assertTrue(a.canMinimize)
        val b = controller()
        b.play(Source.Live(Channel("b", title = "B")))
        assertFalse(a.canMinimize)
        a.release()
        reply.complete(Unit)
        second.await()
        owner.finish()
        b.release()
        owner.finish()
        assertEquals(listOf("start a", "stop a", "start b", "stop b"), calls)
    }
}
