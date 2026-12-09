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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SubtitlesClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/me/preferences" -> json(200, """{"audio_language":"","subtitles":"on","subtitle_language":"fra","skip_seconds":10}""")
                    path == "/api/v1/items/m1" -> json(200, """{"ref":"m1","title":"Film","kind":"movie","subtitle_search":true}""")
                    path == "/api/v1/items/m2" -> json(200, """{"ref":"m2","title":"Film","kind":"movie"}""")
                    path == "/api/v1/items/m1/subtitles/search" -> when (request.url.queryParameter("language")) {
                        "eng" -> json(200, """{"subtitles":[{"id":"a/b c","name":"Film.2020.1080p","provider":"OpenSubtitles","format":"srt","downloads":1204,"hash_match":true},{"id":"x","name":"Other"}]}""")
                        "xxx" -> json(404, """{"error":{"code":"subtitle_search_unavailable","message":"no"}}""")
                        "rat" -> json(429, """{"error":{"code":"rate_limited","message":"slow down"}}""").newBuilder().addHeader("Retry-After", "6").build()
                        else -> json(200, """{"subtitles":[]}""")
                    }
                    path.startsWith("/api/v1/items/m1/subtitles/") -> when (request.method) {
                        "POST" -> if (path.endsWith("bad")) json(500, "oops") else MockResponse.Builder().code(204).build()
                        else -> json(405, "")
                    }
                    path == "/api/v1/playback" -> json(200, """{"id":"t1","method":"hls","url":"/hls/t1/master.m3u8","live":false,"tracks":{"subtitles":[{"index":2,"language":"eng","label":"English","delivery":"webvtt","url":"/hls/t1/sub2.vtt"},{"index":9,"language":"eng","label":"English (downloaded)","delivery":"webvtt","url":"/hls/t1/ext9.vtt","external":true}]}}""")
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))
    private fun recorded(path: String) = synchronized(requests) { requests.last { it.url.encodedPath == path } }

    @Test fun detailSaysWhetherSubtitlesCanBeSearched() = runBlocking {
        assertTrue(client().item("m1").subtitleSearch)
        assertFalse(client().item("m2").subtitleSearch)
    }

    @Test fun preferencesGiveTheSubtitleLanguage() = runBlocking {
        assertEquals("fra", client().preferences().subtitleLanguage)
    }

    @Test fun searchDecodesResultsAndAsksForTheLanguage() = runBlocking {
        val list = client().searchSubtitles("m1", "eng")
        assertEquals(2, list.size)
        assertEquals(SubtitleResult("a/b c", "Film.2020.1080p", "OpenSubtitles", "srt", 1204, true), list[0])
        assertEquals(SubtitleResult("x", "Other"), list[1])
        assertNull(list[1].provider)
        assertFalse(list[1].hashMatch)
        assertEquals("eng", recorded("/api/v1/items/m1/subtitles/search").url.queryParameter("language"))
        assertTrue(client().searchSubtitles("m1", "deu").isEmpty())
    }

    @Test fun downloadEscapesTheIdIntoOnePathSegment() = runBlocking {
        client().downloadSubtitle("m1", "a/b c")
        val req = synchronized(requests) { requests.last { it.method == "POST" } }
        assertEquals("/api/v1/items/m1/subtitles/a%2Fb%20c", req.url.encodedPath)
    }

    @Test fun failuresKeepTheirCodes() {
        val unavailable = assertThrows(ClientError.Server::class.java) { runBlocking { client().searchSubtitles("m1", "xxx") } }
        assertEquals(404, unavailable.status)
        assertEquals("subtitle_search_unavailable", unavailable.code)
        val busy = assertThrows(ClientError.Busy::class.java) { runBlocking { client().searchSubtitles("m1", "rat") } }
        assertEquals(6L, busy.retryAfterSeconds)
        assertThrows(ClientError.Server::class.java) { runBlocking { client().downloadSubtitle("m1", "bad") } }
    }

    @Test fun aTicketListsDownloadedSubtitlesAsExternalWebVtt() = runBlocking {
        val profile = DeviceProfile("t", listOf("mp4"), emptyList(), emptyList())
        val ticket = client().playItem("m1", profile, 0, subtitleLanguage = "eng")
        val subs = ticket.tracks!!.subtitles!!
        assertEquals(listOf(false, true), subs.map { it.external })
        assertEquals("webvtt", subs[1].delivery)
        assertEquals("/hls/t1/ext9.vtt", subs[1].url)
        val body = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/playback" } }.body!!.utf8()
        assertTrue(body, body.contains(""""subtitle_language":"eng""""))
        assertTrue(body, body.contains(""""client":"android-tv""""))
        assertTrue(body, body.contains(""""app_version":"${io.github.reeltinee.app.BuildConfig.VERSION_NAME}""""))
        client().playItem("m1", profile, 0)
        val plain = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/playback" } }.body!!.utf8()
        assertFalse(plain, plain.contains("subtitle_language"))
    }
}
