package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.atomic.AtomicInteger

/** The Home tab's badge: its text, and the count behind it. */
class ReadyNoticesTest {
    private val server = MockWebServer()
    private val asked = AtomicInteger()
    @Volatile private var unseen = 3
    @Volatile private var older = false

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val ok = { body: String -> MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build() }
                return when {
                    path == "/api/v1/auth/refresh" -> ok("""{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path.startsWith("/api/v1/me/notifications") && older -> {
                        asked.incrementAndGet()
                        MockResponse.Builder().code(404).body("""{"error":{"code":"not_found","message":"no"}}""").build()
                    }
                    path == "/api/v1/me/notifications" -> { asked.incrementAndGet(); ok("""{"unseen":$unseen,"items":[]}""") }
                    path == "/api/v1/me/notifications/seen" -> { unseen = 0; MockResponse.Builder().code(204).build() }
                    else -> MockResponse.Builder().code(500).build()
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun notices() = ReadyNotices(ReeltineeClient(server.url("/"), TokenStore.Memory("r0")))

    @Test fun theBadgeIsHiddenAtZeroAndOnHomeAndSays9PlusAboveNine() {
        assertNull(homeBadge(0, homeIsOpen = false))
        assertNull(homeBadge(-1, homeIsOpen = false))
        assertNull(homeBadge(4, homeIsOpen = true))
        assertEquals("1", homeBadge(1, homeIsOpen = false))
        assertEquals("9", homeBadge(9, homeIsOpen = false))
        assertEquals("9+", homeBadge(10, homeIsOpen = false))
        assertEquals("9+", homeBadge(250, homeIsOpen = false))
        assertEquals("Home, 3 new for you", homeTabDescription(3))
    }

    @Test fun countsTheUnseenAndClearsWhenHomeMarksThemSeen() = runBlocking {
        val n = notices()
        n.refresh()
        assertEquals(3, n.unseen)
        n.markSeen()
        assertEquals(0, n.unseen)
        unseen = 12
        n.refresh()
        assertEquals(12, n.unseen)
        assertTrue(n.supported)
    }

    @Test fun anOlderServerCountsZeroAndIsNotAskedAgain() = runBlocking {
        older = true
        val n = notices()
        n.refresh()
        assertEquals(0, n.unseen)
        assertFalse(n.supported)
        n.refresh()
        n.markSeen()
        assertEquals(1, asked.get())
    }
}
