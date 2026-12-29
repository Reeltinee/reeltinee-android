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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.reeltinee.app.Demo
import io.github.reeltinee.app.MainActivity
import io.mockk.every
import io.mockk.mockkStatic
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

    @Before fun fixTime() {
        // A TV: the app picks its layout by the Leanback feature (isPhone), which Robolectric's
        // television qualifier alone doesn't declare; without it these were phone screens.
        shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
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

    private fun repeat(times: Int, key: Int) = press(*IntArray(times) { key })

    /**
     * Every window (a dialog or panel too), once the screen has settled and its pictures are in.
     * Pictures load off the main thread, so on a busy machine one can still be missing after the
     * settle: a difference is compared again after another second, up to [ATTEMPTS] times. A screen
     * that really changed fails every attempt.
     */
    private fun capture(name: String) {
        for (attempt in 1..ATTEMPTS) {
            compose.waitForIdle()
            Thread.sleep(500L * attempt)
            compose.waitForIdle()
            try {
                captureScreenRoboImage("src/test/screenshots/$name.png", OPTIONS)
                return
            } catch (e: AssertionError) {
                if (attempt == ATTEMPTS) throw e
            }
        }
    }

    @Test fun home() {
        launch()
        waitFor("Continue Watching")
        waitFor("LIVE ·")
        capture("home")
    }

    /** Live TV's guide with the long lineup, at its top, middle and bottom, with the short or long category list. */
    private fun guide(longCategories: Boolean) {
        val name = if (longCategories) "long-categories" else "short-categories"
        launch {
            putExtra("longRows", true)
            putExtra("longCategories", longCategories)
        }
        waitFor("Continue Watching")
        // Live TV from the top bar, then its Guide part.
        click("Live TV", hasText("Live TV"))
        click("Guide", hasText("Guide"))
        waitFor("All channels")
        waitForTag("guide-clock")
        // Down to the first channel's program on now.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        capture("guide-top-$name")
        repeat(20, KeyEvent.KEYCODE_DPAD_DOWN)
        // The channel with the long name: the strip has its number and name in one line, and the hint beside it.
        waitFor("212  Cinema Classics and Community")
        val hint = compose.onNode(hasTestTag("guide-hint") and hasText("Hold OK to record", substring = true), useUnmergedTree = true)
        hint.assertIsDisplayed()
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
        capture("player-controls")
    }

    /** "Who's watching?" on a household TV, then the profile switcher from the top bar. */
    @Test fun profilePickers() {
        launch { putExtra("profiles", "household") }
        waitFor("Who's watching?")
        waitForTag("avatar.owl")
        capture("whos-watching")
        click("Alex", hasText("Alex", substring = true))
        waitFor("Continue Watching")
        click("Switch", hasTestTag("topbar.person"))
        waitFor("Switch ")
        capture("switch-profile")
    }

    /** Settings, Sign everyone out: it asks first, on Cancel, and offers Switch profile. */
    @Test fun signOutQuestion() {
        launch { putExtra("profiles", "household") }
        waitFor("Who's watching?")
        click("Alex", hasText("Alex", substring = true))
        waitFor("Continue Watching")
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
        waitFor("Continue Watching")
        click("Live TV", hasText("Live TV"))
        click("Guide", hasText("Guide"))
        waitForTag("guide-clock")
        // The part's chips, the categories, the bar, then the first channel's program on now.
        repeat(4, KeyEvent.KEYCODE_DPAD_DOWN)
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

    /** A phone's Live TV, and a tap on the first channel's program on now. */
    private fun openPhoneProgram() {
        waitFor("Continue Watching")
        tap("Live TV")
        waitFor("Tap a program to watch or record it")
        tap("The Evening Report")
    }

    /** A phone: a tap on what's on now opens its sheet, with Watch now and Record; recorded, it stays open. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun phoneProgramSheet() {
        launch { putExtra("phone", true) }
        openPhoneProgram()
        waitFor("Watch now")
        waitFor("Record series")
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
        waitFor("Continue Watching")
        tap("Live TV")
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
        click("Record series", hasText("Record series"))
        waitFor("A series rule will record it")
        // The mark just made says what may be done with it. The one the guide loads again doesn't, so
        // the sheet asks for the rule: from here on it shows the reloaded one.
        compose.waitUntil(10_000) { Demo.ruleLookups.get() > lookups }
        waitFor("Cancel series")
        check(compose.onAllNodes(hasText("Record series")).fetchSemanticsNodes().isEmpty()) { "offers Record series again: ${onScreen()}" }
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
