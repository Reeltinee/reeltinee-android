package io.github.reeltinee.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app on a TV, driven the way a viewer drives it: with the remote's D-pad,
 * against the demo catalogue (debug builds only; nothing leaves the device).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DemoFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun launch(configure: Intent.() -> Unit = {}) {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .apply(configure)
        scenario = ActivityScenario.launch(intent)
    }

    @After fun close() {
        scenario?.close()
    }

    private fun waitFor(text: String, ms: Long = 15_000) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)

    private fun press(vararg keys: String) {
        for (k in keys) {
            when (k) {
                "up" -> device.pressDPadUp()
                "down" -> device.pressDPadDown()
                "left" -> device.pressDPadLeft()
                "right" -> device.pressDPadRight()
                "center" -> device.pressDPadCenter()
                "back" -> device.pressBack()
            }
            compose.waitForIdle()
            Thread.sleep(400)
        }
    }

    @Test fun homeLeadsWithTheFocusedCard() {
        launch()
        waitFor("Continue watching")
        press("down", "right")
        // The focused card (the second of Continue watching) tells its story at the top of the screen.
        waitFor("Two sisters, one borrowed truck")
    }

    @Test fun guidePlaysAChannelLiveAndZaps() {
        launch()
        waitFor("Continue watching")
        press("right")
        waitFor("All channels")
        press("down", "down", "down")
        waitFor("min left")
        press("center")
        waitFor("Change channel")
        press("back", "down")
        // Down changes channel while the controls are hidden.
        waitFor("Cinema Classics")
    }

    @Test fun aFilmOpensAndPlaysFromItsDetail() {
        launch()
        waitFor("Continue watching")
        press("right", "right")
        waitFor("Recently added")
        press("down", "center")
        waitFor("Mark watched")
        press("center")
        // The player's controls: the title and the time left.
        waitFor("The Long Light")
        waitFor("-1:")
    }

    @Test fun pairingSignsTheTvIn() {
        launch { putExtra("signedOut", true); putExtra("pairPolls", 2) }
        waitFor("RLT-4821")
        waitFor("Continue watching", 20_000)
    }

    @Test fun firstRunAsksForTheServer() {
        launch { putExtra("noServer", true) }
        waitFor("Server address")
        waitFor("Type the address")
    }

    @Test fun backReturnsToTheTabsThenHome() {
        launch()
        waitFor("Continue watching")
        press("right", "right")
        waitFor("Recently added")
        press("down", "back", "back")
        waitFor("Continue watching")
    }

    @Test fun continueWatchingOnTheHomeScreenOpensThePlayerWhereItStopped() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("The Long Light")
        waitFor("25:0")
    }
}
