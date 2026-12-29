package io.github.reeltinee.app.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ReeltineeClientTest {
    private val server = MockWebServer()
    private val refreshes = AtomicInteger()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var failPrefs = false
    @Volatile private var holdPrefs = false
    private val refreshing = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val releaseRefresh = java.util.concurrent.CountDownLatch(1)
    @Volatile private var hideFirst = false
    @Volatile private var dvrMissing = false

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                if (path == "/api/v1/me/preferences") {
                    if (failPrefs) return json(503, "offline")
                    if (holdPrefs) {
                        refreshing.complete(Unit)
                        releaseRefresh.await(8, java.util.concurrent.TimeUnit.SECONDS)
                    }
                }
                return when {
                    hideFirst && path == "/api/v1/me/preferences" -> json(200, """{"hidden_channels":["a"],"clock":"24"}""")
                    hideFirst && path == "/api/v1/favorites" -> json(200, """{"items":[{"ref":"a","title":"A","kind":"channel"},{"ref":"b","title":"B","kind":"channel"}]}""")
                    hideFirst && path == "/api/v1/items/a" -> json(200, """{"ref":"a","kind":"channel","title":"A"}""")
                    hideFirst && path == "/api/v1/home" -> json(200, """{"rows":[{"id":"recent_channels","items":[{"ref":"a","title":"A","kind":"channel"},{"ref":"b","title":"B","kind":"channel"}]}]}""")
                    hideFirst && path == "/api/v1/guide" -> if (request.url.queryParameter("cursor") == null)
                        json(200, """{"from":"x","to":"y","channels":[{"channel":{"ref":"a","title":"A"},"programmes":[]}],"next":"more"}""")
                    else json(200, """{"from":"x","to":"y","channels":[{"channel":{"ref":"b","title":"B"},"programmes":[]}]}""")
                    hideFirst && path == "/api/v1/sports" -> json(200, """{"games":[{"id":"game","channels":[{"channel":{"ref":"a","kind":"channel","title":"A"}}]}]}""")
                    path == "/api/v1/server" -> json(200, """{"name":"Reeltinee","version":"v1.2.0","api_version":"1","sign_in":["pairing"]}""")
                    path == "/api/v1/auth/refresh" -> {
                        val n = refreshes.incrementAndGet()
                        if (request.body?.utf8()?.contains("revoked") == true) json(401, """{"error":{"code":"unauthorized","message":"no"}}""")
                        else json(200, """{"access_token":"a$n","refresh_token":"r$n","expires_in":900}""")
                    }
                    // An access token the server dropped early: refused once, then fine with a fresh one.
                    path == "/art/poster.jpg" -> if (request.headers["Authorization"] == "Bearer a1") MockResponse.Builder().code(401).build()
                        else MockResponse.Builder().code(200).addHeader("Content-Type", "image/jpeg").body("img").build()
                    path == "/art/never.jpg" -> MockResponse.Builder().code(401).build()
                    path == "/api/v1/recordings/moved" -> MockResponse.Builder().code(307).addHeader("Location", "/api/v1/recordings/rec1").build()
                    path == "/api/v1/auth/pair/cancel" -> MockResponse.Builder().code(204).build()
                    path == "/api/v1/auth/pair/lookup" -> when (request.body?.utf8()) {
                        """{"code":"ABCD-2346"}""" -> json(404, """{"error":{"code":"pairing_not_found","message":"No pairing found."}}""")
                        else -> json(200, """{"device_name":"Living Room TV","device_kind":"androidtv","expires_in":120}""")
                    }
                    path == "/api/v1/auth/pair/approve" -> when (request.body?.utf8()) {
                        """{"code":"ABCD-2345"}""" -> json(410, """{"error":{"code":"pairing_expired","message":"This code expired."}}""")
                        else -> MockResponse.Builder().code(204).build()
                    }
                    path == "/api/v1/auth/pair/poll" -> json(200, """{"status":"approved","access_token":"pa","refresh_token":"pr","expires_in":900,"user":{"id":"u","username":"morgan"}}""")
                    path == "/api/v1/me/preferences" && request.method == "PATCH" ->
                        json(200, """{"clock":"24","subtitle_language":"","auto_skip_intros":"on","auto_skip_intros_default":true,"guide_categories":[{"id":"s:kids","hidden":false}]}""")
                    path == "/api/v1/me/preferences" -> json(200, """{"clock":"12","subtitle_language":"eng","auto_skip_intros":"default","auto_skip_intros_default":true,"home_rows":[],"guide_categories":[{"id":"s:kids","hidden":false}]}""")
                    path == "/api/v1/home" -> json(200, """{"rows":[{"id":"on_now","title":"On now","items":[{"ref":"ch1","kind":"channel","title":"One","number":4,"now":{"start":"2026-11-29T00:00:00Z","stop":"2026-11-29T01:00:00-06:00","title":"News"}}]}],"extra":true}""")
                    path == "/api/v1/categories" && request.url.queryParameter("all") == "true" ->
                        json(200, """{"categories":[{"id":"s:kids","name":"Kids","hidden":false},{"id":"s:news","name":"News","hidden":true}]}""")
                    path == "/api/v1/movies" -> json(200, """{"items":[]}""")
                    path == "/api/v1/search" -> json(200, """{"items":[{"ref":"m1","kind":"movie","title":"Blade Runner"},{"ref":"c1","kind":"channel","title":"Blade TV"}],"incomplete":true}""")
                    path == "/api/v1/playback" && request.body?.utf8()?.contains("draining") == true ->
                        json(503, """{"error":{"code":"draining","message":"the server is restarting; try again in a few seconds"}}""").newBuilder().addHeader("Retry-After", "10").build()
                    path == "/api/v1/playback" -> json(429, "").newBuilder().addHeader("Retry-After", "7").build()
                    path == "/api/v1/playback/gone/progress" -> json(410, """{"error":{"code":"ticket_gone","message":"this playback session has ended; start it again"}}""")
                    path == "/api/v1/dvr/recordings" && dvrMissing -> json(404, """{"error":{"code":"not_found","message":"No such route."}}""")
                    path == "/api/v1/recordings" && request.method == "GET" -> json(200, """{"recordings":[{"id":"old1","title":"Old","state":"completed"}]}""")
                    path == "/api/v1/recordings/rec1" || path == "/api/v1/recording-series/s1" -> MockResponse.Builder().code(204).build()
                    path == "/api/v1/dvr" -> json(200, """{"enabled":true,"can_record":true,"series":true,"visibility":"shared","stop":true}""")
                    path == "/api/v1/recordings" && request.method == "POST" ->
                        json(201, """{"recording":{"id":"rec2","title":"Evening","state":"scheduled"},"warnings":[{"code":"overlap","message":"Overlaps Game."}]}""")
                    path == "/api/v1/recordings/rec1/stop" -> json(200, """{"id":"rec1","title":"News","state":"stopped","item":"cmVj"}""")
                    path == "/api/v1/recording-series" -> json(200, """{"series":[{"id":"s1","title":"News","owner":{"display_name":"Morgan"},"mine":false,"can_delete":true}]}""")
                    path == "/api/v1/items/m3/issue" -> MockResponse.Builder().code(200).build()
                    path == "/api/v1/dvr/recordings" -> json(200, """{"recordings":[{"id":"rec1","channel":"ch1","title":"News","state":"recording","owner":{"display_name":"Morgan"},"mine":false,"shared":true,"can_delete":true}]}""")
                    path == "/api/v1/items/m1" -> json(200, """{"ref":"m1","title":"Film","kind":"movie","report_issue":true}""")
                    path == "/api/v1/items/m2" -> json(200, """{"ref":"m2","title":"Film","kind":"movie"}""")
                    path == "/api/v1/items/m1/issue" -> MockResponse.Builder().code(201).build()
                    path == "/api/v1/items/m2/issue" -> json(403, """{"error":{"code":"no_seerr_user","message":"No user."}}""")
                    path.startsWith("/api/v1/items/") -> json(404, """{"error":{"code":"not_found","message":"No such title."}}""")
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client(token: String? = "r0") = ReeltineeClient(server.url("/"), TokenStore.Memory(token))

    @Test fun cachedVisibilityDoesNotWaitForARefresh() = runBlocking {
        hideFirst = true
        val c = client()
        c.preferences()
        holdPrefs = true
        val job = async { c.preferences() }
        try {
            kotlinx.coroutines.withTimeout(3_000) {
                refreshing.await()
                assertEquals("b", c.home().rows.single().items.single().ref)
                val error = runCatching { c.playChannel("b", DeviceProfile("t", listOf("hls"), emptyList(), emptyList())) }.exceptionOrNull()
                assertTrue(error is ClientError.Busy)
            }
        } finally {
            releaseRefresh.countDown()
            job.await()
        }
    }

    @Test fun anOrdinaryLibraryPlayNeverReadsChannelPreferences() = runBlocking {
        failPrefs = true
        val c = client()
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        val error = runCatching { c.playItem("m1", profile, 0) }.exceptionOrNull()
        assertTrue(error is ClientError.Busy)
        assertTrue(requests.none { it.url.encodedPath.endsWith("/preferences") })
    }

    @Test fun externalLinksCheckOpaqueChannelsAndAllowMoviesWithoutPreferences() = runBlocking {
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        hideFirst = true
        failPrefs = true
        val c = client()
        assertTrue(runCatching { c.playItem("a", profile, 0, fromLink = true) }.isFailure)
        assertTrue(runCatching { c.playItem("m1", profile, 0, fromLink = true) }.exceptionOrNull() is ClientError.Busy)
        failPrefs = false
        assertTrue(runCatching { c.playItem("a", profile, 0, fromLink = true) }.isFailure)
        assertEquals(1, requests.count { it.url.encodedPath.endsWith("/playback") })
    }

    @Test fun unknownVisibilityFailsClosedAndRecoversOnTheNextLoad() = runBlocking {
        hideFirst = true
        failPrefs = true
        val c = client()
        val at = java.time.Instant.EPOCH
        assertTrue(runCatching { c.home() }.isFailure)
        assertTrue(runCatching { c.guide(at, at.plusSeconds(60), null, null) }.isFailure)
        assertTrue(runCatching { c.sports() }.isFailure)
        assertTrue(runCatching { c.playChannel("a", DeviceProfile("t", listOf("hls"), emptyList(), emptyList())) }.isFailure)
        assertTrue(requests.none { it.url.encodedPath.endsWith("/playback") })
        failPrefs = false
        assertEquals("b", c.home().rows.single().items.single().ref)
        assertEquals("b", c.guide(at, at.plusSeconds(60), null, null).channels.single().channel.ref)
        assertTrue(c.sports()!!.games.isEmpty())
    }

    @Test fun hiddenChannelsAreFilteredBeforeFirstUseEvenAcrossGuidePages() = runBlocking {
        hideFirst = true
        val c = ReeltineeClient.forAddress(server.url("/").toString(), TokenStore.Memory("r0"))
        assertEquals("b", c.home().rows.single().items.single().ref)
        assertEquals("24", c.clockPreference.value)
        assertEquals(setOf("a"), c.hiddenChannels.value)
        assertEquals("b", client().favorites("channel").items.single().ref)
        val at = java.time.Instant.EPOCH
        assertEquals("b", c.guide(at, at.plusSeconds(60), null, null).channels.single().channel.ref)
        assertTrue(c.sports()!!.games.isEmpty())
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        assertTrue(runCatching { c.playChannel("a", profile) }.isFailure)
        assertTrue(runCatching { c.playItem("a", profile, 0) }.isFailure)
        assertTrue(runCatching { c.nowNext("a") }.isFailure)
        assertTrue(requests.none { it.url.encodedPath.contains("playback") || it.url.encodedPath.contains("/channels/a/") })
    }

    @Test fun refreshesOnceForConcurrentCallsAndSendsTheBearerToken() = runBlocking {
        val c = client()
        (1..5).map { async { c.home() } }.awaitAll()
        assertEquals(1, refreshes.get())
        val home = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/home" } }
        assertTrue(home.all { it.headers["Authorization"] == "Bearer a1" })
    }

    @Test fun savesGuideCategoriesAsTheWholeListAndResetsWithNull() = runBlocking {
        val c = client()
        val prefs = c.setGuideCategories(listOf(GuideCategoryPref("s:kids"), GuideCategoryPref("s:news", true)))
        assertEquals(listOf(GuideCategoryPref("s:kids")), prefs.guideCategories)
        c.setGuideCategories(null)
        val sent = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/me/preferences" } }
        assertTrue(sent.all { it.method == "PATCH" })
        assertEquals(
            listOf("""{"guide_categories":[{"id":"s:kids","hidden":false},{"id":"s:news","hidden":true}]}""", """{"guide_categories":null}"""),
            sent.map { it.body?.utf8() },
        )
    }

    @Test fun theEditorAsksForEveryChannelCategoryWithHidden() = runBlocking {
        val all = client().allChannelCategories()
        assertEquals(listOf(false, true), all.map { it.hidden })
        val asked = synchronized(requests) { requests.single { it.url.encodedPath == "/api/v1/categories" } }
        assertEquals("channel", asked.url.queryParameter("kind"))
        assertEquals("true", asked.url.queryParameter("all"))
    }

    @Test fun decodesSnakeCaseAndIgnoresUnknownFields() = runBlocking {
        val row = client().home().rows.single()
        val ch = row.items.single()
        assertTrue(ch.isChannel)
        assertEquals("4", ch.asChannel().numberText)
        assertEquals("News", ch.now?.title)
        assertEquals(7 * 3600L, ch.now!!.stopAt.epochSecond - ch.now!!.startAt.epochSecond)
    }

    @Test fun readsAndPatchesJustTheClock() = runBlocking {
        val c = client()
        assertEquals("12", c.preferences().clock)
        assertEquals("12", c.clockPreference.value)
        c.setClock("24")
        assertEquals("24", c.clockPreference.value)
        val patch = synchronized(requests) { requests.last { it.method == "PATCH" } }
        assertEquals("""{"clock":"24"}""", patch.body?.utf8())
    }

    @Test fun readsAndSavesTheAutoSkipPreference() = runBlocking {
        val c = client()
        val p = c.preferences()
        assertEquals("default", p.autoSkipIntros)
        assertEquals(true, p.autoSkipIntrosDefault)
        assertEquals("on", c.setAutoSkipIntros("on").autoSkipIntros)
        val patch = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/me/preferences" && it.method == "PATCH" } }
        assertEquals("""{"auto_skip_intros":"on"}""", patch.body?.utf8())
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test fun anOlderServerHasNoAutoSkip() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; namingStrategy = kotlinx.serialization.json.JsonNamingStrategy.SnakeCase }
        val p = json.decodeFromString(Preferences.serializer(), """{"subtitle_language":"eng"}""")
        assertNull(p.autoSkipIntros)
        val t = json.decodeFromString(Ticket.serializer(), """{"id":"t","method":"hls","url":"/u","live":false,"segments":[{"type":"intro","start_ms":1,"end_ms":9000}],"auto_skip":["intro"]}""")
        assertEquals(listOf("intro"), t.autoSkip)
        assertNull(json.decodeFromString(Ticket.serializer(), """{"id":"t","method":"hls","url":"/u","live":false}""").autoSkip)
    }

    @Test fun readsSharedRecordingsAndTheirPermissions() = runBlocking {
        val recording = client().dvrRecordings().single()
        assertEquals("ch1", recording.channel)
        assertEquals("recording", recording.state)
        assertEquals("Scheduled by Morgan", scheduledBy(recording.owner, recording.mine))
        assertNull(scheduledBy(recording.owner, true))
        assertTrue(recording.shared == true)
        assertTrue(recording.canDelete == true)
    }

    @Test fun dvrRecordingsFallsBackToThePlainListOnAnOlderServer() = runBlocking {
        dvrMissing = true
        assertEquals(listOf("old1"), client().dvrRecordings().map { it.id })
        val paths = synchronized(requests) { requests.map { it.url.encodedPath } }
        assertTrue("/api/v1/dvr/recordings" in paths && "/api/v1/recordings" in paths)
    }

    @Test fun readsSeriesRulesAndDeletesRecordingsAndRules() = runBlocking {
        val c = client()
        val rule = c.recordingSeries().single()
        assertEquals("Scheduled by Morgan", scheduledBy(rule.owner, rule.mine))
        assertTrue(rule.canDelete == true)
        c.deleteRecording("rec1")
        c.deleteRecordingSeries("s1")
        val deletes = synchronized(requests) { requests.filter { it.method == "DELETE" }.map { it.url.encodedPath } }
        assertEquals(listOf("/api/v1/recordings/rec1", "/api/v1/recording-series/s1"), deletes)
        // A cancellation says so, and the server refuses it once the airing has started.
        c.deleteRecording("rec1", onlyScheduled = true)
        assertEquals("only=scheduled", synchronized(requests) { requests.last { it.method == "DELETE" }.url.encodedQuery })
    }

    @Test fun recordsFromTheGuideAndStopsKeepingWhatWasRecorded() = runBlocking {
        val c = client()
        val dvr = c.dvr()
        assertTrue(dvr.enabled && dvr.canRecord && dvr.series && dvr.stop)
        val res = c.scheduleRecording("ch1", "2026-12-08T20:00:00Z", "new")
        assertEquals("rec2", res.recording?.id)
        assertEquals(listOf("Overlaps Game."), res.warnings.map { it.message })
        val post = synchronized(requests) { requests.single { it.method == "POST" && it.url.encodedPath == "/api/v1/recordings" } }
        assertEquals("""{"channel":"ch1","start":"2026-12-08T20:00:00Z","series":"new"}""", post.body?.utf8())
        c.scheduleRecording("ch1", "2026-12-08T21:00:00Z")
        val one = synchronized(requests) { requests.filter { it.method == "POST" && it.url.encodedPath == "/api/v1/recordings" }.last() }
        assertEquals("""{"channel":"ch1","start":"2026-12-08T21:00:00Z"}""", one.body?.utf8())
        c.scheduleRecording("ch1", "2026-12-08T22:00:00Z", shared = false)
        val private = synchronized(requests) { requests.filter { it.method == "POST" && it.url.encodedPath == "/api/v1/recordings" }.last() }
        assertEquals("""{"channel":"ch1","start":"2026-12-08T22:00:00Z","shared":false}""", private.body?.utf8())
        val stopped = c.stopRecording("rec1")
        assertEquals("stopped", stopped.state)
        assertEquals("cmVj", stopped.item)
    }

    @Test fun anIssueReportNeedsA201() = runBlocking {
        val e = runCatching { client().reportIssue("m3", IssueReport("video", "")) }.exceptionOrNull()
        assertTrue(e is ClientError.BadResponse)
    }

    @Test fun readsReportingCapabilityAndPostsAnIssue() = runBlocking {
        val c = client()
        assertTrue(c.item("m1").reportIssue)
        assertFalse(c.item("m2").reportIssue)
        c.reportIssue("m1", IssueReport("subtitles", "Missing captions"))
        val request = synchronized(requests) { requests.single { it.url.encodedPath.endsWith("/issue") } }
        assertEquals("POST", request.method)
        assertEquals("""{"type":"subtitles","message":"Missing captions"}""", request.body?.utf8())

        val error = runCatching { c.reportIssue("m2", IssueReport("audio", "")) }.exceptionOrNull() as ClientError.Server
        assertEquals(403, error.status)
        assertEquals("no_seerr_user", error.code)
    }

    @Test fun aRevokedRefreshTokenSignsOut() = runBlocking {
        val tokens = TokenStore.Memory("revoked")
        val c = ReeltineeClient(server.url("/"), tokens)
        val e = runCatching { c.home() }.exceptionOrNull()
        assertTrue(e is ClientError.SignedOut)
        assertNull(tokens.read())
    }

    @Test fun unwatchedIsOptInAndFollowsTheCursor() = runBlocking {
        val c = client()
        c.titles("movies", "added")
        c.titles("movies", "added", cursor = "next", unwatched = true, decade = 1990)
        val pages = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/movies" } }
        assertEquals(null, pages.first().url.queryParameter("decade"))
        assertEquals("1990", pages.last().url.queryParameter("decade"))
        assertEquals(null, pages.first().url.queryParameter("unwatched"))
        assertEquals("true", pages.last().url.queryParameter("unwatched"))
        assertEquals("next", pages.last().url.queryParameter("cursor"))
    }

    @Test fun aSearchSaysWhenASourceIsStillSearching() = runBlocking {
        val result = client().search("blade")
        assertEquals(listOf("m1"), result.items.map { it.ref })
        assertTrue(result.incomplete)
    }

    @Test fun serverErrorsCarryTheirMessage() = runBlocking {
        val e = runCatching { client().item("x") }.exceptionOrNull() as ClientError.Server
        assertEquals(404, e.status)
        assertEquals("No such title.", e.message)
    }

    @Test fun busyCarriesRetryAfter() = runBlocking {
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        val e = runCatching { client().playChannel("ch1", profile) }.exceptionOrNull() as ClientError.Busy
        assertEquals(7, e.retryAfterSeconds)
    }

    @Test fun aDrainingServerIsBusyForItsRetryAfter() = runBlocking {
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        val e = runCatching { client().playChannel("draining", profile) }.exceptionOrNull() as ClientError.Busy
        assertEquals(10, e.retryAfterSeconds)
        assertEquals("Your server is restarting. Trying again…", e.message)
    }

    @Test fun aGoneTicketsProgressSaysTicketGone() = runBlocking {
        val e = runCatching { client().progress("gone", 1_000, false) }.exceptionOrNull() as ClientError.Server
        assertEquals(410, e.status)
        assertEquals("ticket_gone", e.code)
    }

    @Test fun localTrailersAskForPlaybackWithoutWatchHistory() = runBlocking {
        val api = client()
        api.selectTrailer(LocalTrailer("tr"))
        val profile = DeviceProfile("t", listOf("hls"), emptyList(), emptyList())
        runCatching { api.playItem("tr", profile, 0L) }
        runCatching { api.playItem("film", profile, 0L) }
        val bodies = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/playback" }.map { it.body!!.utf8() } }
        assertTrue(bodies.first().contains("\"trailer\":true"))
        assertFalse(bodies.last().contains("trailer"))
    }

    @Test fun thePlayRequestCarriesTheProfileFlagsAndNoNulls() = runBlocking {
        val profile = DeviceProfile("t", listOf("hls"), listOf(DeviceProfile.VideoSupport("h264")), emptyList())
        runCatching { client().playChannel("ch1", profile) }
        val body = synchronized(requests) { requests.single { it.url.encodedPath == "/api/v1/playback" } }.body!!.utf8()
        assertTrue(body, body.contains("\"hls\":true") && body.contains("\"fmp4\":true"))
        assertTrue(body, body.contains("\"raw\":false"))
        assertFalse(body, body.contains("null"))
    }

    @Test fun mediaUrlsAreHttpOnly() {
        val c = client()
        assertEquals(server.url("/").toString(), c.url("file:///data/data/x"))
        assertEquals(server.url("/api/v1/images/a").toString(), c.url("/api/v1/images/a"))
        assertEquals("https://img.example/p.jpg", c.url("https://img.example/p.jpg"))
    }

    @Test fun aBodyIsNeverCarriedThroughARedirect() = runBlocking {
        val other = MockWebServer().apply { start() }
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse.Builder().code(307).addHeader("Location", other.url("/steal").toString()).build()
            }
            runCatching { client().pairPoll("secret") }
            assertEquals(0, other.requestCount)
        } finally {
            other.close()
        }
    }

    @Test fun pairingStoresTheTokens() = runBlocking {
        val tokens = TokenStore.Memory()
        val c = ReeltineeClient(server.url("/"), tokens)
        assertEquals("morgan", c.pairPoll("s")?.username)
        assertEquals("pr", tokens.read())
        c.home()
        assertEquals(0, refreshes.get())
    }

    /** Leaving sign-in ends the code on the server. */
    @Test fun cancellingACodeSendsTheDeviceSecretWithoutAToken() = runBlocking {
        client(token = null).pairCancel("kd_x")
        val r = synchronized(requests) { requests.single { it.url.encodedPath == "/api/v1/auth/pair/cancel" } }
        assertTrue(r.body?.utf8()?.contains("\"device_secret\":\"kd_x\"") == true)
        assertEquals(null, r.headers["Authorization"])
    }

    @Test fun pairingLookupAndApprovalSendTheCodeAndBearerToken() = runBlocking {
        val c = client()
        assertEquals(PairDevice("Living Room TV", "androidtv", 120), c.pairLookup("ABCD-EFGH"))
        c.pairApprove("ABCD-EFGH")
        for (action in listOf("lookup", "approve")) {
            val r = synchronized(requests) { requests.single { it.url.encodedPath == "/api/v1/auth/pair/$action" } }
            assertEquals("POST", r.method)
            assertEquals("Bearer a1", r.headers["Authorization"])
            assertEquals("""{"code":"ABCD-EFGH"}""", r.body?.utf8())
        }
    }

    @Test fun pairingErrorsPreserveTheStatusCodeAndServerMessage() = runBlocking {
        val c = client()
        val missing = runCatching { c.pairLookup("ABCD-2346") }.exceptionOrNull() as ClientError.Server
        assertEquals(404, missing.status)
        assertEquals("pairing_not_found", missing.code)

        val expired = runCatching { c.pairApprove("ABCD-2345") }.exceptionOrNull() as ClientError.Server
        assertEquals(410, expired.status)
        assertEquals("pairing_expired", expired.code)
        assertEquals("This code expired.", expired.message)
    }

    @Test fun discoveryAndCompatibilityNeedNoToken() = runBlocking {
        val c = client(null)
        assertEquals(ServerCompat.Verdict.Supported, c.compatibility())
        assertNull(synchronized(requests) { requests.single() }.headers["Authorization"])
    }

    @Test fun theTokenNeverGoesToAnotherHost() = runBlocking {
        val other = MockWebServer().apply { enqueue(MockResponse.Builder().body("img").build()); start() }
        try {
            val c = client()
            c.http.newCall(Request.Builder().url(other.url("/poster.png")).build()).execute().close()
            assertNull(other.takeRequest().headers["Authorization"])
            assertFalse(ReeltineeClient.sameOrigin(other.url("/"), server.url("/")))
        } finally {
            other.close()
        }
    }

    @Test fun refsAreEscapedAsOnePathSegment() {
        assertEquals("a%2Fb%20c", ReeltineeClient.q("a/b c"))
        // Review: never a dot segment.
        for (dot in listOf(".", "..")) {
            assertTrue(runCatching { ReeltineeClient.q(dot) }.isFailure)
        }
        assertEquals("..a", ReeltineeClient.q("..a"))
    }

    // Review: a search for "." or ".." is a search, not a path.
    @Test fun queryValuesMayBeDots() = runBlocking {
        assertEquals("..", ReeltineeClient.qv(".."))
        assertEquals("a%2Fb%20c", ReeltineeClient.qv("a/b c"))
        val c = client()
        c.search(".")
        c.search("..")
        val asked = synchronized(requests) { requests.filter { it.url.encodedPath == "/api/v1/search" } }
        assertEquals(listOf(".", ".."), asked.map { it.url.queryParameter("q") })
    }

    // Review: the player's and artwork's calls refresh a token the server refused, as the API's do.
    @Test fun aRefusedTokenIsRefreshedOnceForArtworkToo() = runBlocking {
        val c = client()
        c.home()
        val res = c.http.newCall(Request.Builder().url(c.url("/art/poster.jpg")).build()).execute()
        res.use { assertEquals(200, it.code) }
        assertEquals(2, refreshes.get())
        val art = synchronized(requests) { requests.filter { it.url.encodedPath == "/art/poster.jpg" } }
        assertEquals(listOf("Bearer a1", "Bearer a2"), art.map { it.headers["Authorization"] })
        // Refused again after the refresh: the 401 is the answer, with no loop.
        c.http.newCall(Request.Builder().url(c.url("/art/never.jpg")).build()).execute().use { assertEquals(401, it.code) }
        assertEquals(2, synchronized(requests) { requests.count { it.url.encodedPath == "/art/never.jpg" } })
    }

    // Review: a DELETE without a body doesn't follow a redirect either.
    @Test fun aBodylessDeleteIsNotRedirected() = runBlocking {
        val c = client()
        assertTrue(runCatching { c.deleteRecording("moved") }.isFailure)
        assertEquals(0, synchronized(requests) { requests.count { it.url.encodedPath == "/api/v1/recordings/rec1" } })
    }

    // Review: sign-out leaves no token behind and sends the newest one.
    @Test fun signOutForgetsTheTokenAndLogsOutWithIt() = runBlocking {
        val tokens = TokenStore.Memory("r0")
        val c = ReeltineeClient(server.url("/"), tokens)
        c.home()
        c.signOut()
        assertNull(tokens.read())
        val logout = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/auth/logout" } }
        assertTrue(logout.body?.utf8()?.contains("r1") == true)
    }
}
