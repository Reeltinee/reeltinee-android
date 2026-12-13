package io.github.reeltinee.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live TV's channels screen on a TV (Fjord parity, section A), driven with the D-pad against
 * the demo catalog: three panes, the preview that goes fullscreen on the same player and comes
 * back still playing, the switcher over the picture, and categories arranged in place.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveChannelsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun tvOnly() {
        assumeFalse("a phone", io.github.reeltinee.app.ui.isPhone(instrumentation.targetContext))
    }

    /** The demo, with any of its extras (a long lineup, a paged guide). */
    private fun launch(extras: Intent.() -> Unit = {}) {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .apply(extras)
        scenario = ActivityScenario.launch(intent)
    }

    @After fun close() {
        scenario?.close()
    }

    private fun waitFor(text: String, ms: Long = 15_000) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)
    private fun waitForTag(tag: String, ms: Long = 15_000) = compose.waitUntilAtLeastOneExists(hasTestTag(tag), ms)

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

    /** Live TV from Home's tabs, then Down past the Channels chip to the first channel. */
    private fun openChannels(extras: Intent.() -> Unit = {}) {
        launch(extras)
        waitFor("Continue Watching")
        press("right", "center")
        waitFor("CATEGORIES")
        waitForTag("channels.channel.ch-harbor")
        press("down", "down")
        compose.waitUntilAtLeastOneExists(hasTestTag("channels.channel.ch-harbor") and isFocused(), 5_000)
    }

    @Test fun threePanesWithFavoritesFirstAndCounts() {
        openChannels()
        // Favorites (three starred channels in the demo) leads, then Recently watched, All channels and the categories with counts.
        waitForTag("channels.category.reeltinee:favorites")
        waitForTag("channels.category.reeltinee:recent")
        waitForTag("channels.category.all")
        waitForTag("channels.category.news")
        waitForTag("channels.guide")
        waitForTag("channels.update")
        // The channel row: what's on and the time left.
        waitFor("min left")
    }

    @Test fun thePreviewGoesFullscreenOnOnePlayerAndBackStillPlaying() {
        openChannels()
        // Focus rests on the first channel: its preview starts, with what's next.
        waitFor("UP NEXT")
        Thread.sleep(1_500)
        press("center")
        waitForTag("player")
        waitFor("CH +")
        // Back hides the controls, Back again goes back to the channels with the preview on that channel.
        press("back", "back")
        compose.waitUntilDoesNotExist(hasTestTag("player"), 5_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("channels.channel.ch-harbor") and isFocused(), 5_000)
        waitForTag("channels.preview")
        waitFor("UP NEXT")
    }

    @Test fun theSwitcherChangesChannelWithoutLeavingThePicture() {
        openChannels()
        press("center")
        waitForTag("player")
        press("back", "down")
        waitForTag("switcher")
        waitForTag("switcher.channel.ch-northside")
        press("down", "center")
        // The list stays while the channel changes; Left shows the categories, Right goes back, Right closes.
        waitForTag("switcher")
        press("left")
        waitForTag("switcher.category.all")
        press("right", "right")
        compose.waitUntilDoesNotExist(hasTestTag("switcher"), 5_000)
        // Closing the list shows the banner on the new channel; Back hides it, Back again goes back
        // to the channels, where the preview plays the channel the switcher chose.
        waitFor("Northside")
        press("back", "back")
        compose.waitUntilDoesNotExist(hasTestTag("player"), 5_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("channels.channel.ch-northside") and isFocused(), 5_000)
    }

    @Test fun categoriesAreArrangedInPlaceWithTheDPad() {
        openChannels()
        compose.onNode(hasTestTag("channels.sort")).requestFocus()
        press("center")
        waitFor("Custom order lets you pin")
        press("down", "center")
        // Arranging: focus on the first category's Move; Right to Hide, Select hides News.
        waitFor("Back to finish")
        waitForTag("channels.hidden.none")
        press("right", "center")
        waitFor("Hidden 1")
        // Back finishes; News is gone from the categories.
        press("back")
        waitForTag("channels.category.all")
        compose.waitUntilDoesNotExist(hasTestTag("channels.category.news"), 10_000)
        // Arrange again and show it from the Hidden row.
        compose.onNode(hasTestTag("channels.sort")).requestFocus()
        press("center", "down", "center")
        waitFor("Hidden 1")
        compose.onNode(hasTestTag("channels.hidden.toggle")).requestFocus()
        press("center")
        waitForTag("channels.unhide.news")
        compose.onNode(hasTestTag("channels.unhide.news")).requestFocus()
        press("center")
        waitForTag("channels.hidden.none")
        press("back")
        waitForTag("channels.category.news", 10_000)
    }

    @Test fun movePicksUpPlacesAndCancels() {
        openChannels()
        compose.onNode(hasTestTag("channels.sort")).requestFocus()
        press("center", "down", "center")
        waitFor("Back to finish")
        // Select on Move picks News up; Down moves it under Sports; Back cancels.
        press("center")
        waitFor("Move · Select to place · Back to cancel")
        press("down", "back")
        waitFor("Back to finish")
        press("back")
        waitForTag("channels.category.news")
    }

    private val audio get() = instrumentation.targetContext.getSystemService(android.media.AudioManager::class.java)

    /** Polls [check] for up to [ms]: true as soon as it holds. */
    private fun within(ms: Long, check: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (check()) return true; Thread.sleep(200) }
        return check()
    }

    /**
     * Home pressed right after moving focus (reeltinee-android issue 110): the tune that waited for
     * focus to rest landed after the app had stopped and played the channel behind the launcher.
     */
    @Test fun aPreviewWaitingToTuneDoesNotPlayBehindTheLauncher() {
        openChannels()
        waitFor("UP NEXT")
        // The preview plays with sound: what the check below would hear.
        assertTrue("the preview never played sound", within(15_000) { audio.isMusicActive })
        device.pressDPadDown()
        device.pressHome()
        // Past the 0.7 s rest: nothing plays in the background.
        Thread.sleep(1_500)
        assertFalse("the preview played behind the launcher", within(5_000) { audio.isMusicActive })
    }

    /**
     * Live TV started from Home (reeltinee-android issue 113): the switcher's categories were empty
     * until Channels had been opened once, so only Favorites (0) and All channels showed.
     */
    @Test fun theSwitcherHasCategoriesWhenLiveTvStartsOnHome() {
        launch()
        waitFor("Continue Watching")
        // Continue Watching: three titles to resume, a next episode, then the live channels.
        press("down", "right", "right", "right", "right", "center")
        waitFor("CH +")
        press("back", "down")
        waitForTag("switcher")
        press("left")
        waitForTag("switcher.category.news")
        waitForTag("switcher.category.reeltinee:favorites")
    }

    /**
     * A lineup longer than a page (reeltinee-android issue 113): the switcher showed the pages
     * Channels had loaded and never asked for more.
     */
    @Test fun theSwitcherPagesOnPastTheChannelsLoaded() {
        // Forty channels, twelve a page.
        openChannels { putExtra("longRows", true); putExtra("guidePage", 12) }
        press("center")
        waitForTag("player")
        press("back", "down")
        waitForTag("switcher")
        repeat(30) { press("down") }
        waitForTag("switcher.channel.ch-valley~4")
    }
}
