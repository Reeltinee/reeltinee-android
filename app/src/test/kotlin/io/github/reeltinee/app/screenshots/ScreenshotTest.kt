package io.github.reeltinee.app.screenshots

import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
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
import java.time.Instant
import java.util.TimeZone

/**
 * The app's screens on a 1080p Google TV, compared with the approved baselines in
 * src/test/screenshots (README, Testing). Robolectric runs the real app against the demo catalog
 * (debug builds' made-up server), driven with the remote's keys, at a fixed time and time zone, so a
 * picture changes only when the screen does.
 *
 * `./gradlew :app:recordRoborazziDebug` records new baselines, `verifyRoborazziDebug` (CI) fails on a
 * difference beyond [OPTIONS]'s threshold and writes the comparison images to build/outputs/roborazzi.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private var zone: TimeZone? = null

    @Before fun fixTime() {
        // A TV: the app picks its layout by the Leanback feature (isPhone), which Robolectric's
        // television qualifier alone doesn't declare; without it these were phone screens.
        shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"))
        mockkStatic(Instant::class)
        every { Instant.now() } returns NOW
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
