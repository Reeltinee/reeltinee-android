package io.github.reeltinee.app

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app on a phone, driven by touch against the demo catalog. On a phone or phone emulator
 * it is the phone app; on the Google TV emulator the debug extra `phone` gives the same touch
 * layout in a landscape window, so CI covers it on either.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PhoneFlowTest {
    // The v2 rule: under the old one a reply could resume the app's code on a network thread, and a
    // screen that changed there was sometimes never redrawn.
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val film = "reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light"

    private fun launch(configure: Intent.() -> Unit = {}) {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("demo", true)
            .putExtra("phone", true)
            .apply(configure)
        scenario = ActivityScenario.launch(intent)
    }

    @After fun close() {
        scenario?.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        scenario?.close()
    }

    private fun waitFor(text: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)

    private fun waitForLabel(label: String, ms: Long = 15_000) =
        compose.waitUntilAtLeastOneExists(hasContentDescription(label), ms)

    /** A finger on the first node showing [text]. */
    private fun tap(text: String) = tapNode(compose.onAllNodes(hasText(text), useUnmergedTree = true).onFirst())

    /**
     * Movies is up: its Favorites shelf heads it and Home's Continue Watching is gone. (Its later rows, such
     * as Trending now, sit below a landscape screen and aren't composed until scrolled to.)
     */
    private fun waitForMovies() {
        waitFor("Favorites")
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Continue Watching")).fetchSemanticsNodes().isEmpty() }
    }

    /** A finger on the first node named [label] for TalkBack (the header's icons). */
    private fun tapLabel(label: String) = tapNode(compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).onFirst())

    private fun tapNode(node: SemanticsNodeInteraction) {
        node.performTouchInput { click() }
        compose.waitForIdle()
    }

    /**
     * The phone's tabs: Home, Live TV, Movies and Shows along the
     * bottom; search, who's watching and the gear in the header.
     */
    @Test fun theTabsAreAlongTheBottomAndOpenOnATap() {
        launch()
        waitFor("Continue Watching")
        for (gone in listOf("Library", "Sports", "My Library")) {
            check(compose.onAllNodes(hasText(gone), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) { "'$gone' is a tab" }
        }
        tap("Movies")
        waitForMovies()
        tap("Shows")
        waitFor("Harbor Lights")
        tap("Live TV")
        waitFor("All channels")
        tapLabel("Search")
        waitFor("Films and shows")
        tapLabel("Settings")
        waitFor("Theme")
        // The version line is near the list's end; scroll down to it. The list is found by its tag:
        // a selector on one of its rows stops matching once that row scrolls away.
        compose.onNode(hasTestTag("settings.list"))
            .performScrollToNode(hasText("Reeltinee for Android ", substring = true))
        waitFor("Reeltinee for Android ")
    }

    /**
     * Settings › Languages: an ordered list of audio languages written back to the profile, the
     * subtitle choice, and the device's live delay and night mode.
     */
    @Test fun languagesAndPlaybackChoicesAreInSettings() {
        launch()
        waitFor("Continue Watching")
        tapLabel("Settings")
        waitFor("Theme")
        val list = compose.onNode(hasTestTag("settings.list"))
        // The languages load from the server, after the rest of the list is up.
        compose.waitUntil(15_000) { runCatching { list.performScrollToNode(hasTestTag("settings.languages.audio.add")) }.isSuccess }
        waitFor("1. English")
        tapNode(compose.onNode(hasTestTag("settings.languages.audio.add")))
        list.performScrollToNode(hasTestTag("settings.languages.audio.pick.spa"))
        tapNode(compose.onNode(hasTestTag("settings.languages.audio.pick.spa")))
        list.performScrollToNode(hasText("2. Spanish"))
        waitFor("2. Spanish")
        list.performScrollToNode(hasTestTag("settings.subtitles.on"))
        tapNode(compose.onNode(hasTestTag("settings.subtitles.on")))
        list.performScrollToNode(hasTestTag("settings.live-delay.20"))
        tapNode(compose.onNode(hasTestTag("settings.live-delay.20")))
        list.performScrollToNode(hasTestTag("settings.night-mode"))
        waitFor("Night mode")
        // The demo server took both saves: nothing went back, no error.
        list.performScrollToNode(hasText("2. Spanish"))
        waitFor("2. Spanish")
        check(compose.onAllNodes(hasText("Couldn't save your languages", substring = true)).fetchSemanticsNodes().isEmpty()) { "the save failed" }
        // Live delay is this device's: back to the live edge for the other tests.
        list.performScrollToNode(hasTestTag("settings.live-delay.0"))
        tapNode(compose.onNode(hasTestTag("settings.live-delay.0")))
        list.performScrollToNode(hasTestTag("settings.subtitles.auto"))
        tapNode(compose.onNode(hasTestTag("settings.subtitles.auto")))
    }

    /** A tap is all a phone has: the program's sheet says it can be recorded, and stays open to say it will be. */
    @Test fun aTapOnAProgramOnNowOffersWatchAndRecord() {
        launch()
        waitFor("Continue Watching")
        tap("Live TV")
        waitFor("The Evening Report")
        tap("The Evening Report")
        waitFor("Record new episodes")
        tap("Record")
        waitFor("Recording scheduled")
        tap("Watch now")
        waitForLabel("Channel up")
    }

    @Test fun aTapOnAChannelPlaysItLive() {
        launch()
        waitFor("Continue Watching")
        tap("Live TV")
        waitFor("The Evening Report")
        tapLabel("Harbor 4 News")
        waitForLabel("Channel up")
    }

    /** Sports is a part of Live TV on a phone: a tap on a game opens its sheet, and a channel there plays it. */
    @Test fun sportsIsAPartOfLiveTvAndAGamesChannelPlays() {
        launch()
        waitFor("Continue Watching")
        tap("Live TV")
        waitFor("All channels")
        // The part's chip, the topmost "Sports" (the guide's categories have one too).
        val chips = compose.onAllNodes(hasText("Sports"), useUnmergedTree = true)
        val top = chips.fetchSemanticsNodes().withIndex().minBy { it.value.boundsInRoot.top }.index
        tapNode(chips[top])
        waitFor("For you, on every device")
        waitFor("Live now")
        tap("Harbor City Gulls")
        waitFor("Watch on your channels")
        waitFor("Total yards")
        tap("Northside Sports")
        waitForLabel("Channel up")
    }

    @Test fun aFilmOpensFromItsPosterAndPlaysFromItsDetail() {
        launch()
        waitFor("Continue Watching")
        tap("Movies")
        waitFor("Saltmarsh")
        tap("Saltmarsh")
        waitFor("Mark watched")
        tap("Play")
        waitForLabel("Forward 30 seconds")
    }

    @Test fun aTapHidesAndShowsThePlayersControls() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitForLabel("Forward 30 seconds")
        tapNode(compose.onNode(hasTestTag("player")))
        compose.waitUntilDoesNotExist(hasContentDescription("Forward 30 seconds"), 5_000)
        tapNode(compose.onNode(hasTestTag("player")))
        waitForLabel("Forward 30 seconds", 5_000)
    }

    @Test fun theMenusOpenOnATap() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitForLabel("Subtitles")
        tapNode(compose.onNode(hasContentDescription("Subtitles")))
        compose.waitUntilAtLeastOneExists(hasTestTag("panel-subtitles-0"), 5_000)
        waitFor("Reeltinee Preferred")
    }

    /** Restart stream, in the player's options: the panel closes and the film plays again from where it was. */
    @Test fun restartStreamReopensTheFilm() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitForLabel("Settings")
        tapNode(compose.onNode(hasContentDescription("Settings")))
        compose.waitUntilAtLeastOneExists(hasTestTag("panel-list"), 5_000)
        compose.onNode(hasTestTag("panel-list")).performScrollToNode(hasTestTag("panel-stream-0"))
        tapNode(compose.onNode(hasTestTag("panel-stream-0")))
        compose.waitUntilDoesNotExist(hasTestTag("panel-stream-0"), 5_000)
        waitForLabel("Forward 30 seconds", 20_000)
    }

    @Test fun pairingSignsThePhoneIn() {
        launch { putExtra("signedOut", true); putExtra("pairPolls", 2) }
        waitFor("Approve in browser")
        waitFor("RLTN-4823")
        waitFor("Continue Watching", 20_000)
    }

    @Test fun turningThePhoneKeepsTheTabAndTheScreen() {
        launch()
        waitFor("Continue Watching")
        tap("Movies")
        waitForMovies()
        scenario!!.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        Thread.sleep(1500)
        waitForMovies()
        scenario!!.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(1500)
        waitForMovies()
    }
}
