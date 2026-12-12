package io.github.reeltinee.app.api

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * A request's coroutine cancelled (a timeout around it, the screen gone) ends the request: the
 * live start's two-second recordings lookup mustn't wait out a slow server's whole answer.
 */
class CancelClientTest {
    private val server = MockWebServer()
    @Volatile private var dvrDelayMs = 0L
    @Volatile private var dvrMissing = false

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                "/api/v1/dvr/recordings" ->
                    if (dvrMissing) json(404, """{"error":{"code":"not_found","message":"No such route."}}""")
                    else json(200, """{"recordings":[]}""").newBuilder().headersDelay(dvrDelayMs, TimeUnit.MILLISECONDS).build()
                "/api/v1/recordings" -> json(200, """{"recordings":[]}""").newBuilder().headersDelay(dvrDelayMs, TimeUnit.MILLISECONDS).build()
                else -> json(500, "oops")
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    @Test fun aTimeoutEndsASlowRequestAtTheTimeout() = runBlocking {
        val c = client()
        c.dvrRecordings() // signs in first, so only the slow call is timed
        dvrDelayMs = 8_000
        val started = System.nanoTime()
        val answer = withTimeoutOrNull(300) { c.dvrRecordings() }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertNull(answer)
        assertTrue("took $tookMs ms", tookMs < 2_000)
    }

    @Test fun anOlderServersFallbackRequestIsBoundedToo() = runBlocking {
        val c = client()
        dvrMissing = true
        assertEquals(emptyList<Recording>(), c.dvrRecordings())
        dvrDelayMs = 8_000
        val started = System.nanoTime()
        val answer = withTimeoutOrNull(300) { c.dvrRecordings() }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertNull(answer)
        assertTrue("took $tookMs ms", tookMs < 2_000)
    }

    @Test fun aFastAnswerStillArrives() = runBlocking {
        val c = client()
        assertEquals(emptyList<Recording>(), withTimeoutOrNull(5_000) { c.dvrRecordings() })
    }
}
