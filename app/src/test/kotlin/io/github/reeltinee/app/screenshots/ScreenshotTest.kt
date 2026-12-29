package io.github.reeltinee.app.screenshots

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.reeltinee.app.Demo
import io.github.reeltinee.app.MainActivity
import io.github.reeltinee.app.ui.ImageLoadTracker
import io.github.reeltinee.app.ui.screens.LiveTvPrefs
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.mockkStatic
import okhttp3.Interceptor
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.TimeZone

/**
 * The app's screens on a 1080p Google TV, compared with the approved baselines in
 * src/test/screenshots (README, Testing). Robolectric runs the real app against the demo catalog
 * (debug builds' made-up server), driven with the remote's keys, at a fixed time and time zone, so a
 * picture changes only when the screen does.
 *
 * `./gradlew :app:recordRoborazziDebug` records new baselines, `verifyRoborazziDebug` fails on a
 * difference beyond [OPTIONS]'s threshold and writes the comparison images to build/outputs/roborazzi.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ScreenshotTest {
    // The v2 rule: under the old one a reply could resume the app's code on a network thread, and a
    // screen that changed there was sometimes never redrawn.
    @get:Rule val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private var zone: TimeZone? = null
    private val wideArt = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Before fun fixTime() {
        // A TV: the app picks its layout by the Leanback feature (isPhone), which Robolectric's
        // television qualifier alone doesn't declare; without it these were phone screens.
        shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        ImageLoadTracker.crossfadeAllowed = false
        ImageLoadTracker.onLoaded = { request ->
            val id = request.data.toString().substringAfter("/fixture-art/wide/", "")
            if (id.isNotEmpty()) wideArt.add(id)
        }
        ImageLoadTracker.inFlight.set(0)
        decodeOnce()
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"))
        mockkStatic(Instant::class)
        every { Instant.now() } returns NOW
    }

    /**
     * One picture decoded here, on the main thread, before the app has any. The first decode looks up the
     * Java classes the native graphics use; on one of the image loader's threads that lookup could
     * fail and abort the test JVM ("Class not found: java/nio/FloatBuffer").
     */
    private fun decodeOnce() {
        val dot = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val png = File.createTempFile("dot", ".png")
        png.outputStream().use { dot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // From a file, as the image loader does: only that needs the classes.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(png))
        png.delete()
    }

    @After fun close() {
        scenario?.close()
        ImageLoadTracker.onLoaded = null
        ImageLoadTracker.crossfadeAllowed = true
        ImageLoadTracker.inFlight.set(0)
        unmockkStatic(Instant::class)
        zone?.let(TimeZone::setDefault)
    }

    private fun launch(configure: Intent.() -> Unit = {}) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra("demo", true)
            .apply(configure)
        scenario = ActivityScenario.launch(intent)
    }

    private fun waitFor(text: String, ms: Long = 10_000) = waitForNode("text $text", hasText(text, substring = true), ms)

    private fun waitForPoster(title: String) = waitForNode(
        "$title poster", hasContentDescription(title) and hasAnyAncestor(hasTestTag("library.grid")), 10_000, false,
    )

    private fun waitForTag(tag: String, ms: Long = 10_000) = waitForNode("tag $tag", hasTestTag(tag), ms)

    /** Waits for [matcher]; a timeout says what the screen held instead. */
    private fun waitForNode(what: String, matcher: SemanticsMatcher, ms: Long, unmerged: Boolean = true) {
        try {
            compose.waitUntil(ms) { compose.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("no $what after $ms ms; on screen: ${onScreen()}", e)
        }
    }

    /** Every text, content description and test tag on screen, every window. */
    private fun onScreen(): String = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true)
        .fetchSemanticsNodes().flatMap { n ->
            val c = n.config
            listOfNotNull(
                c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
                c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
                c.getOrNull(SemanticsProperties.TestTag)?.let { "#$it" },
            )
        }.filter { it.isNotBlank() }.distinct().joinToString(" | ")

    /** Clicks the first clickable node matching [matcher] (a click, not the remote: focus doesn't matter). */
    private fun click(what: String, matcher: SemanticsMatcher) {
        // The merged tree: a tile's click is on the node its texts merge into.
        waitForNode(what, matcher and hasClickAction(), 10_000, unmerged = false)
        // The node's click action, not a touch: TV Material's tabs and surfaces ignore touches.
        compose.onAllNodes(matcher and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** A finger on the first node showing [text]: a phone's tabs and programs answer touches. */
    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodes(hasText(text), useUnmergedTree = true).onFirst().performTouchInput { click() }
        compose.waitForIdle()
    }

    /** The remote's keys, through the activity as a TV delivers them. */
    private fun press(vararg keys: Int) {
        for (k in keys) {
            scenario!!.onActivity { a ->
                a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k))
                a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
            }
            compose.waitForIdle()
        }
    }

    private fun playLiveTile() {
        waitForNode("Live TV focused", hasTestTag("tile.live") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    @Test fun tvLiveTileOpensTheGuideOnTheLastChannelWithoutPlaying() {
        launch { putExtra("catalog", "lateChannel"); putExtra("guidePage", 12); putExtra("longRows", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("guide.screen")
        waitForNode("last channel", hasText("The Evening Report") and isFocused(), 10_000, false)
        check(Demo.playback.starts.isEmpty())
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("player")
        waitForPlayback(5_000) { Demo.playback.starts.isNotEmpty() }
        check(Demo.playback.starts.single().second == "ch-harbor")
    }

    @Test fun tvOpeningChoiceSurvivesReopeningAndIgnoresTheOldHoldMenuSetting() {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            .edit().putString("live_start", "Channels").apply()
        val prefs = LiveTvPrefs(app)
        check(prefs.start == LiveTvPrefs.GUIDE)
        prefs.chooseStart(LiveTvPrefs.CHANNELS)
        check(LiveTvPrefs(app).start == LiveTvPrefs.CHANNELS)
        prefs.chooseStart(LiveTvPrefs.LAST)
        launch()
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("player")
        waitForPlayback(5_000) { Demo.playback.starts.isNotEmpty() }
        check(Demo.playback.starts.single().second == "ch-harbor")
    }

    @Test fun tvGuideWrapsChannelNamesAndKeepsTheTimeBesideTheName() {
        launch()
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("guide.times")
        for ((ref, title) in listOf("ch-harbor" to "Harbor 4 News", "ch-northside" to "Northside Sports")) {
            val name = hasText(title) and hasAnyAncestor(hasTestTag("guide.channel.$ref"))
            compose.onNode(name, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get ->
                    val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    check(get(lines) && lines.single().lineCount == 2 && !lines.single().hasVisualOverflow)
                }
        }
        val label = compose.onNode(hasText("4  Harbor 4 News") and hasAnyAncestor(hasTestTag("guide.hero.channel")),
            useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val times = compose.onNode(hasTestTag("guide.times"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        check(kotlin.math.abs(times.left - label.right) < label.height) { "Gap between $label and $times" }
    }

    @Test fun tvGuideFiltersOnRestAndKeepsTheColumnWhenEnteringRows() {
        launch()
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForNode("first program", hasText("The Evening Report") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_UP)
        waitForNode("Earlier", hasContentDescription("Earlier") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        val all = hasTestTag("guide.category.all")
        waitForNode("All channels", all and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP)
        val recent = hasTestTag("guide.category.reeltinee:recent")
        waitForNode("recent channels", recent and isFocused(), 5_000, false)
        compose.mainClock.advanceTimeBy(600)
        waitForNode("recent rows", hasText("The Evening Report") and hasAnyAncestor(hasTestTag("guide.screen")), 5_000)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitForNode("recent program", hasText("The Evening Report") and isFocused(), 5_000, false)
        compose.onNode(recent).assertIsDisplayed()
        compose.onAllNodes(hasText("Night Train") and hasAnyAncestor(hasTestTag("guide.screen"))).assertCountEquals(0)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("last recent channel", hasText("Match of the Week") and isFocused(), 5_000, false)
        check(Demo.playback.starts.isEmpty())
    }

    /** Waits on what the server was asked. Replies resume on the main looper, which Robolectric leaves
     *  queued unless it is drained on every poll. */
    private fun waitForPlayback(ms: Long, reached: () -> Boolean) = compose.waitUntil(ms) {
        compose.waitForIdle()
        reached()
    }

    private fun waitForNorthsideSwitch(log: Demo.PlaybackLog, timeoutMs: Long) {
        // The replacement POST waits for the first ticket's DELETE to finish on the main
        // looper. Its reply can arrive after press() returns. Drain it on every poll.
        try {
            compose.waitUntil(timeoutMs) {
                compose.waitForIdle()
                log.starts.size >= 2
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Channel switch timed out. Starts=${log.starts}, stops=${log.stops}, screen=${onScreen()}", e)
        }
        check(log.starts.map { it.second } == listOf("ch-harbor", "ch-northside")) { "Unexpected starts: ${log.starts}" }
        check(log.stops == listOf(log.starts.first().first)) { "Unexpected stops: ${log.stops}" }
    }

    @Test fun miniGuideHonorsDownThenEnterBeforeTheNextFrame() {
        launch()
        waitFor("The Evening Report")
        playLiveTile()
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        waitForTag("mini.row.ch-cinema")
        scenario!!.onActivity { activity ->
            for (key in listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_ENTER)) {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            }
        }
        waitForPlayback(5_000) { log.starts.size >= 2 }
        check(log.starts.map { it.second } == listOf("ch-harbor", "ch-cinema")) { log.starts.toString() }
    }

    @Test fun miniGuideBrowsesTimeAndChannelsWithoutTuningUntilEnter() {
        launch()
        waitFor("The Evening Report")
        playLiveTile()
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        waitForTag("mini.row.ch-harbor")
        waitForTag("mini.row.ch-cinema")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitForNode("future program", hasAnyAncestor(hasTestTag("mini.heading")) and hasText("Highlights", substring = true), 5_000)
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-cinema")
        systemBack()
        compose.onAllNodes(hasTestTag("live.miniGuide")).assertCountEquals(0)
        check(log.starts.size == 1 && log.stops.isEmpty())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        press(KeyEvent.KEYCODE_ENTER)
        waitForNorthsideSwitch(log, 5_000)
        press(KeyEvent.KEYCODE_DPAD_UP)
        waitForTag("mini.selected.ch-harbor")
        press(KeyEvent.KEYCODE_ESCAPE)
        compose.onAllNodes(hasTestTag("live.miniGuide")).assertCountEquals(0)
        check(log.starts.size == 2)
    }

    @Test fun miniGuideWaitsForThePlayingChannelBeforeAcceptingEnter() {
        launch { putExtra("catalog", "lateChannel"); putExtra("guidePage", 12); putExtra("longRows", true) }
        waitFor("The Evening Report")
        val log = Demo.playback
        val gate = java.util.concurrent.CountDownLatch(1)
        log.guideGate = gate
        try {
            playLiveTile()
            waitForPlayback(5_000) { log.starts.size == 1 }
            press(KeyEvent.KEYCODE_DPAD_UP)
            waitForTag("live.miniGuide")
            press(KeyEvent.KEYCODE_ENTER)
            waitForTag("live.miniGuide")
            gate.countDown()
            waitForTag("mini.selected.ch-valley~5")
            check(log.starts.size == 1 && log.stops.isEmpty())
        } finally {
            gate.countDown()
            log.guideGate = null
        }
    }

    @Test fun miniGuideResetsIdleTimeAndChannelKeysStillTuneImmediately() {
        launch()
        waitFor("The Evening Report")
        playLiveTile()
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        compose.mainClock.advanceTimeBy(10_000)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.mainClock.advanceTimeBy(10_000)
        waitForTag("live.miniGuide")
        compose.mainClock.advanceTimeBy(5_200)
        compose.onAllNodes(hasTestTag("live.miniGuide")).assertCountEquals(0)
        check(log.starts.size == 1 && log.stops.isEmpty())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("live.miniGuide")
        press(KeyEvent.KEYCODE_CHANNEL_UP)
        waitForNorthsideSwitch(log, 5_000)
        compose.onAllNodes(hasTestTag("live.miniGuide")).assertCountEquals(0)
    }

    private fun failChannelStarts(phone: Boolean, failures: Int): AtomicInteger {
        val attempts = AtomicInteger()
        launchIntercepted({ chain ->
            val request = chain.request()
            if (request.method == "POST" && request.url.encodedPath == "/api/v1/playback" &&
                attempts.incrementAndGet() <= failures
            ) {
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(409).message("Unavailable")
                    .body("""{"error":{"code":"unavailable","message":"no stream available"}}""".toResponseBody())
                    .build()
            } else chain.proceed(request)
        }) { putExtra("phone", phone) }
        waitFor("The Evening Report")
        return attempts
    }

    @Test fun aBusyChannelKeepsItsAutomaticRetryMessage() {
        launchIntercepted({ chain ->
            val request = chain.request()
            if (request.method == "POST" && request.url.encodedPath == "/api/v1/playback") {
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(503).message("Busy").header("Retry-After", "15")
                    .body("""{"error":{"code":"channel_busy","message":"all connections in use"}}""".toResponseBody())
                    .build()
            } else chain.proceed(request)
        }) { }
        waitFor("The Evening Report")
        playLiveTile()
        waitFor("All connections for this channel are in use")
        compose.onAllNodes(hasTestTag("live.trouble")).assertCountEquals(0)
        compose.onAllNodes(hasTestTag("retry")).assertCountEquals(0)
        systemBack()
        waitForHome()
    }

    @Test fun tvFailureKeepsRetryChannelsAndTheMiniGuideAvailable() {
        val attempts = failChannelStarts(phone = false, failures = 2)
        playLiveTile()
        waitFor("Harbor 4 News isn't playing")
        waitFor("No stream available.")
        waitForTag("live.trouble.cat")
        val retry = hasTestTag("retry") and isFocused()
        waitForNode("Retry first", retry, 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        systemBack()
        waitForNode("Retry again", retry, 5_000, false)
        check(attempts.get() == 1)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitForNode("Other channels", hasTestTag("live.trouble.channels") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.action.leave")
        compose.onAllNodes(hasTestTag("live.action.controls")).assertCountEquals(0)
        systemBack()
        waitForNode("Retry after the list", retry, 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(5_000) { attempts.get() == 2 }
        waitForNode("Retry after another failure", retry, 5_000, false)
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        compose.waitUntil(5_000) { attempts.get() == 3 }
        waitForTag("live.label")
        compose.onAllNodes(hasTestTag("live.trouble")).assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneFailureShowsTheReasonAndCanRetryOrClose() {
        val attempts = failChannelStarts(phone = true, failures = 2)
        click("Live TV", hasTestTag("tile.live"))
        waitFor("No stream available.")
        waitForTag("live.trouble.cat")
        compose.onAllNodes(hasText("Other channels")).assertCountEquals(0)
        click("Retry", hasTestTag("retry"))
        compose.waitUntil(5_000) { attempts.get() == 2 }
        waitFor("Harbor 4 News isn't playing")
        click("Close", hasTestTag("live.trouble.close"))
        waitForHome()
        compose.onAllNodes(hasTestTag("live.trouble")).assertCountEquals(0)
    }

    @Test fun holdingAChannelShowsItsScheduleWithoutChangingTheTune() {
        launch()
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("live.label")
        waitForPlayback(5_000) { Demo.playback.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        longClick("Channel schedule", hasTestTag("switcher.channel.ch-northside"))
        waitFor("Channel schedule")
        waitFor("Watch live  ·  ")
        click("Close", hasText("Close"))
        waitForTag("switcher")
        check(Demo.playback.starts.size == 1 && Demo.playback.stops.isEmpty())
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun largePhoneFailureKeepsAllTheWordsAndDropsTheCat() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        failChannelStarts(phone = true, failures = 1)
        click("Live TV", hasTestTag("tile.live"))
        waitFor("Harbor 4 News isn't playing")
        waitFor("No stream available.")
        compose.onAllNodes(hasTestTag("live.trouble.cat"), useUnmergedTree = true).assertCountEquals(0)
        compose.onNode(hasTestTag("retry")).performScrollTo().assertIsDisplayed()
        systemBack()
        waitForHome()
    }

    @Test @Config(qualifiers = "w400dp-h400dp-port-xhdpi")
    fun shortPhoneMiniGuideKeepsTheLastSelectionVisibleAtDoubleTextSize() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.live.watch")
        waitForPlayback(5_000) { Demo.playback.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        val initialHeight = compose.onNode(hasTestTag("mini.selected.ch-northside"), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        repeat(6, KeyEvent.KEYCODE_DPAD_DOWN)
        val last = hasTestTag("mini.selected.ch-valley")
        waitForTag("mini.selected.ch-valley")
        val selection = compose.onNode(last, useUnmergedTree = true)
        selection.assertIsDisplayed()
        check(selection.fetchSemanticsNode().boundsInRoot.height >= initialHeight)
        check(Demo.playback.starts.size == 1)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun keyboardBrowsesOverThePhonePictureAndEscapeKeepsPlaying() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.live.watch")
        waitForPlayback(5_000) { Demo.playback.starts.size == 1 }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-northside")
        press(KeyEvent.KEYCODE_ESCAPE)
        compose.onAllNodes(hasTestTag("live.miniGuide")).assertCountEquals(0)
        check(Demo.playback.starts.size == 1 && Demo.playback.stops.isEmpty())
    }

    private fun repeat(times: Int, key: Int) = press(*IntArray(times) { key })

    @Test fun backDuringCloseReturnsFocusToMovies() {
        launch()
        waitFor("The Evening Report")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("library.grid")
        waitForSettled()
        compose.mainClock.autoAdvance = false
        try {
            press(KeyEvent.KEYCODE_BACK)
            compose.mainClock.advanceTimeBy(48)
            press(KeyEvent.KEYCODE_BACK)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        waitForSettled()
        waitForNode("Movies focused", hasTestTag("tile.movies") and isFocused(), 5_000, false)
        compose.onAllNodes(hasTestTag("place.stage"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun downFromEmptySavedLeavesTheTabsUsable() {
        launch { putExtra("catalog", "emptySaved") }
        waitFor("The Evening Report")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("No saved movies or shows yet")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("Titles focused", hasTestTag("place.tab.titles") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("favorites.channels")
        waitForNode("First channel", hasContentDescription("Harbor 4 News", substring = true) and isFocused(), 5_000, false)
    }

    /**
     * Advances the Compose virtual clock past all springs and debounces, then waits deterministically
     * until every Coil image request has completed (including chained renders such as title ground
     * tinting after a poster loads), with no wall-clock sleep or crossfade timing dependence.
     */
    private fun waitForSettled() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
        repeat(2) {
            compose.waitUntil(10_000L) {
                compose.waitForIdle()
                ImageLoadTracker.inFlight.get() == 0
            }
            compose.mainClock.advanceTimeBy(600L)
            compose.waitForIdle()
        }
    }

    /**
     * Every window (a dialog or panel too), once animations and all image loads have settled
     * deterministically.
     */
    private fun capture(name: String) {
        for (attempt in 1..ATTEMPTS) {
            waitForSettled()
            try {
                captureScreenRoboImage("src/test/screenshots/$name.png", OPTIONS)
                return
            } catch (e: AssertionError) {
                if (attempt == ATTEMPTS) throw e
            }
        }
    }

    /** Holds OK / long-presses the first node matching [matcher]. */
    private fun longClick(what: String, matcher: SemanticsMatcher) {
        waitForNode(what, matcher, 10_000, unmerged = false)
        compose.onAllNodes(matcher).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
    }

    /** Opens Live TV's Guide from Home's Live TV tile menu (TV or phone). */
    private fun openLiveGuide() {
        longClick("Live TV tile", hasTestTag("tile.live"))
        click("Guide", hasText("Guide"))
    }

    /** Waits for Home's tiles to load. */
    private fun waitForHome() {
        waitForTag("tile.live")
        waitForTag("tile.movies")
        waitForTag("tile.search")
    }

    // Continue watching first has poster art. An idle image loader between the Home
    // reply and the detail replies does not mean the final backdrops have arrived.
    private fun waitForHomeArt(phone: Boolean = false) {
        compose.waitUntil(10_000) { "0" in wideArt && (phone || "3" in wideArt) }
    }

    private fun livePages(phone: Boolean) {
        launch { putExtra("phone", phone); putExtra("catalog", "rules") }
        val prefix = if (phone) "phone" else "tv"
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        waitFor("Recordings")
        click("Sports", hasText("Sports"))
        waitFor("Harbor City Gulls")
        if (!phone) waitFor("Total yards")
        capture("$prefix-sports")
        fun tab(label: String) {
            val matcher = hasTestTag("live.tab.$label")
            compose.onNode(matcher, useUnmergedTree = true).performScrollTo()
            click(label, hasText(label) and hasAnyAncestor(matcher))
        }
        tab("Recordings")
        waitFor("Tidewater Live")
        waitFor("Delete recording")
        compose.onAllNodes(hasText("Delete recording")).assertCountEquals(1)
        capture("$prefix-recordings")
        compose.onAllNodes(hasTestTag("live.tab.Recording rules")).assertCountEquals(0)
        click("Recording rules", hasText("Recording rules"))
        waitFor("Cancel rule")
        capture("$prefix-rules")
        click("cancel rule", hasText("Cancel rule"))
        waitFor("Keep rule")
        capture("$prefix-rule-question")
        click("keep rule", hasText("Keep rule"))
        click("Back to recordings", hasText("Back to recordings"))
        waitFor("Tidewater Live")
        tab("Channels")
        waitForTag(if (phone) "phone.channel.ch-harbor" else "channels.channel.ch-harbor")
        if (phone) {
            val recent = hasText("Recently watched") and hasAnyAncestor(hasTestTag("phone.channels"))
            val first = compose.onNode(recent, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
            check(first.positionInRoot.x >= 0f) { "The first channel group opened off screen" }
        }
        capture("$prefix-channels")
    }

    @Test fun tvThreeDigitScore() {
        launch { putExtra("catalog", "bigScores") }
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Sports", hasText("Sports"))
        waitFor("128 – 117")
        waitFor("Total yards")
        compose.onNode(hasTestTag("sports.score"), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get ->
                val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                check(get(results) && !results.single().hasVisualOverflow)
            }
        capture("tv-three-digit-score")
    }

    @Test fun tvLivePages() = livePages(false)

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneLivePages() = livePages(true)

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneProfiles() {
        launch { putExtra("phone", true); putExtra("profiles", "household") }
        waitForTag("avatar.owl")
        capture("phone-whos-watching")
        click("Alex", hasText("Alex"))
        waitFor("The Evening Report")
        tapPerson()
        waitFor("Switch profile")
        capture("phone-switch-profile")
    }

    private fun tapPerson() {
        compose.onNode(hasTestTag("phone.person"), useUnmergedTree = true).performTouchInput { click() }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneSettings() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        compose.onNode(hasTestTag("topbar.Settings"), useUnmergedTree = true).performTouchInput { click() }
        waitForTag("settings.list")
        compose.onNode(hasTestTag("settings.list")).performScrollToNode(hasText("Color Tiles"))
        waitFor("Color Tiles")
        capture("phone-settings")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun memberClockInGuide() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        compose.onNode(hasTestTag("topbar.Settings"), useUnmergedTree = true).performTouchInput { click() }
        waitForTag("settings.list")
        val list = compose.onNode(hasTestTag("settings.list"))
        compose.waitUntil(10_000) { runCatching { list.performScrollToNode(hasTestTag("settings.clock.24")) }.isSuccess }
        tap("24-hour")
        compose.onNode(hasTestTag("place.close"), useUnmergedTree = true).performTouchInput { click() }
        waitFor("19:10")
        openLiveGuide()
        waitFor("Next · 19:50")
        waitForTag("place.close")
        capture("phone-guide-24-hour")
    }

    private fun catalog(mode: String, phone: Boolean) {
        if (mode == "loading") Demo.homeGate = java.util.concurrent.CountDownLatch(1)
        try {
            launch {
                putExtra("phone", phone)
                if (mode == "kids") putExtra("kids", "pin") else putExtra("catalog", mode)
            }
            val prefix = if (phone) "phone" else "tv"
            when (mode) {
                "firstRun" -> {
                    waitFor("Skip setup")
                    waitFor("None picked yet")
                    waitFor("Northside Sports")
                    if (!phone) waitForNode("first channel focused", hasText("Harbor 4 News") and isFocused(), 5_000, false)
                }
                "noLive" -> {
                    waitForTag("tile.continue")
                    compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("tile.live")).fetchSemanticsNodes().isEmpty() }
                    if (!phone) waitForNode("restored focus", hasTestTag("tile.continue") and isFocused(), 5_000, false)
                }
                "noLibrary" -> waitFor("Your library isn't connected yet")
                "empty" -> waitFor("No channels or library yet")
                "failed" -> waitFor("Couldn't load")
                "loading" -> waitForHome()
                else -> waitFor("The Evening Report")
            }
            capture("$prefix-$mode")
            if (mode == "firstRun") {
                click("Next", hasText("Next"))
                waitFor("Off")
                capture("$prefix-first-run-subtitles")
            }
        } finally {
            Demo.homeGate?.countDown()
            Demo.homeGate = null
        }
    }

    @Test fun tvFirstRun() = catalog("firstRun", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneFirstRun() = catalog("firstRun", true)
    @Test fun tvNoLive() = catalog("noLive", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneNoLive() = catalog("noLive", true)
    @Test fun tvNoLibrary() = catalog("noLibrary", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneNoLibrary() = catalog("noLibrary", true)
    @Test fun tvEmpty() = catalog("empty", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneEmpty() = catalog("empty", true)
    @Test fun tvFailed() = catalog("failed", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneFailed() = catalog("failed", true)
    @Test fun tvKids() = catalog("kids", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneKids() = catalog("kids", true)
    @Test fun tvLoading() = catalog("loading", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneLoading() = catalog("loading", true)
    /** Freeze network loading during the launch fade so no late artwork changes this frame. */
    private fun launchFrame(phone: Boolean) {
        Demo.homeGate = java.util.concurrent.CountDownLatch(1)
        compose.mainClock.autoAdvance = false
        try {
            launch { putExtra("phone", phone); putExtra("catalog", "loading") }
            val looper = shadowOf(android.os.Looper.getMainLooper())
            repeat(120) {
                looper.idle()
                if (compose.onAllNodes(hasTestTag("tile.movies")).fetchSemanticsNodes(false).isNotEmpty()) {
                    compose.mainClock.advanceTimeBy(96L)
                    looper.idle()
                    val prefix = if (phone) "phone" else "tv"
                    captureScreenRoboImage("src/test/screenshots/$prefix-launch.png", OPTIONS)
                    return
                }
                compose.mainClock.advanceTimeByFrame()
            }
            error("Home never appeared")
        } finally {
            compose.mainClock.autoAdvance = true
            Demo.homeGate?.countDown()
            Demo.homeGate = null
        }
    }

    @Test fun tvLaunch() = launchFrame(false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneLaunch() = launchFrame(true)

    private fun filters(phone: Boolean) {
        launch { putExtra("phone", phone) }
        waitFor("The Evening Report")
        click("Movies", hasTestTag("tile.movies"))
        waitFor("Drama")
        waitForPoster("The Long Light")
        click("Filter", hasTestTag("library.filter"))
        waitFor("Unwatched")
        val prefix = if (phone) "phone" else "tv"
        capture("$prefix-filters")
        click("Unwatched", hasText("Unwatched"))
        waitFor("Filter · 1")
        compose.onNode(hasTestTag("place.tabs")).performScrollToNode(hasText("Coming soon"))
        click("Coming soon", hasText("Coming soon"))
        waitForPoster("A Kite for Clara")
        capture("$prefix-coming-soon")
    }

    @Test fun streamNowKeepsNamedShelvesAndRepeatedTitles() {
        launch()
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitFor("Drama")
        compose.onNode(hasTestTag("place.tabs")).performScrollToNode(hasText("Stream now"))
        click("Stream now", hasText("Stream now"))
        waitFor("Top rated to stream")
        waitFor("Drama to stream")
    }

    @Test fun failedLandingKeepsMoviesAndOffersRetry() {
        launch { putExtra("catalog", "failedLanding") }
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForPoster("The Long Light")
        click("Retry", hasTestTag("library.retryTabs"))
        waitForPoster("The Long Light")
    }

    @Test fun tvFilters() = filters(false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneFilters() = filters(true)

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneResumeLink() {
        launch {
            putExtra("phone", true)
            action = Intent.ACTION_VIEW
            data = Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("The Long Light")
        waitForTag("player.controls")
        capture("phone-resume-link")
    }


    private fun signIn(phone: Boolean, setup: Boolean) {
        launch {
            putExtra("phone", phone)
            putExtra(if (setup) "noServer" else "signedOut", true)
            putExtra("pairPolls", 500)
        }
        waitFor(if (setup) "Server address" else "RLTN-4823")
        capture((if (phone) "phone-" else "tv-") + if (setup) "server" else "pair")
    }

    @Test fun tvServer() = signIn(false, true)
    @Test fun tvPair() = signIn(false, false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phoneServer() = signIn(true, true)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi") fun phonePair() = signIn(true, false)

    @Test fun tvSearch() {
        launch()
        waitFor("8 movies")
        click("Search", hasTestTag("tile.search"))
        waitForTag("search.key.A")
        for (key in "HAR") click("letter $key", hasTestTag("search.key.$key"))
        waitFor("Harbor Lights")
        waitFor("Harbor 4 News")
        capture("tv-search")
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneSearch() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Search", hasTestTag("tile.search"))
        waitForTag("search.field")
        capture("phone-search-empty")
        compose.onNode(hasTestTag("search.field")).performTextInput("har")
        waitFor("Harbor Lights")
        waitFor("Harbor 4 News")
        capture("phone-search")
    }

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun tabletHome() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        checkHomeAboveDock()
        capture("tablet-home")
    }

    private fun checkHomeAboveDock() {
        val dock = compose.onNode(hasTestTag("dock.home")).fetchSemanticsNode()
        check(dock.config[SemanticsProperties.Selected])
        for (tile in listOf("live", "continue", "suggestions", "movies", "shows", "saved", "search")) {
            val bounds = compose.onNode(hasTestTag("tile.$tile")).fetchSemanticsNode().boundsInRoot
            check(bounds.height > 0 && bounds.bottom <= dock.boundsInRoot.top)
        }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneHomeCompact() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        checkHomeAboveDock()
        capture("phone-home-390")
        click("Live TV", hasTestTag("dock.live"))
        waitForTag("phone.channel.ch-harbor")
    }

    @Test @Config(qualifiers = "w600dp-h1024dp-port-xhdpi")
    fun uprightTabletSavedUsesTheWholeRow() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Saved", hasTestTag("dock.saved"))
        val grid = hasTestTag("favorites.grid")
        waitForTag("favorites.grid")
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitFor("Tidewater Live")
        waitFor("The Coastline Hour")
        capture("tablet-saved")
        val row = compose.onNode(grid).fetchSemanticsNode().boundsInRoot
        val first = compose.onNode(hasContentDescription("Tidewater Live", substring = true) and hasAnyAncestor(grid))
        val last = compose.onNode(hasContentDescription("The Coastline Hour", substring = true) and hasAnyAncestor(grid))
        check(first.fetchSemanticsNode().boundsInRoot.top == last.fetchSemanticsNode().boundsInRoot.top)
        check(first.fetchSemanticsNode().boundsInRoot.left - row.left == row.right - last.fetchSemanticsNode().boundsInRoot.right)
    }

    @Test @Config(qualifiers = "w1200dp-h800dp-land-xhdpi")
    fun tabletWide() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        waitForHomeArt()
        waitForTag("dock.home")
        capture("tablet-wide-home")
        click("Movies", hasTestTag("dock.movies"))
        waitFor("The Long Light")
        waitFor("Drama")
        capture("tablet-wide-movies")
    }

    @Test @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun phoneSideways() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        capture("phone-sideways-home")
        click("Live TV", hasTestTag("tile.live"))
        waitFor("Northside Sports")
        capture("phone-sideways-watch")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneLiveIdlePromptHasKeepAndStop() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.channels")
        waitForSettled()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofHours(4))
        compose.mainClock.advanceTimeBy(500)
        waitFor("Are you still watching?")
        waitFor("Stop")
        click("Keep watching", hasText("Keep watching"))
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodes(hasText("Are you still watching?")).assertCountEquals(0)
        waitForTag("phone.channels")
    }

    @Test fun savedLoadFailureOffersRetry() {
        launch { putExtra("catalog", "failedRecordings") }
        waitFor("The Evening Report")
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("favorites.grid")
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitFor("Couldn't load recordings.")
        waitFor("Try again")
        compose.onAllNodes(hasText("No recordings yet.")).assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneCollectionTitles() {
        launch { putExtra("phone", true); putExtra("catalog", "plainPosters") }
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitFor("Drama")
        compose.onNode(hasTestTag("place.tabs")).performScrollToNode(hasText("Collections"))
        click("Collections", hasText("Collections"))
        click("Lighthouse Stories", hasContentDescription("Lighthouse Stories"))
        waitForTag("collection.grid")
        waitFor("Saltmarsh")
        capture("phone-collection")
        click("Close", hasTestTag("collection.close"))
        waitForTag("library.grid")
    }

    @Test fun tvCollectionRestoresTheOpenedPoster() {
        launch { putExtra("catalog", "plainPosters") }
        waitFor("The Evening Report")
        click("Movies", hasTestTag("tile.movies"))
        waitFor("Drama")
        compose.onNode(hasTestTag("place.tabs")).performScrollToNode(hasText("Collections"))
        click("Collections", hasText("Collections"))
        click("Lighthouse Stories", hasContentDescription("Lighthouse Stories", substring = true))
        waitForTag("collection.grid")
        val target = hasContentDescription("Saltmarsh") and hasAnyAncestor(hasTestTag("collection.grid"))
        click("Saltmarsh", target)
        waitForTag("title.play")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForNode("restored poster", target and isFocused(), 5_000, false)
    }

    @Test fun collectionLoadFailureOffersRetry() {
        launch { putExtra("catalog", "failedCollection") }
        waitFor("The Evening Report")
        click("Movies", hasTestTag("tile.movies"))
        waitFor("Drama")
        compose.onNode(hasTestTag("place.tabs")).performScrollToNode(hasText("Collections"))
        click("Collections", hasText("Collections"))
        click("Lighthouse Stories", hasContentDescription("Lighthouse Stories", substring = true))
        waitFor("Try again")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneKidsSearchPlaysARecording() {
        launch { putExtra("phone", true); putExtra("kids", "pin") }
        waitFor("The Evening Report")
        click("Search", hasTestTag("tile.search"))
        compose.onNode(hasTestTag("search.field")).performTextInput("tidewater")
        click("Tidewater Live", hasContentDescription("Tidewater Live"))
        waitForTag("player")
        waitFor("Tidewater Live")
    }

    private fun retryChannelPreferences(page: String, phone: Boolean) {
        launch { putExtra("catalog", "offlinePreferences"); putExtra("phone", phone) }
        waitFor("Try again")
        compose.onAllNodes(hasText("The Evening Report")).assertCountEquals(0)
        if (page == "Home") {
            Demo.playback.preferencesOffline = false
            click("Retry Home", hasTestTag("tile.live"))
        } else {
            longClick("Live TV", hasTestTag("tile.live"))
            click(page, hasText(page))
            waitForNode("Retry $page", hasText("Try again") and hasClickAction(), 5_000, false)
            compose.onAllNodes(hasText("The Evening Report")).assertCountEquals(0)
            Demo.playback.preferencesOffline = false
            click("Try again", hasText("Try again"))
        }
        waitFor(if (page == "Sports") "Harbor City Gulls" else "The Evening Report")
        check(Demo.playback.starts.isEmpty())
    }

    @Test fun retryChannelPreferencesHome() = retryChannelPreferences("Home", false)
    @Test fun retryChannelPreferencesTv() = retryChannelPreferences("Channels", false)
    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun retryChannelPreferencesPhone() = retryChannelPreferences("Channels", true)
    @Test fun retryChannelPreferencesGuide() = retryChannelPreferences("Guide", false)
    @Test fun retryChannelPreferencesSports() = retryChannelPreferences("Sports", false)

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun longLiveTitleMovesOnlyWhileHeldAndNextProgramWraps() {
        launch { putExtra("phone", true); putExtra("catalog", "longLive") }
        val title = "The Evening Report from Harbor City and the Islands"
        waitFor(title)
        click("Live TV", hasTestTag("tile.live"))
        waitFor("Late Headlines from the Harbor City Newsroom")
        val player = hasAnyAncestor(hasTestTag("phone.live.watch"))
        val label = compose.onNode(hasText(title) and player, useUnmergedTree = true)
        val next = compose.onNode(hasText("Late Headlines from", substring = true) and player, useUnmergedTree = true)
        val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        next.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(lines)) }
        check(lines.single().lineCount > 1 && !lines.single().hasVisualOverflow)
        capture("phone-watch-long")
        compose.mainClock.autoAdvance = false
        try {
            val target = compose.onNode(hasContentDescription(title) and player, useUnmergedTree = true)
            val start = label.fetchSemanticsNode().positionInRoot.x
            target.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(1_700)
            check(label.fetchSemanticsNode().positionInRoot.x < start)
            val held = label.fetchSemanticsNode().positionInRoot.x
            target.performTouchInput { advanceEventTime(1_700); up() }
            compose.mainClock.advanceTimeBy(160)
            val released = label.fetchSemanticsNode().positionInRoot.x
            check(released == start) { "start=$start held=$held released=$released" }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private val MainActivity.currentSession: io.github.reeltinee.app.Session
        get() = MainActivity::class.java.getDeclaredField("session").apply { isAccessible = true }
            .get(this) as io.github.reeltinee.app.Session

    @Test fun parkedPlayerCannotBypassTheFourHourProfileCheck() {
        launch { putExtra("profiles", "household") }
        waitFor("Who's watching?")
        click("Alex", hasText("Alex", substring = true))
        waitForHome()
        waitFor("The Evening Report") // before the tile has its channel, Play opens the guide
        playLiveTile()
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.isNotEmpty() }
        val activity = scenario!!
        activity.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        activity.onActivity {
            val session = it.currentSession
            session.chooseAskAfterIdle(true)
            check(session.checkIdle(System.currentTimeMillis() + io.github.reeltinee.app.IdleRule.IDLE_MS))
        }
        activity.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor("Who's watching?")
        compose.mainClock.advanceTimeBy(1_000)
        check(log.starts.size == 1)
    }

    @Test fun savedIsReachableWithOnlyRecordings() {
        launch { putExtra("catalog", "onlyDvr"); putExtra("kids", "pin") }
        waitFor("No channels or library yet")
        click("Saved", hasTestTag("tile.saved"))
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitFor("Tidewater Live")
    }

    @Test fun kidsCanResumeRecordingsWithoutALibrary() {
        launch { putExtra("catalog", "recordingsOnly"); putExtra("kids", "pin") }
        waitFor("The Evening Report")
        waitForTag("tile.suggestions")
        click("Continue watching", hasTestTag("tile.continue"))
        waitForTag("continue.grid")
        click("Tidewater Live", hasContentDescription("Tidewater Live", substring = true))
        waitForTag("player")
    }

    @Test fun savedOnlyWaitsForAnotherPageToBeRequested() {
        launch { putExtra("catalog", "sparse") }
        waitFor("The Evening Report")
        click("Movies", hasTestTag("tile.movies"))
        waitForPoster("Northbound")
        click("Filter", hasTestTag("library.filter"))
        click("Saved only", hasText("Saved only"))
        waitFor("Load more")
        waitForSettled()
        compose.onAllNodes(hasTestTag("library.grid")).assertCountEquals(0)
        click("Load more", hasText("Load more"))
        waitForPoster("The Long Light")
    }

    @Test fun failedDvrCheckLeavesPlaybackAndOffersRetry() {
        launch { putExtra("catalog", "failedDvr") }
        waitFor("The Evening Report")
        click("Saved", hasTestTag("tile.saved"))
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitForTag("favorites.recordings")
        waitFor("Try again")
        click("Recording", hasContentDescription("Tidewater Live", substring = true))
        waitForTag("player")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneKidsSeeSharedRecordingsWithoutAnEmptySavedMessage() {
        launch { putExtra("phone", true); putExtra("kids", "pin"); putExtra("catalog", "emptySaved") }
        waitFor("The Evening Report")
        click("Saved", hasTestTag("dock.saved"))
        waitForTag("favorites.grid")
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitFor("Tidewater Live")
        compose.onAllNodes(hasText("Nothing saved yet", substring = true)).assertCountEquals(0)
    }

    @Test fun savedShowsTheFinishedNoticeWithoutALibrary() {
        launch { putExtra("catalog", "recordingsOnly"); putExtra("kids", "pin") }
        waitFor("The Evening Report")
        click("Saved", hasTestTag("tile.saved"))
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitFor("Recording finished")
    }

    @Test fun recordingsInSuggestionsPlayWithoutALibrary() {
        launch { putExtra("catalog", "recordingsOnly"); putExtra("kids", "pin") }
        waitFor("The Evening Report")
        click("Suggestions", hasTestTag("tile.suggestions"))
        waitFor("Recording finished")
        click("Tidewater Live", hasContentDescription("Tidewater Live", substring = true))
        waitForTag("player")
    }

    @Test fun restingOnANewCategoryAfterSelectingTheCurrentOneKeepsFocus() {
        launch()
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        waitForTag("channels.channel.ch-harbor")
        click("All", hasTestTag("channels.category.all"))
        waitForNode("first channel", hasTestTag("channels.channel.ch-harbor") and isFocused(), 5_000, false)
        val sports = hasTestTag("channels.category.sports")
        compose.onNode(sports).requestFocus()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("channels.channel.ch-harbor")).fetchSemanticsNodes().isEmpty() }
        waitForNode("sports category", sports and isFocused(), 5_000, false)
    }

    private fun systemBack() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test fun lineupHidesCachedChannelsWhenPreferencesChange() {
        launch()
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        waitForTag("channels.channel.ch-harbor")
        Demo.playback.hidden = listOf("ch-harbor")
        scenario!!.onActivity {
            val session = it.currentSession
            kotlinx.coroutines.runBlocking { session.client.preferences() }
        }
        waitForTag("channels.channel.ch-northside")
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag("channels.channel.ch-harbor")).assertCountEquals(0)
    }

    @Test fun lineupUsesTheFullSavedListOverAnOldHomeSample() {
        launch { putExtra("catalog", "removedChannel") }
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.action.save")
        waitForNode("Save instead of Saved", hasText("Save") and hasAnyAncestor(hasTestTag("live.action.save")), 5_000)
    }

    private fun lateSwitcher(move: Boolean) {
        launch { putExtra("catalog", "lateChannel"); putExtra("guidePage", 12); putExtra("longRows", true) }
        waitFor("The Evening Report")
        val gate = java.util.concurrent.CountDownLatch(1)
        Demo.playback.guideGate = gate
        try {
            playLiveTile()
            waitForTag("live.label")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            waitForNode("first page", hasTestTag("switcher.channel.ch-northside") and isFocused(), 5_000, false)
            if (move) press(KeyEvent.KEYCODE_DPAD_DOWN)
        } finally {
            gate.countDown()
        }
        compose.waitUntil(5_000) { Demo.playback.finalGuidePage }
        val selected = if (move) "ch-cinema" else "ch-harbor"
        waitForNode("selected channel", hasTestTag("switcher.channel.$selected") and isFocused(), 5_000, false)
        compose.mainClock.advanceTimeBy(500)
        compose.onNode(hasTestTag("switcher.channel.$selected")).assertIsFocused()
    }

    @Test fun lineupFindsThePlayingRowOnALaterPage() = lateSwitcher(false)
    @Test fun lineupRespectsManualMovementWhileLoading() = lateSwitcher(true)

    private fun previousChannel(expected: String) {
        val log = Demo.playback
        val before = log.starts.size
        press(KeyEvent.KEYCODE_CHANNEL_DOWN)
        try {
            compose.waitUntil(8_000) {
                // A network page, then a recomposition to apply the new tune.
                compose.waitForIdle()
                log.starts.size > before
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("No start for $expected. Last page=${log.finalGuidePage}, starts=${log.starts}, screen=${onScreen()}", e)
        }
        check(log.starts.last().second == expected) { "Expected $expected, got ${log.starts}" }
    }

    @Test fun lineupFromGuideWrapsOnlyAtTheActualEnd() {
        launch { putExtra("longRows", true); putExtra("guidePage", 32) }
        waitForHome()
        openLiveGuide()
        waitForTag("guide-clock")
        click("First program", hasText("The Evening Report") and hasAnyAncestor(hasTestTag("guide.screen")))
        waitForTag("live.label")
        waitForPlayback(5_000) { Demo.playback.starts.isNotEmpty() }
        check(Demo.playback.starts.first().second == "ch-harbor")
        previousChannel("ch-valley~5")
    }

    @Test fun lineupFallsBackToTheGuideForAOneChannelCategory() {
        launch()
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        click("Sports category", hasTestTag("guide.category.sports"))
        waitForNode("only channel", hasText("Match of the Week") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.label")
        waitForPlayback(5_000) { Demo.playback.starts.isNotEmpty() }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForTag("mini.selected.ch-cinema")
        systemBack()
        check(Demo.playback.starts.single().second == "ch-northside")
        previousChannel("ch-harbor")
    }

    @Test fun lineupStaysInTheChosenCategoryAfterWrapping() {
        launch { putExtra("longRows", true); putExtra("guidePage", 20); putExtra("catalog", "deepNews") }
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        click("News", hasTestTag("channels.category.news"))
        waitForNode("first channel", hasTestTag("channels.channel.ch-harbor") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.label")
        waitForPlayback(5_000) { Demo.playback.starts.isNotEmpty() }
        previousChannel("ch-coast~15")
        previousChannel("ch-harbor~15")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun lineupKeepsItsCursorThroughTheSmallPlayer() {
        launch { putExtra("phone", true); putExtra("longRows", true); putExtra("guidePage", 20) }
        waitFor("The Evening Report")
        click("Live", hasTestTag("dock.live"))
        click("First channel", hasTestTag("phone.channel.ch-harbor"))
        waitForNode("Minimize enabled", hasTestTag("player.minimize") and androidx.compose.ui.test.isEnabled(), 5_000)
        click("Minimize", hasTestTag("player.minimize"))
        waitForTag("mini.player")
        click("Expand", hasTestTag("mini.player"))
        waitForTag("phone.live.watch")
        previousChannel("ch-valley~5")
    }

    @Test fun switcherReturnsFromActionsWhenThePlayingRowIsOffScreen() {
        launch { putExtra("longRows", true); putExtra("guidePage", 12) }
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("live.label")
        val log = Demo.playback
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("switcher.channel.ch-cinema")
        waitForNode("playing", hasTestTag("switcher.channel.ch-harbor") and isFocused(), 5_000, false)
        waitForPlayback(5_000) { log.starts.isNotEmpty() }
        check(log.starts.size == 1 && log.stops.isEmpty())
        repeat(18, KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("switcher")
        repeat(18, KeyEvent.KEYCODE_DPAD_UP)
        waitForNode("first", hasTestTag("switcher.channel.ch-harbor") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_UP)
        waitForNode("Guide", hasTestTag("live.action.guide") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("restored", hasTestTag("switcher.channel.ch-harbor") and isFocused(), 5_000, false)
    }

    @Test fun embeddedArchiveReplacesPreviewWithoutTuningUnderThePlayer() {
        launch()
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        waitForTag("channels.channel.ch-harbor")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitFor("Up next")
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.isNotEmpty() }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("player")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForNode("playing channel", hasTestTag("switcher.channel.ch-harbor") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("guide.screen")
        waitFor("You are watching this")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        waitFor("Earlier Today")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForPlayback(10_000) { log.starts.size >= 2 }
        check(log.stops == listOf(log.starts.first().first))
        if (compose.onAllNodes(hasTestTag("player.controls")).fetchSemanticsNodes().isNotEmpty()) systemBack()
        systemBack()
        waitForTag("channels.channel.ch-harbor")
        waitForPlayback(5_000) { log.stops.size >= 2 }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        check(log.starts.size == 2 && log.stops == log.starts.map { it.first })
    }

    @Test fun channelListChangesCategoryOnlyUntilSelect() {
        launch()
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("switcher.channel.ch-harbor")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        waitForTag("switcher.category.sports")
        systemBack()
        waitForNode("channel after Back", hasTestTag("switcher.channel.ch-harbor") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        click("Sports", hasTestTag("switcher.category.sports"))
        waitForNode("sports channel", hasTestTag("switcher.channel.ch-northside") and isFocused(), 5_000, false)
        compose.onAllNodes(hasTestTag("switcher.channel.ch-harbor")).assertCountEquals(0)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitForTag("live.label")
        waitForNode("unchanged channel", hasText("Harbor 4 News", substring = true) and hasAnyAncestor(hasTestTag("live.label")), 5_000)
        press(KeyEvent.KEYCODE_DPAD_UP)
        waitFor("Northside Sports")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitFor("Harbor 4 News")
    }

    @Test fun home() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        waitFor("8 movies")
        waitForHomeArt()
        capture("home")
    }

    /** TV Home with Movies focused: the sliding focus line sits on Movies and its posters fan up. */
    @Test fun homeFocusMovies() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        waitFor("8 movies")
        waitForNode("Live TV focused", hasTestTag("tile.live") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("Movies focused", hasTestTag("tile.movies") and isFocused(), 5_000, false)
        waitForHomeArt()
        capture("home-focus-movies")
    }

    /** Opening movement halfway: Movies growing out of its tile with Home darkened behind it. */
    @Test fun homeOpeningMid() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        waitFor("8 movies")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForHomeArt()
        waitForSettled()
        // Freeze the Compose clock so the 0.45 s critically damped spring stops right at ~50% growth.
        compose.mainClock.autoAdvance = false
        try {
            compose.onNode(hasTestTag("tile.movies")).performSemanticsAction(SemanticsActions.OnClick)
            // Anchor the clock to the stage's first composition. The first frame after the
            // click can still belong to Home when the host is busy dispatching image callbacks.
            val looper = shadowOf(android.os.Looper.getMainLooper())
            val stage = compose.onAllNodes(hasTestTag("place.stage"), useUnmergedTree = true)
            var remaining = 120
            while (stage.fetchSemanticsNodes().isEmpty()) {
                check(remaining-- > 0) { "Movies did not open. Screen: ${onScreen()}" }
                looper.idle()
                compose.mainClock.advanceTimeByFrame()
            }
            repeat(9) {
                compose.mainClock.advanceTimeByFrame()
                looper.idle()
            }
            captureScreenRoboImage("src/test/screenshots/home-opening-mid.png", OPTIONS)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** A phone's Home screen: all seven tiles on one screen. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneHome() {
        launch { putExtra("phone", true) }
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        capture("phone-home")
    }

    @Test @Config(qualifiers = "w375dp-h812dp-port-xhdpi")
    fun largestPhoneHome() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        val resume = compose.onNode(hasTestTag("tile.continue")).fetchSemanticsNode().boundsInRoot
        val suggestions = compose.onNode(hasTestTag("tile.suggestions")).fetchSemanticsNode().boundsInRoot
        check(suggestions.top >= resume.bottom && resume.width == suggestions.width)
        capture("phone-largest-home")
        compose.onNode(hasTestTag("tile.search")).performScrollTo()
        capture("phone-largest-home-bottom")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun sunsetHome() {
        launch { putExtra("phone", true); putExtra("sunset", true) }
        waitFor("The Evening Report")
        waitForHomeArt(phone = true)
        checkHomeAboveDock()
        capture("phone-sunset-home")
    }

    /** TV Movies opened from its tile (flat crimson wall + right side panel), and Back returning to Home. */
    @Test fun openMoviesFromTile() {
        launch()
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForTag("library.grid")
        waitForTag("place.sidePanel")
        waitFor("All")
        waitFor("Drama")
        waitFor("A lighthouse keeper's last winter")
        capture("home-open-movies")
        press(KeyEvent.KEYCODE_BACK)
        waitForTag("tile.movies")
    }

    /** In a short landscape window the text can be below the fold while the picture is visible. */
    @Test fun phoneLandscapePosterOpensFromItsPicture() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForTag("library.grid")
        waitFor("Saltmarsh")
        compose.onNode(hasContentDescription("Saltmarsh"), useUnmergedTree = true).performTouchInput { click() }
        waitForTag("title.play")
    }

    /** Phone Movies opened from its tile (flat crimson 3-across wall, underline tabs, close button, dock). */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneOpenMoviesWithDock() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForTag("library.grid")
        waitFor("All")
        waitFor("Drama")
        waitFor("The Long Light")
        waitForTag("phone.dock")
        waitForTag("place.close")
        capture("phone-open-movies")
    }

    /** TV Shows place: flat teal wall + right side panel. */
    @Test fun tvShowsPlace() {
        launch()
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForTag("library.grid")
        waitForTag("place.sidePanel")
        waitFor("All")
        waitFor("A harbor town's long summer")
        capture("tv-shows")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun largePhonePosterLabels() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.8f)
        launch { putExtra("phone", true); putExtra("catalog", "plainPosters") }
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForTag("library.grid")
        waitFor("Harbor Lights")
        waitFor("Marigold Lane")
        capture("phone-large-labels")
        for ((tag, name) in mapOf("home" to "Home", "live" to "Live TV", "movies" to "Movies",
            "shows" to "Shows", "saved" to "Saved", "search" to "Search")) {
            val tab = compose.onNode(hasTestTag("dock.$tag") and hasContentDescription(name))
            check(tab.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text) == null)
        }
        // The picture fallback and the printed label mustn't create a second accessible title.
        val card = hasContentDescription("Harbor Lights") and hasAnyAncestor(hasTestTag("library.grid"))
        compose.onAllNodes(card).assertCountEquals(1)
        check(!compose.onNode(card).fetchSemanticsNode().config.contains(SemanticsProperties.HideFromAccessibility))
        val label = hasText("Harbor Lights") and hasAnyAncestor(hasTestTag("library.grid"))
        compose.onAllNodes(label).assertCountEquals(1)
        val printed = compose.onNode(label, useUnmergedTree = true)
        check(printed.fetchSemanticsNode().config.contains(SemanticsProperties.HideFromAccessibility))
        fun x() = printed.fetchSemanticsNode().positionInRoot.x
        val start = x()
        compose.mainClock.autoAdvance = false
        try {
            compose.mainClock.advanceTimeBy(3_000)
            check(x() == start) { "A resting card moved" }
            printed.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(800)
            check(x() == start)
            compose.mainClock.advanceTimeBy(650)
            check(x() < start) { "Held title stayed at $start" }
            printed.performTouchInput { advanceEventTime(1_450); up() }
            compose.mainClock.advanceTimeBy(64)
            check(x() == start) { "Released title kept moving" }
            compose.onAllNodes(hasTestTag("title.screen")).assertCountEquals(0)
            printed.assertIsDisplayed()
            val other = compose.onNode(hasContentDescription("Marigold Lane") and hasAnyAncestor(hasTestTag("library.grid")))
            val otherLabel = compose.onNode(hasText("Marigold Lane") and hasAnyAncestor(hasTestTag("library.grid")), useUnmergedTree = true)
            val otherStart = otherLabel.fetchSemanticsNode().positionInRoot.x
            scenario!!.onActivity { it.window.decorView.requestFocusFromTouch() }
            compose.mainClock.advanceTimeBy(64)
            other.requestFocus()
            compose.mainClock.advanceTimeBy(1_500)
            other.assertIsFocused()
            check(otherLabel.fetchSemanticsNode().positionInRoot.x < otherStart) { "Keyboard focus did not reveal the end" }
            printed.assertIsDisplayed()
            compose.onNode(card).performMouseInput { enter(center) }
            compose.mainClock.advanceTimeBy(1_500)
            check(x() < start) { "Hover did not reveal the end" }
            check(otherLabel.fetchSemanticsNode().positionInRoot.x == otherStart) { "Two titles moved at once" }
            compose.onNode(hasTestTag("library.filter")).performMouseInput { moveTo(center) }
            compose.mainClock.advanceTimeBy(64)
            check(x() == start) { "Hover left the card without resetting the title" }
            compose.mainClock.advanceTimeBy(1_500)
            other.assertIsFocused()
            check(otherLabel.fetchSemanticsNode().positionInRoot.x < otherStart) { "Marigold did not resume after hover" }
            check(x() == start)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        printed.performTouchInput { click() }
        waitForTag("title.play")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun mouseHoldOpensTheMovieOnRelease() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForPoster("Saltmarsh")
        val card = compose.onNode(hasContentDescription("Saltmarsh") and hasAnyAncestor(hasTestTag("library.grid")))
        card.performMouseInput { moveTo(center); this.press() }
        compose.mainClock.advanceTimeBy(800)
        compose.onAllNodes(hasTestTag("title.screen")).assertCountEquals(0)
        card.performMouseInput { advanceEventTime(800); release() }
        waitForTag("title.play")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun mouseHoldOnContinuePlaysOnReleaseWithoutOpeningTheTouchMenu() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Continue watching", hasTestTag("tile.continue"))
        waitFor("The Long Light")
        val card = compose.onNode(hasContentDescription("The Long Light", substring = true) and hasAnyAncestor(hasTestTag("continue.grid")))
        card.performMouseInput { moveTo(center); this.press() }
        compose.mainClock.advanceTimeBy(800)
        compose.onAllNodes(hasText("Mark watched")).assertCountEquals(0)
        compose.onAllNodes(hasTestTag("player")).assertCountEquals(0)
        card.performMouseInput { advanceEventTime(800); release() }
        waitForTag("player")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun hebrewTitleStartsAtTheRightInAnEnglishWall() {
        launch { putExtra("phone", true); putExtra("catalog", "rtlTitles") }
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        val title = "האורות של הנמל בלילה ארוך"
        waitFor(title)
        val grid = hasAnyAncestor(hasTestTag("library.grid"))
        val card = compose.onNode(hasContentDescription(title) and grid)
        val label = compose.onNode(hasText(title) and grid, useUnmergedTree = true)
        capture("phone-rtl-title")
        val first = label.fetchSemanticsNode()
        val start = first.positionInRoot.x
        val edge = card.fetchSemanticsNode().boundsInRoot
        check(start < edge.left && start + first.size.width == edge.right) {
            "Expected right-aligned overflow, got x=$start width=${first.size.width} within $edge"
        }
        compose.mainClock.autoAdvance = false
        try {
            card.performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(800)
            check(label.fetchSemanticsNode().positionInRoot.x == start)
            compose.mainClock.advanceTimeBy(700)
            check(label.fetchSemanticsNode().positionInRoot.x - start in 20f..34f)
            // At xhdpi the phone travels 60 pixels per second.
            val duration = ((edge.left - start) / 60f * 1_000).toLong()
            compose.mainClock.advanceTimeBy(duration)
            check(label.fetchSemanticsNode().positionInRoot.x == edge.left) { "Hidden end did not reach the left edge" }
            card.performTouchInput { advanceEventTime(1_500 + duration); up() }
            compose.mainClock.advanceTimeBy(64)
            check(label.fetchSemanticsNode().positionInRoot.x == start)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    fun titlesWrapWithoutMotion() {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        val setting = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
        val original = android.provider.Settings.Global.getFloat(resolver, setting, 1f)
        try {
            android.provider.Settings.Global.putFloat(resolver, setting, 0f)
            org.robolectric.RuntimeEnvironment.setFontScale(1.8f)
            launch { putExtra("phone", true); putExtra("catalog", "plainPosters") }
            waitForHome()
            click("Shows", hasTestTag("tile.shows"))
            waitForTag("library.grid")
            waitFor("Harbor Lights")
            capture("phone-labels-no-motion")
            val label = hasText("Harbor Lights") and hasAnyAncestor(hasTestTag("library.grid"))
            val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNode(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(lines)) }
            check(lines.single().lineCount > 1 && !lines.single().hasVisualOverflow)
        } finally {
            android.provider.Settings.Global.putFloat(resolver, setting, original)
        }
    }

    /** Phone Shows place: flat teal 3-across wall with underline tabs and dock. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneShowsPlace() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForTag("library.grid")
        waitFor("All")
        waitFor("Drama")
        waitFor("Harbor Lights")
        capture("phone-shows")
    }

    /** TV Continue watching place: flat plum 3-across wide cards + right side panel. */
    @Test fun tvContinuePlace() {
        launch()
        waitForHome()
        click("Continue watching", hasTestTag("tile.continue"))
        waitForTag("continue.grid")
        waitForTag("place.sidePanel")
        waitFor("A lighthouse keeper's last winter")
        val grid = hasAnyAncestor(hasTestTag("continue.grid"))
        compose.onNode(hasContentDescription("The Long Light", substring = true) and grid).assertIsDisplayed()
        compose.onNode(hasText("The Long Light") and grid, useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("1 h 15 min left") and grid, useUnmergedTree = true).assertIsDisplayed()
        capture("tv-continue")
    }

    @Test fun tvContinueScrollsTheFocusedPictureAndBothLinesIntoView() {
        launch { putExtra("longRows", true) }
        waitForHome()
        click("Continue watching", hasTestTag("tile.continue"))
        val grid = hasAnyAncestor(hasTestTag("continue.grid"))
        waitForNode("first movie", grid and isFocused() and hasContentDescription("The Long Light", substring = true), 5_000, false)
        // With the long catalog, the next episodes begin in row six, well below the fold.
        repeat(5, KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("next episode", grid and isFocused() and hasContentDescription("Harbor Lights", substring = true), 5_000, false)
        waitForSettled()
        val picture = compose.onNode(grid and isFocused()).fetchSemanticsNode().boundsInRoot
        val viewport = compose.onNode(hasTestTag("continue.grid")).fetchSemanticsNode().boundsInRoot
        var above = picture.bottom
        for (text in listOf("Harbor Lights", "Next: S1 · E2 · High Tide")) {
            val label = compose.onAllNodes(grid and hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.positionInRoot.x == picture.left && it.positionInRoot.y >= above }
                .minBy { it.positionInRoot.y }
            val bottom = label.positionInRoot.y + label.size.height
            check(bottom <= viewport.bottom && label.boundsInRoot.height == label.size.height.toFloat()) {
                "Focused card clipped $text at $bottom in $viewport"
            }
            above = bottom
        }
    }

    /** Phone Continue watching place: flat plum single-column wide cards. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneContinuePlace() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Continue watching", hasTestTag("tile.continue"))
        waitForTag("continue.grid")
        waitFor("The Long Light")
        capture("phone-continue")
        val card = hasContentDescription("The Long Light", substring = true) and hasAnyAncestor(hasTestTag("continue.grid"))
        compose.onNode(card).performTouchInput { longClick() }
        waitFor("Mark watched")
        compose.onNode(hasText("The Long Light") and hasAnyAncestor(androidx.compose.ui.test.isDialog())).assertIsDisplayed()
    }

    /** TV Suggestions place: flat royal blue 4-across tall posters with why captions + side panel. */
    @Test fun tvSuggestionsPlace() {
        launch()
        waitForHome()
        click("Suggestions", hasTestTag("tile.suggestions"))
        waitForTag("suggestions.list")
        waitForTag("place.sidePanel")
        waitFor("New movie")
        waitFor("A night-shift radio operator")
        capture("tv-suggestions")
    }

    /** Phone Suggestions place: flat royal blue 2-across tall posters with why captions. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneSuggestionsPlace() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Suggestions", hasTestTag("tile.suggestions"))
        waitForTag("suggestions.list")
        waitFor("New movie")
        waitFor("The Ninth Signal")
        capture("phone-suggestions")
    }

    private fun kidsRecording(phone: Boolean) {
        launch { putExtra("kids", "pin"); putExtra("phone", phone) }
        waitFor("The Evening Report")
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("favorites.grid")
        val recording = hasContentDescription("Tidewater Live", substring = true)
        if (phone) {
            click("Recordings", hasTestTag("place.tab.recordings"))
            waitFor("Tidewater Live")
        } else {
            click("Recordings", hasTestTag("place.tab.recordings"))
            waitForTag("favorites.recordings")
        }
        compose.onAllNodes(recording and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).assertCountEquals(0)
        if (phone) {
            compose.onNode(recording).performTouchInput { down(center); advanceEventTime(600); up() }
            compose.onNode(recording).assertIsDisplayed()
            compose.onAllNodes(hasTestTag("player")).assertCountEquals(0)
        }
        click("Finished recording", recording)
        waitForTag("player")
        waitFor("Tidewater Live")
    }

    private fun checkViewerRecordings() {
        waitFor("Tidewater Live")
        waitFor("The Coastline Hour")
        for (label in listOf("Recording rules", "Delete recording", "Stop recording", "Cancel recording", "Stop and delete")) {
            compose.onAllNodes(hasText(label)).assertCountEquals(0)
        }
    }

    @Test fun recordingsDpadFromLiveTv() {
        launch()
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Recordings", hasText("Recordings"))
        waitFor("Tidewater Live")
        waitFor("Recording rules")
        waitForNode("Recordings tab", hasText("Recordings") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("Recording rules", hasText("Recording rules") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("first recording", hasContentDescription("Tidewater Live") and isFocused(), 5_000, false)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("player")
        waitFor("Tidewater Live")
    }

    @Test fun kidsOpenRecordingsFromLiveTile() {
        launch { putExtra("kids", "pin") }
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Recordings", hasText("Recordings"))
        checkViewerRecordings()
    }

    @Test fun disabledDvrHidesRecordingsInLiveAndSaved() {
        launch { putExtra("catalog", "noDvr") }
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        waitFor("Channels")
        compose.onAllNodes(hasText("Recordings")).assertCountEquals(0)
        click("Channels", hasText("Channels"))
        waitForTag("channels.channel.ch-harbor")
        compose.onAllNodes(hasTestTag("live.tab.Recordings")).assertCountEquals(0)
        systemBack()
        waitForSettled()
        playLiveTile()
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.action.leave")
        waitForTag("live.action.controls")
        compose.onAllNodes(hasTestTag("live.action.recordings")).assertCountEquals(0)
        click("Leave", hasTestTag("live.action.leave"))
        waitForNode("Live TV focused", hasTestTag("tile.live") and isFocused(), 5_000, false)
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("place.tab.titles")
        compose.onAllNodes(hasTestTag("place.tab.recordings")).assertCountEquals(0)
    }

    @Test fun viewerOpensRecordingsFromChannelList() {
        launch { putExtra("catalog", "viewer") }
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        click("Recordings", hasTestTag("live.action.recordings"))
        checkViewerRecordings()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneViewerOpensRecordingsWhileWatching() {
        launch { putExtra("phone", true); putExtra("catalog", "viewer") }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.channels")
        click("Recordings", hasTestTag("place.tab.recordings"))
        checkViewerRecordings()
        val recording = compose.onNode(hasContentDescription("Tidewater Live"))
        recording.performTouchInput { down(center); advanceEventTime(550); up() }
        compose.waitForIdle()
        recording.assertIsDisplayed()
        compose.onAllNodes(hasTestTag("player")).assertCountEquals(0)
        recording.performTouchInput { click() }
        waitForTag("player")
    }

    @Test fun kidsCanPlayFinishedRecordingsWithoutDvrControls() = kidsRecording(false)

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneKidsCanPlayFinishedRecordingsWithoutDvrControls() = kidsRecording(true)

    @Test fun tvSavedFilterFocusesTheCurrentChoice() {
        launch()
        waitForHome()
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("favorites.grid")
        val dialog = hasAnyAncestor(androidx.compose.ui.test.isDialog())
        click("Filter", hasTestTag("saved.filter"))
        waitForNode("All selected", dialog and hasText("All") and isFocused(), 5_000, false)
        click("Shows", dialog and hasText("Shows"))
        waitForNode("Show focused", hasContentDescription("Harbor Lights") and isFocused(), 5_000, false)
        click("Filter", hasTestTag("saved.filter"))
        waitForNode("Shows selected", dialog and hasText("Shows") and isFocused(), 5_000, false)
    }

    /** TV Saved place: flat amber Movies and shows / Channels / Recordings tabs + side panel. */
    @Test fun tvSavedPlace() {
        launch()
        waitForHome()
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("favorites.grid")
        waitForTag("place.sidePanel")
        waitFor("Movies and shows")
        waitFor("Channels")
        waitFor("Recordings")
        waitFor("One last summer at the drive-in")
        capture("tv-saved")
        click("Channels", hasTestTag("place.tab.channels"))
        waitForTag("favorites.channels")
        val channel = hasText("4 Harbor 4 News") and hasAnyAncestor(hasTestTag("favorites.channels"))
        compose.onNode(channel, useUnmergedTree = true).assertIsDisplayed()
        capture("tv-saved-channels")
        click("Recordings", hasTestTag("place.tab.recordings"))
        waitForTag("favorites.recordings")
        val grid = hasAnyAncestor(hasTestTag("favorites.recordings"))
        compose.onNode(hasContentDescription("Tidewater Live", substring = true) and grid).assertIsDisplayed()
        compose.onNode(hasText("Tidewater Live") and grid, useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Harbor 4 News · Saturday night") and grid, useUnmergedTree = true).assertIsDisplayed()
        waitForNode("recording in panel", hasText("Tidewater Live") and hasAnyAncestor(hasTestTag("place.sidePanel")), 5_000)
        capture("tv-saved-recordings")
    }

    /** Saved has separate tabs and keeps the title filter across tab changes. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneSavedPlace() {
        launch { putExtra("phone", true); putExtra("catalog", "manySaved") }
        waitForHome()
        click("Saved", hasTestTag("tile.saved"))
        waitForTag("favorites.grid")
        waitFor("The Night Shift Diner")
        capture("phone-saved")
        val held = compose.onNode(hasContentDescription("The Ninth Signal") and hasAnyAncestor(hasTestTag("favorites.grid")))
        val before = held.fetchSemanticsNode().boundsInRoot.top
        held.performTouchInput {
            down(center)
            advanceEventTime(600)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -80f))
            moveBy(androidx.compose.ui.geometry.Offset(0f, -80f))
            advanceEventTime(300)
            up()
        }
        check(held.fetchSemanticsNode().boundsInRoot.top < before) { "A hold blocked the scroll" }
        click("Shows", hasTestTag("place.tab.series"))
        compose.onAllNodes(hasContentDescription("The Ninth Signal") and hasAnyAncestor(hasTestTag("favorites.grid"))).assertCountEquals(0)
        click("Channels", hasTestTag("place.tab.channels"))
        waitFor("Harbor 4 News")
        capture("phone-saved-channels")
    }

    @Test fun tvPosterGrowsFromThePictureIntoTheTitle() {
        launch()
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForTag("library.grid")
        val posterCard = hasContentDescription("Saltmarsh") and hasAnyAncestor(hasTestTag("library.grid"))
        waitForNode("Saltmarsh poster", posterCard, 5_000, false)
        waitForSettled()
        val card = compose.onNode(posterCard)
        check(card.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).isNullOrEmpty())
        val origin = card.fetchSemanticsNode().boundsInRoot
        val poster = compose.onAllNodes(hasTestTag("title.poster"), useUnmergedTree = true)
        compose.mainClock.autoAdvance = false
        try {
            card.performSemanticsAction(SemanticsActions.OnClick)
            val looper = shadowOf(android.os.Looper.getMainLooper())
            var remaining = 120
            while (poster.fetchSemanticsNodes().isEmpty()) {
                check(remaining-- > 0) { "Title did not open" }
                looper.idle()
                compose.mainClock.advanceTimeByFrame()
            }
            val first = poster.fetchSemanticsNodes().single().boundsInRoot
            check(kotlin.math.abs(first.width - origin.width) < 2f && kotlin.math.abs(first.left - origin.left) < 2f) {
                "Poster started at $first instead of $origin"
            }
            compose.mainClock.advanceTimeBy(120)
            val middle = poster.fetchSemanticsNodes().single().boundsInRoot
            compose.mainClock.advanceTimeBy(1_000)
            val end = poster.fetchSemanticsNodes().single().boundsInRoot
            check(first.width < middle.width && middle.width < end.width && end.left == 0f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** TV movie title page: full-height poster left, artwork-tinted ground, Play/Save/More, More like this. */
    @Test fun tvTitleMovie() {
        launch()
        waitForHome()
        click("Movies", hasTestTag("tile.movies"))
        waitForTag("library.grid")
        waitForPoster("The Long Light")
        click("The Long Light", hasContentDescription("The Long Light", substring = true))
        waitForTag("title.screen")
        waitForTag("title.play")
        waitFor("Resume from 32:06")
        waitFor("More like this")
        capture("tv-title-movie")
    }

    @Test fun tvFutureMovieFocusesSaveEvenWhenTheSourceSendsResume() {
        launch { putExtra("catalog", "future") }
        waitFor("The Evening Report")
        click("Movies", hasTestTag("tile.movies"))
        waitForPoster("The Long Light")
        click("The Long Light", hasContentDescription("The Long Light"))
        waitFor("Coming Dec 24, 2099")
        waitForNode("Save focused", hasTestTag("title.save") and isFocused(), 5_000, false)
        compose.onAllNodes(hasTestTag("title.play")).assertCountEquals(0)
        compose.onAllNodes(hasTestTag("title.more")).assertCountEquals(0)
    }

    @Test fun episodeRetryReloadsTheFailedSeason() {
        launch { putExtra("catalog", "retryEpisodes") }
        waitFor("The Evening Report")
        click("Shows", hasTestTag("tile.shows"))
        waitForPoster("Harbor Lights")
        click("Harbor Lights", hasContentDescription("Harbor Lights"))
        waitFor("Couldn't load episodes.")
        click("Try again", hasText("Try again"))
        waitFor("S1 E2 · High Tide")
    }

    @Test fun tvReturnsToTheEpisodeAfterPlayback() {
        launch()
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForPoster("Harbor Lights")
        click("Harbor Lights", hasContentDescription("Harbor Lights", substring = true))
        waitFor("Season 2")
        click("Season 2", hasText("Season 2"))
        waitFor("S2 E2 · High Tide")
        val target = hasContentDescription("S2 E2 · High Tide", substring = true)
        click("Episode", target)
        waitForTag("player")
        // Back hides the transport controls, then leaves playback.
        repeat(2) {
            if (compose.onAllNodes(hasTestTag("player"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
                scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
            }
        }
        waitFor("S2 E2 · High Tide")
        waitForNode("restored episode", target and isFocused(), 5_000, false)
    }

    @Test fun restartResumedShowPlaysTheOfferedEpisode() {
        launch()
        waitFor("The Evening Report")
        click("Shows", hasTestTag("tile.shows"))
        waitForPoster("Harbor Lights")
        click("Harbor Lights", hasContentDescription("Harbor Lights"))
        waitForTag("title.more")
        click("More", hasTestTag("title.more"))
        Demo.lastTitleStart = null
        click("Play from the start", hasText("Play from the start"))
        waitForTag("player")
        compose.waitUntil(5_000) { Demo.lastTitleStart != null }
        check(Demo.lastTitleStart == ("s-harbour-s1-e2" to 0L)) { "Started ${Demo.lastTitleStart}" }
    }

    @Test fun tvTitleShow() {
        launch()
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForTag("library.grid")
        waitForPoster("Harbor Lights")
        click("Harbor Lights", hasContentDescription("Harbor Lights", substring = true))
        waitForTag("title.screen")
        waitForTag("title.play")
        waitFor("Resume from 18:00 · S1 · E2")
        waitFor("Episodes")
        waitFor("High Tide")
        capture("tv-title-show")
        // Seasons, episodes, then More like this, before Cast.
        repeat(2, KeyEvent.KEYCODE_DPAD_DOWN)
        // Freeze before moving focus so the screenshot lands inside the initial pause.
        compose.mainClock.autoAdvance = false
        try {
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            compose.mainClock.advanceTimeBy(700)
            compose.onNode(hasContentDescription("Marigold Lane")).assertIsFocused()
            val label = hasText("Marigold Lane") and hasAnyAncestor(hasTestTag("title.screen"))
            val first = compose.onNode(label, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
            check(first.positionInRoot.x == first.boundsInRoot.left) { "Capture must show the start of the title" }
            captureScreenRoboImage("src/test/screenshots/tv-show-similar.png", OPTIONS)
            val next = hasText("The Night Shift Diner") and hasAnyAncestor(hasTestTag("title.screen"))
            fun x() = compose.onNode(next, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x
            val start = x()
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            compose.mainClock.advanceTimeBy(800)
            check(x() == start)
            compose.mainClock.advanceTimeBy(700)
            check(start - x() in 42f..65f) { "Expected roughly half a second at 60 dp/s, moved ${start - x()} px" }
            compose.mainClock.advanceTimeBy(1_800)
            check(x() == start) { "The next pass did not pause at the start" }
            compose.mainClock.advanceTimeBy(1_100)
            check(x() < start) { "The focused title did not repeat" }
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            compose.mainClock.advanceTimeBy(64)
            check(x() == start) { "Title did not reset on blur" }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneTitleEpisodes() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Shows", hasTestTag("tile.shows"))
        waitForTag("library.grid")
        click("Harbor Lights", hasContentDescription("Harbor Lights"))
        waitForTag("title.screen")
        waitFor("Episodes")
        compose.onNode(hasText("Episodes")).performScrollTo()
        waitFor("S1 E2 · High Tide")
        waitFor("Episode 2,")
        compose.onNode(hasTestTag("title.sheet.list")).performScrollToIndex(2)
        capture("phone-episodes")
    }

    /** Phone title sheet: overhanging poster over darkened Suggestions page, artwork-tinted ground, Play/Save, More like this. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneTitleMovie() {
        launch { putExtra("phone", true) }
        waitForHome()
        click("Suggestions", hasTestTag("tile.suggestions"))
        waitForTag("suggestions.list")
        waitFor("The Ninth Signal")
        click("The Ninth Signal", hasContentDescription("The Ninth Signal", substring = true))
        waitForTag("title.screen")
        waitForTag("title.play")
        waitFor("A night-shift radio operator")
        waitFor("More like this")
        capture("phone-title-movie")
        compose.onNode(hasTestTag("title.sheet.list")).performScrollToIndex(1)
        waitFor("Saltmarsh")
        capture("phone-similar")
        click("Home", hasTestTag("dock.home"))
        waitForTag("tile.movies")
        compose.onAllNodes(hasTestTag("title.screen")).assertCountEquals(0)
    }

    /** Settings on a TV: shows the three theme choices and font attribution. */
    @Test fun settings() {
        launch()
        waitForHome()
        click("Settings", hasContentDescription("Settings", substring = true))
        waitForTag("settings.list")
        // Put the Appearance header at the top so Color Tiles, Mid-Century Modern and Sunset Matinee sit together.
        compose.onNode(hasTestTag("settings.list")).performScrollToIndex(2)
        waitFor("Color Tiles")
        waitFor("Mid-Century Modern")
        waitFor("Sunset Matinee")
        capture("settings")
    }

    /** Live TV's guide with the long lineup, at its top, middle and bottom, with the short or long category list. */
    private fun guide(longCategories: Boolean) {
        val name = if (longCategories) "long-categories" else "short-categories"
        launch {
            putExtra("longRows", true)
            putExtra("longCategories", longCategories)
        }
        waitForHome()
        openLiveGuide()
        waitFor("All channels")
        waitForTag("guide-clock")
        waitFor("Hold OK to record")
        capture("guide-top-$name")
        repeat(18, KeyEvent.KEYCODE_DPAD_DOWN)
        // The channel with the long name: the header has its number and name in one line, and the hint beside it.
        waitFor("212  Cinema Classics and Community")
        val hint = compose.onNode(hasTestTag("guide-hint") and hasText("Hold OK to record", substring = true), useUnmergedTree = true)
        hint.assertIsDisplayed()
        compose.onNode(hasTestTag("guide.times")).assertIsDisplayed()
        capture("guide-middle-$name")
        repeat(25, KeyEvent.KEYCODE_DPAD_DOWN)
        capture("guide-bottom-$name")
    }

    @Test fun guideShortCategories() = guide(longCategories = false)

    @Test fun guideLongCategories() = guide(longCategories = true)

    /** The player's controls over the picture, as a film opens from Google TV's Continue watching row. */
    @Test fun playerControls() {
        launch {
            action = Intent.ACTION_VIEW
            data = Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("The Long Light")
        waitForTag("player")
        waitForTag("player.controls")
        capture("player-controls")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneSeekBarOffersTheSameActionToTalkBackAsToTouch() {
        launch {
            putExtra("phone", true)
            action = Intent.ACTION_VIEW
            data = Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        val seek = hasContentDescription("Seek bar") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        waitForNode("adjustable seek bar", seek, 10_000)
        val bar = compose.onNode(seek, useUnmergedTree = true)
        check(bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].range == 0f..1f)
        bar.performSemanticsAction(SemanticsActions.SetProgress) { change -> check(change(0.5f)) }
    }

    /** TV watching live TV: full screen picture with the ink label at the bottom left. */
    @Test fun tvWatchLive() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("player")
        waitForTag("live.label")
        waitFor("The Evening Report")
        capture("tv-watch")
    }

    /** TV live TV channel list: picture moved to the right, channels at left, Guide/Save/Leave live TV on top. */
    @Test fun tvWatchChannelList() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("player")
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("switcher")
        waitForTag("live.action.guide")
        waitForTag("live.action.leave")
        capture("tv-watch-list")
    }

    /** TV live TV guide: small live picture top left, program details beside it, green on-now cells on ink. */
    @Test fun tvWatchGuide() {
        launch()
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        playLiveTile()
        waitForTag("player")
        waitForTag("live.label")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitForTag("live.action.guide")
        click("Guide", hasTestTag("live.action.guide"))
        waitForTag("guide.screen")
        waitForTag("guide-clock")
        waitFor("You are watching this")
        capture("tv-guide")
    }

    @Test @Config(qualifiers = "w400dp-h400dp-port-xhdpi")
    fun shortWindowLeavesRoomForChannelsAndBackExitsOnlyFullscreen() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.channel.ch-northside")
        compose.onNode(hasTestTag("phone.channel.ch-northside")).assertIsDisplayed()
        capture("phone-watch-short")
        click("Full screen", hasTestTag("player.fullscreen"))
        waitForTag("player")
        systemBack()
        waitForTag("phone.live.watch")
        compose.onNode(hasTestTag("phone.channel.ch-northside")).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneStartupWaitsForASourceAndSwitchingPeopleReleasesIt() {
        launch { putExtra("phone", true); putExtra("kids", "pin") }
        waitFor("The Evening Report")
        val log = Demo.playback
        val gate = java.util.concurrent.CountDownLatch(1)
        log.lookupGate = gate
        try {
            click("Live TV", hasTestTag("tile.live"))
            waitForNode("Minimize disabled", hasTestTag("player.minimize") and androidx.compose.ui.test.isNotEnabled(), 5_000)
            check(log.starts.isEmpty())
        } finally {
            gate.countDown()
        }
        waitForNode("Minimize enabled", hasTestTag("player.minimize") and androidx.compose.ui.test.isEnabled(), 5_000)
        waitForPlayback(5_000) { log.starts.isNotEmpty() }
        check(log.starts.size == 1)
        click("Minimize", hasTestTag("player.minimize"))
        waitForTag("mini.player")
        tapPerson()
        waitFor("Switch person")
        tap("Morgan")
        waitFor("Morgan's PIN")
        for (digit in "1234") {
            val key = hasTestTag("pin.$digit")
            waitForNode("PIN digit", key, 5_000)
            compose.onNode(key, useUnmergedTree = true).performTouchInput { click() }
            compose.waitForIdle()
        }
        waitForNode("Morgan", hasContentDescription("Morgan watching", substring = true), 10_000)
        check(log.starts.size == 1 && log.stops == log.starts.map { it.first })
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneGameReplacesTheChannelAndMinimizesWithoutRestartingIt() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        val log = Demo.playback
        waitForPlayback(5_000) { log.starts.isNotEmpty() }
        click("Sports", hasTestTag("place.tab.sports"))
        waitFor("Live now")
        waitFor("Ridgeback Foxes")
        compose.onAllNodes(hasText("Ridgeback Foxes"), useUnmergedTree = true).onFirst().performScrollTo()
        tap("Ridgeback Foxes")
        waitFor("Watch on your channels")
        tap("Northside Sports")
        waitForNorthsideSwitch(log, 15_000)
        click("Minimize", hasTestTag("player.minimize"))
        waitForTag("mini.player")
        click("Expand", hasTestTag("mini.player"))
        waitForTag("phone.live.watch")
        click("Leave", hasTestTag("live.action.leave"))
        waitForHome()
        waitForPlayback(5_000) { log.stops.size >= 2 }
        compose.mainClock.advanceTimeBy(3_000)
        check(log.starts.size == 2 && log.stops == log.starts.map { it.first })
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneMiniPlayerHasItsOwnIdlePromptAndReleasesTheTunerOnStop() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForNode("Minimize available", hasTestTag("player.minimize") and androidx.compose.ui.test.isEnabled(), 5_000)
        click("Minimize", hasTestTag("player.minimize"))
        waitForTag("mini.player")
        waitForSettled()
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofHours(4))
        compose.mainClock.advanceTimeBy(500)
        waitFor("Are you still watching?")
        click("Stop", hasText("Stop"))
        waitForPlayback(5_000) { Demo.playback.stops.size == 1 }
        check(Demo.playback.starts.map { it.first } == Demo.playback.stops)
    }

    private fun liveControls(width: Int) {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.channels")
        waitFor("Northside Sports")
        capture("phone-watch-$width")
        val player = compose.onNode(hasTestTag("phone.live.watch")).fetchSemanticsNode().boundsInRoot
        fun checkRow(vararg tags: String) {
            val boxes = tags.map { compose.onNode(hasTestTag(it)).fetchSemanticsNode().boundsInRoot }
            check(boxes.first().left > player.left && boxes.last().right < player.right)
            check(boxes.zipWithNext().all { (a, b) -> a.top == b.top && a.right < b.left })
        }
        checkRow("live.action.save", "live.action.leave")
        checkRow("place.tab.channels", "place.tab.guide", "place.tab.sports", "place.tab.recordings")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-xhdpi") fun narrowLiveControls() = liveControls(360)
    @Test @Config(qualifiers = "w440dp-h956dp-port-xhdpi") fun wideLiveControls() = liveControls(440)

    /** Phone watching live TV: video top, program details, Save/Leave live TV, Channels now-and-next list below. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneWatchLive() {
        launch { putExtra("phone", true) }
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.live.watch")
        waitForTag("phone.channels")
        waitFor("Leave live TV")
        waitFor("Northside Sports")
        compose.onNode(hasTestTag("phone.live.watch")).assertIsFocused()
        capture("phone-watch")
    }

    /** Phone live TV guide tab: video top, Save/Leave live TV, time grid with on-now cells and red now line. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneWatchGuide() {
        launch { putExtra("phone", true) }
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.live.watch")
        click("Guide", hasTestTag("place.tab.guide"))
        waitForTag("guide.screen")
        waitForTag("guide.nowNext")
        waitFor("Next · 7:50")
        capture("phone-guide-now-next")
        click("Guide grid", hasTestTag("guide.toggleGrid"))
        waitFor("Match of the Week")
        capture("phone-guide")
        click("Now and next", hasTestTag("guide.toggleGrid"))
        waitForTag("guide.nowNext")
    }

    /** Phone small player: minimized into the bottom-right corner over Home with its close button. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneMiniPlayer() {
        launch { putExtra("phone", true) }
        waitForHome()
        waitFor("Harbor 4 News")
        waitFor("The Evening Report")
        click("Live TV", hasTestTag("tile.live"))
        waitForTag("phone.live.watch")
        waitForNode("Minimize available", hasTestTag("player.minimize") and androidx.compose.ui.test.isEnabled(), 5_000)
        click("Small player", hasTestTag("player.minimize"))
        waitForHome()
        waitForTag("mini.player")
        waitForTag("mini.close")
        capture("phone-mini")

        // The lower-right corner overlaps Search. Drag clear of it and stop from the new corner.
        val player = compose.onNode(hasTestTag("mini.player"))
        val before = player.fetchSemanticsNode().boundsInRoot
        player.performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(-before.width, 0f))
        }
        compose.waitForIdle()
        player.performTouchInput { up() }
        waitForSettled()
        val after = player.fetchSemanticsNode().boundsInRoot
        check(after.right < before.left) { "The small player stayed over Search: $before -> $after" }
        compose.onNode(hasTestTag("mini.close")).performTouchInput { click() }
        compose.onAllNodes(hasTestTag("mini.player")).assertCountEquals(0)
        waitForPlayback(5_000) { Demo.playback.stops.size == 1 }
        check(Demo.playback.starts.map { it.first } == Demo.playback.stops)
    }

    /** "Who's watching?" on a household TV, then the profile switcher from the top bar. */
    @Test fun profilePickers() {
        launch { putExtra("profiles", "household") }
        waitFor("Who's watching?")
        waitForTag("avatar.owl")
        capture("whos-watching")
        click("Alex", hasText("Alex", substring = true))
        waitForHome()
        click("Switch", hasTestTag("topbar.person"))
        waitFor("Switch ")
        capture("switch-profile")
    }

    /** Settings, Sign everyone out: it asks first, on Cancel, and offers Switch profile. */
    @Test fun signOutQuestion() {
        launch { putExtra("profiles", "household") }
        waitFor("Who's watching?")
        click("Alex", hasText("Alex", substring = true))
        waitForHome()
        click("Settings", hasContentDescription("Settings", substring = true))
        waitForTag("settings.list")
        // Above Sign out are the Home rows and the guide's categories, which load from the server. Games on
        // now joins the Home rows last, once the app knows the server has sports. Scrolling before they are
        // all in leaves the list behind the question in a different place.
        val list = compose.onNode(hasTestTag("settings.list"))
        for (late in listOf("Games on now", "Choose which categories the guide lists")) {
            compose.waitUntil(10_000) { runCatching { list.performScrollToNode(hasText(late, substring = true)) }.isSuccess }
        }
        list.performScrollToNode(hasTestTag("settings.signOut"))
        click("Sign out", hasTestTag("settings.signOut"))
        waitFor("Everyone will need to sign in again")
        capture("sign-out-question")
    }

    /** The guide's next program recorded, then canceled: the question names it, on Keep. */
    @Test fun cancelRecordingQuestion() {
        launch()
        waitForHome()
        openLiveGuide()
        waitForTag("guide-clock")
        waitFor("Hold OK to record")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitFor("starts in")
        waitFor("OK to record")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        click("Record", hasText("Record"))
        waitFor("OK for the recording")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        click("Cancel recording", hasText("Cancel recording"))
        waitFor("won't be recorded")
        capture("cancel-recording-question")
        click("Keep", hasText("Keep"))
        waitFor("OK for the recording")
    }

    @Test fun backSilencesOnlyTheCurrentChannelsVisit() {
        launch()
        waitFor("The Evening Report")
        val initial = Demo.liveStarts.get()
        longClick("Live TV tile", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        val first = hasTestTag("channels.channel.ch-harbor") and isFocused()
        fun previewAndLeave(starts: Int) {
            waitForTag("channels.channel.ch-harbor")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            waitForNode("first channel focused", first, 5_000, unmerged = false)
            waitFor("Up next")
            compose.waitUntil(5_000) { Demo.liveStarts.get() > starts }
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            waitForTag("player")
            val beforeLeave = Demo.liveStarts.get()
            press(KeyEvent.KEYCODE_BACK)
            waitForNode("focus restored", first, 5_000, unmerged = false)
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            check(Demo.liveStarts.get() == beforeLeave) { "Restoring focus restarted playback" }
        }
        previewAndLeave(initial)

        // A new visit must preview even the very same channel.
        click("Guide", hasText("Guide") and hasAnyAncestor(hasTestTag("live.tab.Guide")))
        waitForTag("guide.screen")
        val starts = Demo.liveStarts.get()
        click("Channels", hasText("Channels") and hasAnyAncestor(hasTestTag("live.tab.Channels")))
        previewAndLeave(starts)

        // Within a visit, moving down to another channel restarts the preview.
        val afterLeave = Demo.liveStarts.get()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForNode("next channel focused", hasTestTag("channels.channel.ch-northside") and isFocused(), 5_000, false)
        waitFor("7  Northside Sports")
        compose.waitUntil(5_000) { Demo.liveStarts.get() > afterLeave }
    }

    @Test fun phoneGuideFromDock() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        compose.onNode(hasTestTag("dock.live"), useUnmergedTree = true).performTouchInput { click() }
        waitForTag("phone.channels")
        waitFor("The Evening Report")
        compose.onNode(hasTestTag("live.tab.Guide"), useUnmergedTree = true).performTouchInput { click() }
        tapCurrentProgram()
        waitFor("Record new episodes")
        compose.onNode(hasText("Record new episodes")).assertIsDisplayed()
        tap("Record")
        waitFor("Recording scheduled")
        tap("Watch now")
        waitForTag("phone.live.watch")
    }

    /** A phone's Live TV, and a tap on the first channel's program on now. */
    private fun openPhoneProgram() {
        waitForHome()
        openLiveGuide()
        tapCurrentProgram()
    }

    private fun tapCurrentProgram() {
        waitForTag("guide.screen")
        val cell = hasText("The Evening Report") and hasAnyAncestor(hasTestTag("guide.screen"))
        waitForNode("The Evening Report in guide", cell, 10_000, unmerged = false)
        compose.onNode(cell, useUnmergedTree = true).performTouchInput { click() }
        compose.waitForIdle()
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun shortGuideKeepsItsRowsAfterDismissingTheSheet() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        openLiveGuide()
        val cell = hasText("The Evening Report") and hasAnyAncestor(hasTestTag("guide.screen"))
        waitForNode("live cell", cell, 5_000)
        val program = compose.onNode(cell, useUnmergedTree = true)
        val grid = compose.onNode(hasScrollToNodeAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            hasAnyAncestor(hasTestTag("guide.screen")), useUnmergedTree = true)
        val before = grid.fetchSemanticsNode().boundsInRoot
        program.performTouchInput { click() }
        waitFor("Watch now")
        click("Close", hasText("Close"))
        val after = grid.fetchSemanticsNode().boundsInRoot
        check(after == before) { "Touch changed the grid bounds from $before to $after" }
        program.assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun guideGridStartsInTheCurrentHalfHourAfterAnHourOnTheList() {
        launch { putExtra("phone", true) }
        waitFor("The Evening Report")
        openLiveGuide()
        waitFor("Next · 7:50")
        every { Instant.now() } returns NOW.plusSeconds(3600)
        click("Guide grid", hasTestTag("guide.toggleGrid"))
        waitFor("8:00", 2_000)
        compose.onAllNodes(hasText("7:00", substring = true)).assertCountEquals(0)
        tap("›")
        waitFor("8:30")
        click("Now and next", hasTestTag("guide.toggleGrid"))
        click("Guide grid", hasTestTag("guide.toggleGrid"))
        waitFor("9:00")
    }

    @Test fun categoryEditorLetsTheRemoteMoveDuringEntry() {
        launch()
        waitFor("The Evening Report")
        longClick("Live TV", hasTestTag("tile.live"))
        click("Channels", hasText("Channels"))
        click("Sort", hasTestTag("channels.sort"))
        waitFor("Custom order")
        compose.mainClock.autoAdvance = false
        try {
            click("Custom order", hasText("Custom order"))
            val first = hasTestTag("channels.tool.news.move") and isFocused()
            compose.waitUntil(5_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.onAllNodes(first, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            compose.mainClock.advanceTimeBy(160)
            compose.onNode(hasTestTag("channels.tool.sports.move"), useUnmergedTree = true).assertIsFocused()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** Intercept only this activity's demo responses. No real network is used. */
    private fun launchIntercepted(interceptor: Interceptor, configure: Intent.() -> Unit) {
        mockkObject(Demo)
        try {
            every { Demo.http(any(), any()) } answers {
                callOriginal().newBuilder().apply { interceptors().add(0, interceptor) }.build()
            }
            launch(configure)
        } finally {
            unmockkObject(Demo)
        }
    }

    @Test @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun guideDropsConfirmationWhenRecordingPermissionIsRevoked() {
        val revoke = AtomicBoolean()
        val refreshed = AtomicBoolean()
        launchIntercepted({ chain ->
            val response = chain.proceed(chain.request())
            if (revoke.get() && chain.request().url.encodedPath == "/api/v1/me") {
                val body = response.body
                val json = JSONObject(body.string())
                json.getJSONObject("permissions").put("record", false)
                refreshed.set(true)
                response.newBuilder().body(json.toString().toResponseBody(body.contentType())).build()
            } else response
        }) { putExtra("phone", true); putExtra("profiles", "household") }
        val profiles = Demo.household(Demo.Mode(true, false, false, profiles = "household"))!!.profiles
        click("Profile", hasText(profiles.first { !it.kids && !it.pinSet }.name, substring = true))
        waitFor("The Evening Report")
        openPhoneProgram()
        click("Record", hasText("Record"))
        click("Cancel recording", hasText("Cancel recording"))
        waitFor("won't be recorded")
        scenario!!.moveToState(Lifecycle.State.CREATED)
        revoke.set(true)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { refreshed.get() }
        compose.waitUntil(3_000) { compose.onAllNodes(hasText("Cancel recording")).fetchSemanticsNodes().isEmpty() }
        waitForTag("guide.screen")
    }

    @Test fun stoppedSearchDoesNotRequestTheNextPageUntilResume() {
        val pages = AtomicInteger()
        val resume = CountDownLatch(1)
        val second = CountDownLatch(1)
        launchIntercepted({ chain ->
            val url = chain.request().url
            if (url.encodedPath == "/api/v1/guide" && url.queryParameter("limit") == "500") {
                if (pages.incrementAndGet() == 1) resume.await(15, TimeUnit.SECONDS) else second.countDown()
            }
            chain.proceed(chain.request())
        }) { putExtra("guidePage", 3) }
        try {
            waitFor("The Evening Report")
            click("Search", hasTestTag("tile.search"))
            compose.waitUntil(5_000) { pages.get() > 0 }
            scenario!!.moveToState(Lifecycle.State.CREATED)
        } finally {
            resume.countDown()
        }
        for (frame in 1..20) {
            compose.mainClock.advanceTimeBy(100)
            if (second.await(25, TimeUnit.MILLISECONDS)) break
        }
        check(pages.get() == 1) { "Search loaded ${pages.get()} pages while stopped" }
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { pages.get() > 1 }
    }

    /** A phone: a tap on what's on now opens its sheet, with Watch now and Record; recorded, it stays open. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneProgramSheet() {
        launch { putExtra("phone", true) }
        openPhoneProgram()
        waitFor("Watch now")
        waitFor("Record all episodes")
        capture("phone-program-sheet")
        click("Record", hasText("Record"))
        waitFor("Recording scheduled")
        waitFor("Watch now")
    }

    /** A phone's channel is named for TalkBack once, with a logo in place of its name or without one. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneChannelsAreNamedOnce() {
        launch { putExtra("phone", true); putExtra("longRows", true) }
        waitForHome()
        openLiveGuide()
        waitForTag("guide.nowNext")
        val logo = "Harbor 4 News"
        val none = "Cinema Classics and Community Access Television for Greater Harbor Valley and the Islands"
        waitForNode("channel $logo", hasContentDescription(logo), 10_000)
        fun once(name: String) {
            compose.onAllNodes(hasContentDescription(name), useUnmergedTree = true).assertCountEquals(1)
            compose.onAllNodes(hasText(name), useUnmergedTree = true).assertCountEquals(0)
        }
        once(logo)
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasContentDescription(none))
        once(none)
    }

    /** A series rule loads the guide again under the open sheet, which still knows it's recorded. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneSheetAfterRecordingASeries() {
        launch { putExtra("phone", true) }
        openPhoneProgram()
        val lookups = Demo.ruleLookups.get()
        click("Record all episodes", hasText("Record all episodes"))
        waitFor("A recording rule will record it")
        // The mark just made says what may be done with it. The one the guide loads again doesn't, so
        // the sheet asks for the rule: from here on it shows the reloaded one.
        compose.waitUntil(10_000) { Demo.ruleLookups.get() > lookups }
        waitFor("Cancel rule")
        check(compose.onAllNodes(hasText("Record all episodes")).fetchSemanticsNodes().isEmpty()) { "offers Record all episodes again: ${onScreen()}" }
    }

    companion object {
        /** Friday 2026-12-11, 7:10 PM in Chicago: evening television. */
        val NOW: Instant = Instant.parse("2026-12-12T01:10:00Z")

        /** Comparisons of one screen before a difference fails (capture). */
        const val ATTEMPTS = 4

        /** Half size (960 by 540) keeps the baselines small; a change over 1% of the pixels fails. */
        val OPTIONS = RoborazziOptions(
            recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
            compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
        )
    }
}
