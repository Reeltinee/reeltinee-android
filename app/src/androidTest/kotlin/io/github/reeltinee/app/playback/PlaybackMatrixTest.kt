package io.github.reeltinee.app.playback

import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.ui.compose.PlayerSurface
import androidx.test.platform.app.InstrumentationRegistry
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.ui.screens.videoFit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Every delivery mode the server can hand this app, played through the app's own player path.
 *
 * The fixtures (assets/playback-fixtures, synced from the server's
 * server/internal/playback/testdata/fixtures; README.md there) are what the server's own sessions and
 * FFmpeg made for each mode. A fake server on the device's loopback answers the app's play request with
 * the mode's ticket from manifest.json and serves its files, answering Range requests, a live mode's
 * media playlist growing as a channel's does. [PlayerController] asks for the ticket, builds the
 * MediaItem and plays it in its real ExoPlayer (the app's renderers, decoder order and data source), on
 * the same PlayerSurface the player screen uses; each mode must show its first picture and play sound
 * within [DEADLINE_MS].
 *
 * One case per mode in manifest.json: a mode this app is never handed is skipped with its reason
 * ([NOT_FOR_ANDROID]), and a mode the manifest lists that is in neither list fails, so a new server
 * mode can't go untested here.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(Parameterized::class)
class PlaybackMatrixTest(private val mode: String) {
    companion object {
        internal const val ASSETS = "playback-fixtures"
        /**
         * First picture, sound and a moving clock, from the play request. Under a second on an idle
         * emulator; a busy one has taken up to 8 s.
         */
        private const val DEADLINE_MS = 20_000L

        /**
         * Modes this app is never handed, and why. Both need a play request with "raw": true, for the
         * Reeltinee engine (server internal/api playback.go, PlayRequest.Raw and catchup.go), which
         * ReeltineeClient never sends (playChannel sends false, playItem leaves it out; checked on every
         * request below). vod-copy-ts also carries AC-3, which the emulator has no decoder for.
         */
        val NOT_FOR_ANDROID = mapOf(
            "vod-copy-ts" to "a catch-up copy session for the Reeltinee engine: only with \"raw\": true",
            "live-raw" to "a channel's raw ingest for the Reeltinee engine: only with \"raw\": true",
        )

        /** Modes the app is handed: the tickets of a film or episode, a channel and a past program. */
        val PLAYED = setOf(
            "direct", "vod-copy", "vod-convert-audio", "vod-encode",
            "live-pass", "live-copy", "live-convert-audio", "live-encode",
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun modes(): List<String> = listed()

        internal fun manifest(): JsonObject {
            val assets = InstrumentationRegistry.getInstrumentation().context.assets
            val text = assets.open("$ASSETS/manifest.json").use { it.readBytes().decodeToString() }
            return Json.parseToJsonElement(text).jsonObject
        }

        fun listed(): List<String> = manifest()["modes"]!!.jsonArray.map { it.jsonObject["mode"]!!.jsonPrimitive.content }
    }

    @get:Rule val compose = createComposeRule()

    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val playRequests = CopyOnWriteArrayList<String>()
    private val files = CopyOnWriteArrayList<String>()
    private lateinit var spec: JsonObject
    /** When the live media playlist was first asked for (elapsedRealtime), 0 before. */
    @Volatile private var liveStart = 0L
    /** A live playlist has listed every segment of its fixture. */
    @Volatile private var ranOut = false
    private var controller: PlayerController? = null

    private val assets get() = InstrumentationRegistry.getInstrumentation().context.assets

    private fun bytes(name: String): ByteArray = assets.open("$ASSETS/$mode/$name").use { it.readBytes() }

    private fun contentType(name: String) = when (name.substringAfterLast('.')) {
        "m3u8" -> "application/vnd.apple.mpegurl"
        "mp4" -> "video/mp4"
        "m4s" -> "video/iso.segment"
        "ts" -> "video/mp2t"
        else -> "application/octet-stream"
    }

    /**
     * A live mode's media playlist as a channel's grows (README.md, "Serving them in a test"): its first
     * three segments at the first request, one more each target duration since, up to all of them, and
     * never an end.
     */
    private fun growing(text: String): String {
        val lines = text.lines()
        val first = lines.indexOfFirst { it.startsWith("#EXTINF") }
        val head = lines.take(first).filter { it.isNotBlank() && it != "#EXT-X-ENDLIST" }
        val segments = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        for (line in lines.drop(first)) {
            if (line.isBlank() || line == "#EXT-X-ENDLIST") continue
            current += line
            if (!line.startsWith("#")) { segments += current; current = mutableListOf() }
        }
        val target = head.first { it.startsWith("#EXT-X-TARGETDURATION:") }.substringAfter(':').trim().toInt()
        val now = SystemClock.elapsedRealtime()
        synchronized(this) { if (liveStart == 0L) liveStart = now }
        val shown = minOf(segments.size, 3 + ((now - liveStart) / (target * 1000L)).toInt())
        if (shown == segments.size) ranOut = true
        return (head + segments.take(shown).flatten()).joinToString("\n", postfix = "\n")
    }

    private fun serve(request: RecordedRequest, name: String): MockResponse {
        files += name
        var body = bytes(name)
        if (name.endsWith(".m3u8") && spec["live"]!!.jsonPrimitive.boolean && body.decodeToString().contains("#EXTINF")) {
            body = growing(body.decodeToString()).encodeToByteArray()
        }
        val builder = MockResponse.Builder().addHeader("Content-Type", contentType(name)).addHeader("Accept-Ranges", "bytes")
        val range = request.headers["Range"]?.let { Regex("""bytes=(\d*)-(\d*)""").matchEntire(it.trim()) }
        if (range == null) return builder.code(200).body(Buffer().write(body)).build()
        val (a, b) = range.destructured
        val start = if (a.isEmpty()) (body.size - b.toLong()).coerceAtLeast(0) else a.toLong()
        val end = if (a.isEmpty() || b.isEmpty()) body.size - 1L else minOf(b.toLong(), body.size - 1L)
        if (start >= body.size || start > end) {
            return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${body.size}").build()
        }
        return builder.code(206)
            .addHeader("Content-Range", "bytes $start-$end/${body.size}")
            .body(Buffer().write(body, start.toInt(), (end - start + 1).toInt()))
            .build()
    }

    /** The mode's ticket from manifest.json, with its file names as URLs on the fake server. */
    private fun ticket(): String {
        val fields = spec["ticket"]!!.jsonObject.toMutableMap()
        for (key in listOf("url", "raw_url", "probe_url")) {
            fields[key]?.let { fields[key] = JsonPrimitive("/fixtures/$mode/${it.jsonPrimitive.content}") }
        }
        fields["id"] = JsonPrimitive("matrix-$mode")
        return JsonObject(fields).toString()
    }

    @Before fun start() {
        spec = manifest()["modes"]!!.jsonArray.map { it.jsonObject }.first { it["mode"]!!.jsonPrimitive.content == mode }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/me/preferences" -> json("{}")
                    path == "/api/v1/auth/refresh" ->
                        json("""{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/playback" && request.method == "POST" -> {
                        playRequests += request.body?.utf8().orEmpty()
                        // A new ticket is a new session: a channel's playlist starts growing again.
                        liveStart = 0L
                        json(ticket())
                    }
                    path.startsWith("/fixtures/$mode/") -> serve(request, path.substringAfterLast('/'))
                    else -> MockResponse.Builder().code(204).build()
                }
            }
        }
        server.start()
    }

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()

    @After fun stop() {
        controller?.let { c -> InstrumentationRegistry.getInstrumentation().runOnMainSync { c.release() } }
        scope.cancel()
        server.close()
    }

    @Test fun play() {
        assumeTrue("$mode is not for Android: ${NOT_FOR_ANDROID[mode]}", mode !in NOT_FOR_ANDROID)
        if (mode !in PLAYED) fail("$mode is in manifest.json but neither played nor excused here")
        val live = spec["live"]!!.jsonPrimitive.boolean
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext

        var firstFrameAt = 0L
        var audioAt = 0L
        var audioFormat: Format? = null
        var videoFormat: Format? = null
        var error: String? = null
        val c = run {
            var made: PlayerController? = null
            instrumentation.runOnMainSync {
                val client = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))
                // The device's own profile, as MainActivity sends it.
                val profile = Profiles.from(Profiles.readOrBasic { Profiles.read(context) })
                made = PlayerController(context, client, profile, scope).also { pc ->
                    pc.player.addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            if (firstFrameAt == 0L) firstFrameAt = SystemClock.elapsedRealtime()
                        }
                        override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                            error = "${e.errorCodeName}: ${e.cause ?: e.message}"
                        }
                    })
                    pc.player.addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                            if (audioAt == 0L) audioAt = SystemClock.elapsedRealtime()
                        }
                        override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, r: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                            audioFormat = format
                        }
                        override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, r: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                            videoFormat = format
                        }
                    })
                }
            }
            made!!
        }
        controller = c
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                PlayerSurface(player = c.player, modifier = Modifier.align(Alignment.Center).then(videoFit(c.videoAspect)))
            }
        }
        compose.waitForIdle()

        val started = SystemClock.elapsedRealtime()
        instrumentation.runOnMainSync {
            if (live) c.play(Source.Live(Channel(ref = "ch-$mode", title = "Matrix $mode")))
            else c.play(Source.Title("item-$mode", 0))
        }
        var position0 = -1L
        var moved = false
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - started
            var state = ""
            instrumentation.runOnMainSync {
                val pos = c.player.currentPosition
                if (firstFrameAt > 0 && audioAt > 0 && c.player.isPlaying) {
                    if (position0 < 0) position0 = pos else if (pos - position0 >= 300) moved = true
                }
                state = "state=${c.player.playbackState} playing=${c.player.isPlaying} pos=$pos message=${c.message} failed=${c.failed}"
            }
            if (moved) break
            // Any player error fails, but one: a live fixture is a few seconds long, so on a slow emulator
            // its playlist can stop growing before the picture comes (Media3's PlaylistStuckException,
            // which the app answers with a new ticket: a new session here). That is the fixture running
            // out, not the server's stream; the controller giving up still fails.
            error?.let { e -> if (!(live && ranOut && e.contains("PlaylistStuck"))) fail("$mode: the player failed: $e ($state)") }
            if (c.failed) fail("$mode: the player gave up: ${c.message} ($state)")
            if (elapsed > DEADLINE_MS) {
                fail(
                    "$mode: no picture and sound within ${DEADLINE_MS / 1000} s: firstFrame=${firstFrameAt > 0} " +
                        "audio=${audioAt > 0} $state; last error: $error; files asked for: ${files.distinct()}",
                )
            }
            Thread.sleep(50)
        }

        // The app asked for its ticket the way the server hands it this mode, never the engine's raw ingest.
        assertTrue("a play request", playRequests.isNotEmpty())
        for (r in playRequests) assertFalse("the app asked for raw: $r", r.contains("\"raw\":true"))
        // What played is what the server made.
        val video = spec["video"]!!.jsonObject
        val audio = spec["audio"]!!.jsonObject
        assertEquals(MimeTypes.VIDEO_H264, videoFormat?.sampleMimeType)
        assertEquals(video["width"]!!.jsonPrimitive.int, videoFormat?.width)
        assertEquals(video["height"]!!.jsonPrimitive.int, videoFormat?.height)
        assertEquals(MimeTypes.AUDIO_AAC, audioFormat?.sampleMimeType)
        assertEquals(audio["channels"]!!.jsonPrimitive.int, audioFormat?.channelCount)
        assertFalse("the controller says: ${c.message}", c.failed)

        val picture = firstFrameAt - started
        val sound = audioAt - started
        instrumentation.sendStatus(2, Bundle().apply { putString("playback", "$mode picture=${picture}ms sound=${sound}ms") })
    }
}

/** The matrix and manifest.json agree: every mode is played or excused, and neither list names a mode it lacks. */
@RunWith(org.junit.runners.JUnit4::class)
class PlaybackMatrixCoverageTest {
    @Test fun everyManifestModeIsPlayedOrExcused() {
        val listed = PlaybackMatrixTest.listed().toSet()
        val played = PlaybackMatrixTest.PLAYED
        val excused = PlaybackMatrixTest.NOT_FOR_ANDROID.keys
        val unknown = listed - played - excused
        assertTrue("manifest.json lists modes the matrix neither plays nor excuses: $unknown", unknown.isEmpty())
        val stale = (played + excused) - listed
        assertTrue("modes no longer in manifest.json: $stale", stale.isEmpty())
        assertTrue("a mode can't be both played and excused", (played intersect excused).isEmpty())
    }
}
