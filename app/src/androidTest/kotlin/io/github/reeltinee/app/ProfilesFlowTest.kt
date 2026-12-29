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
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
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
 * Household profiles (server/docs/profiles.md) against the demo
 * catalog's household: Sam (a grown-up, PIN 1234), Alex (a grown-up, no PIN), Mia and Leo (kids).
 * `profiles=household` starts on Sam, `mia` on Mia, `kids` is a kids-grant TV (Mia and Leo), and
 * `off` a household TV whose server turned profiles off again.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ProfilesFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun launch(profiles: String, phone: Boolean = true) {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .putExtra("profiles", profiles)
            .putExtra("phone", phone)
        scenario = ActivityScenario.launch(intent)
    }

    @After fun close() {
        Demo.switchOffline = false
        scenario?.close()
    }

    private fun waitFor(text: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)

    private fun waitForLabel(label: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasContentDescription(label, substring = true), ms)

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

    private fun typePin(pin: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("pin.1"), 15_000)
        for (d in pin) tapTag("pin.$d")
    }

    private fun watching(name: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.continue"), 15_000)
        waitForLabel("Switch profile, $name watching")
    }

    /** At launch on a grown-up with a PIN: "Who's watching?", their PIN (no switch), then another profile straight. */
    @Test fun theActiveGrownUpsPinAtLaunchThenASwitch() {
        launch("household")
        waitFor("Who's watching?")
        // Preset avatars on the picker.
        for (tag in listOf("avatar.owl", "avatar.fox")) {
            compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        }
        tap("Sam")
        waitFor("Sam's PIN")
        typePin("0000")
        waitFor("Wrong PIN.")
        typePin("1234")
        watching("Sam")
        // A grown-up switches to a grown-up with no PIN straight away, and to a kid.
        tapLabel("Switch profile")
        waitFor("Switch profile")
        tap("Alex")
        watching("Alex")
        tapLabel("Switch profile")
        tap("Mia")
        watching("Mia")
    }

    /** Leaving a kids profile: any grown-up's PIN on one keypad (rule 2), or the grown-up's own (rule 1). */
    @Test fun leavingKidsAsksAGrownUpsPin() {
        launch("mia")
        watching("Mia")
        tapLabel("Switch profile")
        tap("Alex")
        waitFor("A grown-up's PIN to switch to Alex")
        typePin("0000")
        waitFor("Wrong PIN.")
        typePin("1234")
        watching("Alex")
    }

    @Test fun leavingKidsForAnotherKidAsksAGrownUpToo() {
        launch("mia")
        watching("Mia")
        tapLabel("Switch profile")
        tap("Leo")
        waitFor("A grown-up's PIN to switch to Leo")
        typePin("1234")
        watching("Leo")
    }

    @Test fun leavingKidsForTheGrownUpWithAPinTakesTheirs() {
        launch("mia")
        watching("Mia")
        tapLabel("Switch profile")
        tap("Sam")
        waitFor("Sam's PIN")
        typePin("1234")
        watching("Sam")
    }

    /** Settings on a kids profile: a grown-up's PIN; then the household's profiles, nobody to remove; Sign out asks again. */
    @Test fun settingsAndSignOutOnAKidsProfile() {
        launch("mia")
        watching("Mia")
        tapLabel("Settings")
        waitFor("A grown-up's PIN to open Settings")
        typePin("1234")
        compose.waitUntilAtLeastOneExists(hasTestTag("settings.list"), 10_000)
        compose.onNode(hasTestTag("settings.list")).performScrollToNode(hasText("Profiles"))
        waitFor("Profiles")
        absent("Remove from this device")
        compose.onNode(hasTestTag("settings.list")).performScrollToNode(hasTestTag("settings.signOut"))
        tapTag("settings.signOut")
        // It asks first, and Cancel keeps everyone signed in.
        waitFor("Everyone will need to sign in again")
        tap("Cancel")
        absent("Everyone will need to sign in again")
        // Someone here to change profiles gets there from the question.
        tapTag("settings.signOut")
        waitFor("Everyone will need to sign in again")
        tap("Switch profile")
        waitFor("Alex")
        UiDevice.getInstance(instrumentation).pressBack()
        absent("Alex")
        tapTag("settings.signOut")
        waitFor("Everyone will need to sign in again")
        tapNode(compose.onAllNodes(hasText("Sign everyone out") and !hasTestTag("settings.signOut")).onLast())
        waitFor("A grown-up's PIN to sign out")
        typePin("1234")
        // Back to pairing on the same server.
        waitFor("Use another server", 20_000)
    }

    /** A kids-grant TV: only the kids profiles, switched between freely, and no Add profile. */
    @Test fun aKidsGrantTvSwitchesBetweenKids() {
        launch("kids")
        watching("Mia")
        tapLabel("Switch profile")
        waitFor("Leo")
        absent("Sam")
        absent("Add profile")
        tap("Leo")
        watching("Leo")
    }

    /** Never offline: the switch doesn't happen, and the viewer is told. */
    @Test fun noSwitchingOffline() {
        launch("mia")
        watching("Mia")
        Demo.switchOffline = true
        tapLabel("Switch profile")
        tap("Sam")
        typePin("1234")
        waitFor("Couldn't reach your server")
        Demo.switchOffline = false
        UiDevice.getInstance(instrumentation).pressBack()
        compose.waitForIdle()
        waitForLabel("Switch profile, Mia watching")
    }

    @Test fun addProfilePointsToTheWebApp() {
        launch("household")
        waitFor("Who's watching?")
        tap("Add profile")
        waitFor("Add a profile")
        absent("Add a person to this device")
    }

    /** The server turned profiles off again: today's model, one person, its old wording. */
    @Test fun profilesOffFallsBackToTodaysModel() {
        launch("off")
        waitForLabel("Switch person, Sam Rivera watching", 20_000)
    }

    /** Open Settings from Home and use the remote number keys for the grown-up PIN. */
    @Test fun onATvTheRemoteOpensSettingsWithAGrownUpsPin() {
        assumeFalse("a phone", io.github.reeltinee.app.ui.isPhone(instrumentation.targetContext))
        launch("mia", phone = false)
        watching("Mia")
        val remote = UiDevice.getInstance(instrumentation)
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.live") and androidx.compose.ui.test.isFocused(), 10_000)
        remote.pressDPadUp()
        compose.waitUntilAtLeastOneExists(hasTestTag("topbar.Settings") and androidx.compose.ui.test.isFocused(), 5_000)
        remote.pressDPadCenter()
        waitFor("A grown-up's PIN to open Settings")
        compose.waitUntilAtLeastOneExists(hasTestTag("pin.1") and androidx.compose.ui.test.isFocused(), 5_000)
        val device = UiDevice.getInstance(instrumentation)
        for (k in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4)) {
            device.pressKeyCode(k)
            compose.waitForIdle()
        }
        compose.waitUntilAtLeastOneExists(hasTestTag("settings.list"), 10_000)
        compose.onNode(hasTestTag("settings.list")).performScrollToNode(hasText("Profiles"))
        waitFor("Profiles")
    }
}
