package io.github.reeltinee.app

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The kids lock (any grown-up's PIN opens it), against
 * the demo catalog's two people: Morgan, a grown-up (PIN 1234, or none with `kids=nopin`), and Sam,
 * a Kids profile, watching. Touch, in the phone layout (the TV emulator takes it too), and one TV
 * flow with the remote's number keys.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class KidsLockFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun launch(kids: String = "pin", phone: Boolean = true, link: String? = null) {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .putExtra("kids", kids)
            .putExtra("phone", phone)
        if (link != null) intent.setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(link))
        scenario = ActivityScenario.launch(intent)
    }

    @After fun close() {
        scenario?.close()
    }

    private fun waitFor(text: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)

    private fun waitForLabel(label: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasContentDescription(label, substring = true), ms)

    private fun gone(text: String, ms: Long = 5_000) =
        compose.waitUntil(ms) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() }

    private fun absent(text: String) {
        compose.waitForIdle()
        Thread.sleep(500)
        check(compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()) { "'$text' showed" }
    }

    private fun tapNode(node: SemanticsNodeInteraction) {
        node.performTouchInput { click() }
        compose.waitForIdle()
    }

    private fun tap(text: String) = tapNode(compose.onAllNodes(hasText(text), useUnmergedTree = true).onFirst())
    private fun tapLabel(label: String) = tapNode(compose.onAllNodes(hasContentDescription(label, substring = true), useUnmergedTree = true).onFirst())
    private fun tapTag(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), 15_000)
        tapNode(compose.onAllNodes(hasTestTag(tag)).onFirst())
    }

    /** Four digits on the keypad, by touch. */
    private fun typePin(pin: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("pin.1"), 15_000)
        for (d in pin) tapTag("pin.$d")
    }

    private fun home() {
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.continue"), 15_000)
        waitForLabel("Switch person, Sam watching")
    }

    /**
     * A TV's sign-in QR code scanned at "Who's watching?": the
     * approval opened at once and signed the TV in as the grown-up without their PIN. It waits
     * until they're in.
     */
    @Test fun aTvSignInWaitsForTheGrownUpsPin() {
        launch(kids = "grownup", link = pairLinkUrl(Demo.SERVER, "ABCDEFGH"))
        waitFor("Who's watching?")
        absent("Approve sign-in on")
        tap("Morgan")
        waitFor("Morgan's PIN")
        absent("Approve sign-in on")
        typePin("1234")
        // "Approve sign-in on a TV" while the code is checked, then "Approve sign-in on <the TV>?".
        waitFor("Approve sign-in on")
    }

    /** The last person has a PIN, so "Who's watching?" opens at launch: choosing them asks it. */
    @Test fun whoIsWatchingAsksTheLastGrownUpsPin() {
        launch(kids = "grownup")
        waitFor("Who's watching?")
        compose.waitUntilDoesNotExist(hasTestTag("tile.continue"), 5_000)
        tap("Morgan")
        waitFor("Morgan's PIN")
        // Back from the keypad goes back to the picker, not in.
        UiDevice.getInstance(instrumentation).pressBack()
        waitFor("Who's watching?")
        compose.waitUntilDoesNotExist(hasTestTag("tile.continue"), 5_000)
        tap("Morgan")
        typePin("0000")
        waitFor("Wrong PIN.")
        compose.waitUntilDoesNotExist(hasTestTag("tile.continue"), 5_000)
        typePin("1234")
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.continue"), 15_000)
        waitForLabel("Switch person, Morgan watching")
    }

    @Test fun settingsOnAKidsProfileAsksAGrownUpsPin() {
        launch()
        home()
        tapLabel("Settings")
        waitFor("Ask a grown-up")
        absent("People on this")
        tapTag("gate.Morgan")
        waitFor("Morgan's PIN to open Settings")
        typePin("0000")
        waitFor("Wrong PIN.")
        typePin("1234")
        waitFor("People on this")
        // Leaving Settings locks it again.
        tapTag("place.close")
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.continue"), 15_000)
        tapLabel("Settings")
        waitFor("Ask a grown-up")
    }

    @Test fun backOnTheLockKeepsSettingsShut() {
        launch()
        home()
        tapLabel("Settings")
        waitFor("Ask a grown-up")
        UiDevice.getInstance(instrumentation).pressBack()
        gone("Ask a grown-up")
        absent("People on this")
        waitForLabel("Switch person, Sam watching")
    }

    @Test fun leavingKidsForTheGrownUpAsksTheirOwnPin() {
        launch()
        home()
        tapLabel("Switch person")
        waitFor("Switch person")
        tap("Morgan")
        waitFor("Morgan's PIN")
        typePin("1234")
        waitForLabel("Switch person, Morgan watching")
    }

    @Test fun addPersonOnAKidsProfileAsksAGrownUp() {
        launch()
        home()
        tapLabel("Switch person")
        tap("Add person")
        waitFor("Ask a grown-up")
        waitFor("To add a person")
        tapTag("gate.Morgan")
        typePin("1234")
        waitFor("Add a person to this device")
    }

    @Test fun withNoGrownUpPinAGrownUpSetsOneBeforeLeavingKids() {
        launch(kids = "nopin")
        home()
        tapLabel("Switch person")
        tap("Morgan")
        waitFor("A grown-up needs a PIN")
        tapTag("gate.Morgan")
        waitFor("Morgan, choose a PIN")
        typePin("1234")
        waitFor("Enter the new PIN again")
        typePin("4321")
        waitFor("The PINs didn't match")
        typePin("1234")
        waitFor("Enter the new PIN again")
        typePin("1234")
        waitForLabel("Switch person, Morgan watching")
    }

    @Test fun kidsSeeNoReportAProblemAndGrownUpsDo() {
        launch()
        home()
        tapTag("tile.movies")
        waitFor("Saltmarsh")
        tapLabel("Saltmarsh")
        tapTag("title.more")
        waitFor("Mark watched")
        absent("Report a problem")
        val device = UiDevice.getInstance(instrumentation)
        tap("Close")
        gone("Mark watched")
        device.pressBack()
        compose.waitUntilDoesNotExist(hasTestTag("title.screen"), 5_000)
        tapTag("dock.home")
        home()
        tapLabel("Switch person")
        tap("Morgan")
        typePin("1234")
        waitForLabel("Switch person, Morgan watching")
        tapTag("tile.movies")
        waitFor("Saltmarsh")
        tapLabel("Saltmarsh")
        tapTag("title.more")
        waitFor("Report a problem")
    }

    /** On a TV: the gear in the top bar, the grown-up by the remote, the PIN with its number keys. */
    @Test fun onATvTheRemotesNumberKeysOpenTheLock() {
        assumeFalse("a phone", io.github.reeltinee.app.ui.isPhone(instrumentation.targetContext))
        launch(phone = false)
        home()
        val remote = UiDevice.getInstance(instrumentation)
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.live") and androidx.compose.ui.test.isFocused(), 10_000)
        remote.pressDPadUp()
        compose.waitUntilAtLeastOneExists(hasTestTag("topbar.Settings") and androidx.compose.ui.test.isFocused(), 5_000)
        remote.pressDPadCenter()
        waitFor("Ask a grown-up")
        val device = UiDevice.getInstance(instrumentation)
        compose.waitUntilAtLeastOneExists(hasTestTag("gate.Morgan") and androidx.compose.ui.test.isFocused(), 5_000)
        device.pressDPadCenter()
        waitFor("Morgan's PIN to open Settings")
        compose.waitUntilAtLeastOneExists(hasTestTag("pin.1") and androidx.compose.ui.test.isFocused(), 5_000)
        for (k in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4)) {
            device.pressKeyCode(k)
            compose.waitForIdle()
        }
        waitFor("People on this TV")
    }
}
