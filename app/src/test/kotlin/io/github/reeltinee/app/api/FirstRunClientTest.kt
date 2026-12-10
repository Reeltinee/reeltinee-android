package io.github.reeltinee.app.api

import io.github.reeltinee.app.ui.screens.firstRunApi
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

class FirstRunClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var meBody = """{"id":"u","username":"ada","is_admin":true,"library":"not_connected","new_member":true}"""
    @Volatile private var prefsBody = """{"subtitles":"on","subtitle_language":"fre","first_run_done":true}"""

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun row(ref: String) = """{"channel":{"ref":"$ref","kind":"channel","title":"$ref"},"programmes":[]}"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/me" -> json(200, meBody)
                    path == "/api/v1/me/preferences" && request.method == "PATCH" -> json(200, """{"first_run_done":true}""")
                    path == "/api/v1/me/preferences" -> json(200, prefsBody)
                    path == "/api/v1/guide" -> when (request.url.queryParameter("cursor")) {
                        null -> json(200, """{"from":"x","to":"y","channels":[${row("c1")},${row("c2")}],"next":"p2"}""")
                        else -> json(200, """{"from":"x","to":"y","channels":[${row("c2")},${row("c3")}]}""")
                    }
                    path.endsWith("/favorite") && request.method == "PUT" -> MockResponse.Builder().code(204).build()
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))
    private fun patches() = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/me/preferences" && it.method == "PATCH" } }

    @Test fun meSaysTheLibraryAndWhetherThePersonIsNew() = runBlocking {
        val me = client().me()
        assertTrue(me.isAdmin)
        assertEquals("not_connected", me.library)
        assertTrue(me.newMember)
        // An older server sends none of them: no notice, no first run.
        meBody = """{"id":"u","username":"ada"}"""
        val old = client().me()
        assertFalse(old.isAdmin)
        assertNull(old.library)
        assertFalse(old.newMember)
    }

    @Test fun preferencesSayWhetherTheFirstRunIsDone() = runBlocking {
        val p = client().preferences()
        assertTrue(p.firstRunDone)
        assertEquals("on", p.subtitles)
        assertEquals("fre", p.subtitleLanguage)
        prefsBody = """{"subtitle_language":""}"""
        val old = client().preferences()
        assertFalse(old.firstRunDone)
        assertNull(old.subtitles)
    }

    @Test fun skippingSendsOnlyFirstRunDone() = runBlocking {
        client().skipFirstRun()
        assertEquals("""{"first_run_done":true}""", patches().single().body?.utf8())
    }

    @Test fun finishingSendsTheSubtitlesAndFirstRunDone() = runBlocking {
        val c = client()
        c.finishFirstRun("spa")
        c.finishFirstRun("")
        assertEquals(
            listOf(
                """{"subtitles":"on","subtitle_language":"spa","first_run_done":true}""",
                """{"subtitles":"off","subtitle_language":"","first_run_done":true}""",
            ),
            patches().map { it.body?.utf8() },
        )
    }

    @Test fun theChannelsComeFromTheGuideEveryPageOnce() = runBlocking {
        val api = client().firstRunApi()
        assertEquals(listOf("c1", "c2", "c3"), api.channels().map { it.ref })
        val asked = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/guide" } }
        assertEquals(2, asked.size)
        assertTrue(asked.all { it.url.queryParameter("limit") == "500" })
        assertEquals("p2", asked[1].url.queryParameter("cursor"))
        api.favorite("c1")
        val fav = synchronized(requests) { requests.single { it.url.encodedPath.endsWith("/favorite") } }
        assertEquals("PUT", fav.method)
        assertEquals("/api/v1/items/c1/favorite", fav.url.encodedPath)
    }
}
