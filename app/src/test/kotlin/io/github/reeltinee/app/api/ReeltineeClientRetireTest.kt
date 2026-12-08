package io.github.reeltinee.app.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** A client of a server left behind never sends the next server's token, nor clears it. */
class ReeltineeClientRetireTest {
    private val server = MockWebServer()
    private val paths = mutableListOf<String>()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(paths) { paths += request.url.encodedPath }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                    .body("""{"access_token":"a1","refresh_token":"r1","expires_in":900}""").build()
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    @Test fun aRetiredClientIsSignedOutAndLeavesTheSharedStoreAlone() = runBlocking {
        val shared = TokenStore.Memory()
        val old = ReeltineeClient(server.url("/"), shared)
        old.retire()
        // The next server's sign-in lands in the store the old client still holds.
        shared.write("next-server-refresh")
        assertFalse(old.hasRefreshToken)
        try {
            old.home()
            fail("a retired client answered")
        } catch (_: ClientError.SignedOut) {
        }
        old.signOut()
        assertEquals("next-server-refresh", shared.read())
        assertTrue(synchronized(paths) { paths.none { it.startsWith("/api/v1/auth/") } })
    }
}
