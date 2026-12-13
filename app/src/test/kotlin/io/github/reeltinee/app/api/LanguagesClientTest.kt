package io.github.reeltinee.app.api

import io.github.reeltinee.app.playback.ChannelBusy
import io.github.reeltinee.app.playback.LanguagePrefs
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class LanguagesClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var prefsBody = """{"subtitles":"auto","audio_language":"spa","audio_languages":["spa","eng"],"subtitle_language":"eng","subtitle_languages":["eng"]}"""
    @Volatile private var playStatus = 503
    @Volatile private var playBody = """{"error":{"code":"channel_busy","message":"every feed of this channel is in use"}}"""

    private fun json(code: Int, body: String, retryAfter: String? = null) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").apply { retryAfter?.let { addHeader("Retry-After", it) } }.body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/me/preferences" && request.method == "PATCH" -> json(200, prefsBody)
                    path == "/api/v1/me/preferences" -> json(200, prefsBody)
                    path == "/api/v1/playback" -> json(playStatus, playBody, retryAfter = "7")
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    @Test fun readsTheOrderedListsAndTheAutomaticChoice() = runBlocking {
        val p = client().preferences()
        assertEquals(listOf("spa", "eng"), p.audioLanguages)
        assertEquals(listOf("eng"), p.subtitleLanguages)
        val l = LanguagePrefs.of(p)
        assertEquals(LanguagePrefs(listOf("spa", "eng"), listOf("eng"), "auto"), l)
        assertTrue(LanguagePrefs.listsSupported(p))
    }

    @Test fun anOlderServerKeepsItsSingleLanguages() = runBlocking {
        prefsBody = """{"subtitles":"on","subtitle_language":"fre"}"""
        val p = client().preferences()
        assertNull(p.audioLanguages)
        assertEquals(LanguagePrefs(emptyList(), listOf("fre"), "on"), LanguagePrefs.of(p))
        assertEquals(false, LanguagePrefs.listsSupported(p))
    }

    @Test fun savesTheListsAndTheChoiceInOnePatch() = runBlocking {
        client().setLanguages(listOf("spa", "eng", "fre", "ger", "ita"), listOf("eng"), "auto")
        val patch = synchronized(requests) { requests.single { it.method == "PATCH" } }
        assertEquals("""{"audio_languages":["spa","eng","fre","ger"],"subtitle_languages":["eng"],"subtitles":"auto"}""", patch.body?.utf8())
    }

    @Test fun aBusyChannelCarriesItsCodeAndRetryAfter() = runBlocking {
        try {
            client().playChannel("ch1", DeviceProfile("t", listOf("hls"), emptyList(), emptyList()))
            fail("expected busy")
        } catch (e: ClientError.Busy) {
            assertEquals(503, e.status)
            assertEquals(ChannelBusy.CODE, e.code)
            assertEquals(7L, e.retryAfterSeconds)
            assertEquals(ChannelBusy.MESSAGE, e.message)
            assertTrue(ChannelBusy.applies(e, liveChannel = true))
        }
    }

    @Test fun aRestartingServerIsStillARestart() = runBlocking {
        playBody = """{"error":{"code":"draining","message":"restarting"}}"""
        try {
            client().playChannel("ch1", DeviceProfile("t", listOf("hls"), emptyList(), emptyList()))
            fail("expected busy")
        } catch (e: ClientError.Busy) {
            assertEquals("draining", e.code)
            assertEquals("Your server is restarting. Trying again…", e.message)
            assertEquals(false, ChannelBusy.applies(e, liveChannel = true))
        }
    }
}
