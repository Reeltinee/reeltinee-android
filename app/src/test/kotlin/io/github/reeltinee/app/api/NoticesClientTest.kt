package io.github.reeltinee.app.api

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

/** Ready for you: the notices, marking them seen, dismissing one, and the home row's items. */
class NoticesClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var older = false

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private val notFound = """{"error":{"code":"not_found","message":"No such route."}}"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/me/preferences" -> json(200, "{}")
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path.startsWith("/api/v1/me/notifications") && older -> json(404, notFound)
                    path == "/api/v1/me/notifications" -> json(200, """{"unseen":2,"push":false,"extra":1,"items":[
                        {"id":"n1","kind":"requested","title":"Dune","body":"In the library now","ref":"m1","created_at":"2026-12-09T10:00:00Z","seen":false,"new_field":"x"},
                        {"id":"n2","kind":"episode","title":"Severance","body":"3 new episodes","ref":"s1","created_at":"2026-12-09T09:00:00Z","seen":true}]}""")
                    path == "/api/v1/me/notifications/seen" && request.method == "POST" -> MockResponse.Builder().code(204).build()
                    path == "/api/v1/me/notifications/n%201" && request.method == "DELETE" -> MockResponse.Builder().code(204).build()
                    path == "/api/v1/home" -> json(200, """{"rows":[{"id":"ready_for_you","title":"Ready for you","items":[
                        {"ref":"r1","kind":"recording","title":"News at Six","image":"/img/r1","ready":{"id":"n3","kind":"recording","body":"Your recording finished","more":true}},
                        {"ref":"m2","kind":"movie","title":"Film"}]}]}""")
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    @Test fun readsTheNoticesIgnoringFieldsItDoesNotKnow() = runBlocking {
        val n = client().notices()!!
        assertEquals(2, n.unseen)
        assertFalse(n.push)
        assertEquals(listOf("n1", "n2"), n.items.map { it.id })
        assertEquals(Notice("n1", "requested", "Dune", "In the library now", "m1", "2026-12-09T10:00:00Z", false), n.items[0])
        assertTrue(n.items[1].seen)
    }

    @Test fun anOlderServerAnswers404SoThereAreNoNotices() = runBlocking {
        older = true
        val c = client()
        assertNull(c.notices())
        assertFalse(c.markNoticesSeen())
    }

    @Test fun marksSeenAndDismissesOne() = runBlocking {
        val c = client()
        assertTrue(c.markNoticesSeen())
        c.dismissNotice("n 1")
        val sent = synchronized(requests) { requests.filter { it.url.encodedPath.startsWith("/api/v1/me/notifications") } }
        assertEquals(listOf("POST /api/v1/me/notifications/seen", "DELETE /api/v1/me/notifications/n%201"), sent.map { "${it.method} ${it.url.encodedPath}" })
    }

    @Test fun aHomeItemIsReadyOnlyWithItsReadyNote() = runBlocking {
        val row = client().home().rows.single()
        assertEquals("ready_for_you", row.id)
        assertEquals(ReadyNote("n3", "recording", "Your recording finished"), row.items[0].ready)
        assertNull(row.items[1].ready)
    }

    @Test fun minimalNoticesDecodeWithDefaults() {
        val n = ReeltineeClient.json.decodeFromString(Notices.serializer(), """{}""")
        assertEquals(0, n.unseen)
        assertTrue(n.items.isEmpty())
    }
}
