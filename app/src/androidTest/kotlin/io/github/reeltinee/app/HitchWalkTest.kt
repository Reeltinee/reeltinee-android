package io.github.reeltinee.app

import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The frame meter's walks (Fjord parity, section C): the D-pad pressed and held along Home's and
 * the Library's rows, five times as long as the demo's (`longRows`). Each walk's late-frame time
 * is printed as an `INSTRUMENTATION_STATUS: hitches=` line in CI's log; the test fails only when
 * the screen never shows, so the numbers compare builds rather than gate them.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class HitchWalkTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null
    private var meter: FrameMeter? = null

    @Before fun tvOnly() {
        assumeFalse("a phone", io.github.reeltinee.app.ui.isPhone(instrumentation.targetContext))
    }

    @After fun close() {
        meter?.detach()
        scenario?.close()
    }

    private fun launch() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .putExtra("longRows", true)
        scenario = ActivityScenario.launch<MainActivity>(intent).also { s ->
            s.onActivity { meter = FrameMeter(it.window).apply { attach() } }
        }
    }

    private fun waitFor(text: String, ms: Long = 20_000) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)

    private fun key(code: Int, repeat: Int = 0, down: Long = SystemClock.uptimeMillis(), action: Int = KeyEvent.ACTION_DOWN) {
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), action, code, repeat))
    }

    private fun press(code: Int, times: Int = 1, gapMs: Long = 400) {
        repeat(times) {
            val down = SystemClock.uptimeMillis()
            key(code, down = down)
            key(code, down = down, action = KeyEvent.ACTION_UP)
            Thread.sleep(gapMs)
        }
    }

    /** The key held for [ms]: a remote's auto-repeat, a key event every 50 ms after the first. */
    private fun hold(code: Int, ms: Long) {
        val down = SystemClock.uptimeMillis()
        key(code, down = down)
        Thread.sleep(400)
        var repeat = 1
        while (SystemClock.uptimeMillis() - down < ms) {
            key(code, repeat++, down)
            Thread.sleep(50)
        }
        key(code, down = down, action = KeyEvent.ACTION_UP)
    }

    /** Twelve presses right, then a three-second hold left, along the row focus is on. */
    private fun walkRow(name: String) {
        val m = meter!!
        Thread.sleep(800)
        m.start()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 12, gapMs = 250)
        m.stop("$name, presses")
        m.start()
        hold(KeyEvent.KEYCODE_DPAD_LEFT, 3_000)
        m.stop("$name, hold")
    }

    @Test fun walkAlongHomeRows() {
        launch()
        waitFor("Continue Watching")
        Thread.sleep(1_500)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        for (row in 0..4) {
            walkRow("Home row $row")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
        }
    }

    /** Live TV's channel list (Fjord parity, section A): twenty presses down, then a three-second hold down. */
    @Test fun walkDownTheChannelList() {
        launch()
        waitFor("Continue Watching")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("CATEGORIES")
        Thread.sleep(2_000)
        // Down past the Channels chip to the first channel.
        press(KeyEvent.KEYCODE_DPAD_DOWN, 2)
        val m = meter!!
        Thread.sleep(800)
        m.start()
        press(KeyEvent.KEYCODE_DPAD_DOWN, 20, gapMs = 250)
        m.stop("Live TV channels, 20 presses down")
        m.start()
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 3_000)
        m.stop("Live TV channels, hold down")
    }

    @Test fun walkAcrossTheGuide() {
        launch()
        waitFor("Continue Watching")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("CATEGORIES")
        Thread.sleep(1_500)
        // The Guide chip next to Channels, then Down past the category chips and the bar to row 0.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        // The guide's category chips; "min left" shows only once a program has focus.
        waitFor("All channels")
        Thread.sleep(2_000)
        press(KeyEvent.KEYCODE_DPAD_DOWN, 3)
        waitFor("min left")
        val m = meter!!
        Thread.sleep(800)
        m.start()
        press(KeyEvent.KEYCODE_DPAD_DOWN, 20, gapMs = 250)
        m.stop("Guide, 20 presses down")
        m.start()
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 3_000)
        m.stop("Guide, hold down")
        m.start()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 12, gapMs = 250)
        m.stop("Guide, 12 presses right")
    }

    @Test fun walkAlongLibraryRows() {
        launch()
        waitFor("Continue Watching")
        // Movies: right along the bar from Home past Live TV, then OK.
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 2)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("Trending now")
        Thread.sleep(1_500)
        // Down to the first row (its Favorites).
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        for (row in 1..4) {
            walkRow("Library row $row")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
        }
    }
}
