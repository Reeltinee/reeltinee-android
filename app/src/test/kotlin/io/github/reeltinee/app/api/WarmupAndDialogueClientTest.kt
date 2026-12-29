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

/** The play warm-up, dialogue search and community skip times, in the server's shapes. */
class WarmupAndDialogueClientTest {
    private val server = MockWebServer()
    private val bodies = mutableMapOf<String, String>()
    private val paths = mutableListOf<String>()

    private fun json(body: String, code: Int = 200) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
                if (target == "/api/v1/me/preferences") return json("{}")
                if (target == "/api/v1/auth/refresh") return json("""{"access_token":"a","refresh_token":"r","expires_in":900}""")
                synchronized(paths) { paths += target; bodies[request.url.encodedPath] = request.body?.utf8() ?: "" }
                return when {
                    target == "/api/v1/playback/prepare" -> json("""{"prepared":true,"method":"remux"}""")
                    target == "/api/v1/playback" -> json(
                        """{"id":"t1","method":"remux","url":"/p.m3u8","live":false,"segments":[
                           {"type":"intro","start_ms":1000,"end_ms":31000,"credit":"IntroDB","credit_text":"Contains data from IntroDB (introdb.app), available under the ODbL."},
                           {"type":"credits","start_ms":2000000,"end_ms":2100000}]}""",
                    )
                    target.startsWith("/api/v1/search/dialogue?q=off") -> json("""{"error":{"code":"dialogue_search_off","message":"Dialogue search is off."}}""", 404)
                    target.startsWith("/api/v1/search/dialogue") -> json(
                        """{"hits":[
                           {"item":{"ref":"e1","kind":"episode","title":"The Lighthouse","series":"s1","series_title":"Harbor Lights","season":2,"number":3},
                            "start_ms":754000,"end_ms":757500,"line":"Keep the lamp lit, Ada.","before":"Storm's coming.","phrase":true},
                           {"item":{"ref":"m1","kind":"movie","title":"June Rain","year":1999},"start_ms":1500,"end_ms":3000,"line":"Lamp lit at last.","phrase":false}]}""",
                    )
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    private val profile = DeviceProfile("t", listOf("hls"), listOf(DeviceProfile.VideoSupport("h264")), listOf(DeviceProfile.AudioSupport("aac", 6)))

    @Test fun theWarmUpSendsThePlaysOwnBody() = runBlocking {
        val c = client()
        val answer = c.preparePlay(ReeltineeClient.titleRequest("m 1", profile, 754_000))
        c.playItem("m 1", profile, 754_000)
        assertTrue(answer.prepared)
        assertEquals("remux", answer.method)
        val warm = bodies.getValue("/api/v1/playback/prepare")
        assertEquals(bodies.getValue("/api/v1/playback"), warm)
        assertTrue(warm.contains("\"start_ms\":754000"))
        // From the start, too: the same body both ways.
        c.preparePlay(ReeltineeClient.titleRequest("e1", profile, 0))
        c.playItem("e1", profile, 0)
        assertEquals(bodies.getValue("/api/v1/playback"), bodies.getValue("/api/v1/playback/prepare"))
    }

    @Test fun aTicketsSegmentsCarryTheirCredit() = runBlocking {
        val t = client().playItem("m1", profile, 0)
        val intro = t.segments!!.first()
        assertEquals("IntroDB", intro.credit)
        assertEquals("Contains data from IntroDB (introdb.app), available under the ODbL.", intro.creditText)
        assertEquals("Skip times from IntroDB", intro.creditCaption)
        assertNull(t.segments!![1].credit)
    }

    @Test fun dialogueHitsParseWithTheirPlace() = runBlocking {
        val hits = client().searchDialogue("lamp lit")
        assertEquals("/api/v1/search/dialogue?q=lamp%20lit&limit=20", paths.last())
        assertEquals(2, hits.size)
        val e = hits[0]
        assertEquals("episode", e.item.kind)
        assertEquals("Harbor Lights", e.item.seriesTitle)
        assertEquals(2.0, e.item.season)
        assertEquals(3.0, e.item.number)
        assertEquals(754_000L, e.startMs)
        assertEquals(757_500L, e.endMs)
        assertEquals("Storm's coming.", e.before)
        assertNull(e.after)
        assertTrue(e.phrase)
        assertFalse(hits[1].phrase)
        // Play from here: two seconds before the line, never before the start.
        assertEquals(752_000L, e.playFromMs)
        assertEquals(0L, hits[1].playFromMs)
    }

    @Test fun dialogueSearchOffIsA404() = runBlocking {
        val e = runCatching { client().searchDialogue("off topic") }.exceptionOrNull() as ClientError.Server
        assertEquals(404, e.status)
        assertEquals("dialogue_search_off", e.code)
    }

    @Test fun theCapabilityIsRead() {
        assertTrue(ServerInfo("R", "1", "1", capabilities = listOf("profiles", "dialogue_search")).hasDialogueSearch)
        assertFalse(ServerInfo("R", "1", "1", capabilities = listOf("profiles")).hasDialogueSearch)
        assertFalse(ServerInfo("R", "1", "1").hasDialogueSearch)
    }
}
