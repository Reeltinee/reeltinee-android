package io.github.reeltinee.app

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isEnabled
import org.junit.Assert.assertEquals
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

    private fun home() {
        waitFor("The Evening Report", 20_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("tile.movies"), 10_000)
    }

    private fun tapTag(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), 15_000)
        tapNode(compose.onNode(hasTestTag(tag), useUnmergedTree = true))
    }

    private fun waitForMovies() {
        compose.waitUntilAtLeastOneExists(hasTestTag("library.grid"), 15_000)
        waitFor("The Long Light")
        compose.waitUntilDoesNotExist(hasTestTag("tile.continue"), 5_000)
    }

    private fun channels() {
        tapTag("dock.live")
        compose.waitUntilAtLeastOneExists(hasTestTag("phone.channels"), 15_000)
        waitFor("The Evening Report")
    }

    private fun livePlayer() {
        compose.waitUntilAtLeastOneExists(hasTestTag("phone.live.watch"), 15_000)
        compose.waitUntilAtLeastOneExists(hasTestTag("live.action.leave"), 10_000)
    }

    /** A finger on the first node named [label] for TalkBack (the header's icons). */
    private fun tapLabel(label: String) = tapNode(compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).onFirst())

    private fun tapNode(node: SemanticsNodeInteraction) {
        node.performTouchInput { click() }
        compose.waitForIdle()
    }

    @Test fun theDockOpensPlacesOnATap() {
        launch()
        home()
        for (gone in listOf("Library", "Sports", "My Library")) {
            check(compose.onAllNodes(hasText(gone), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) { "'$gone' is a tab" }
        }
        tapTag("tile.movies")
        waitForMovies()
        tapTag("dock.shows")
        waitFor("Harbor Lights")
        tapTag("dock.live")
        compose.waitUntilAtLeastOneExists(hasTestTag("phone.channels"), 10_000)
        tapTag("dock.saved")
        compose.waitUntilAtLeastOneExists(hasTestTag("favorites.grid"), 10_000)
        compose.onNode(hasTestTag("favorites.grid")).performScrollToNode(hasText("The Ninth Signal"))
        waitFor("The Ninth Signal")
        tapTag("dock.search")
        waitFor("Movies, shows and channels")
        tapTag("dock.home")
        home()
        tapLabel("Settings")
        waitFor("Appearance")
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
        home()
        tapLabel("Settings")
        waitFor("Appearance")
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
        home()
        channels()
        tapTag("live.tab.Guide")
        compose.waitUntilAtLeastOneExists(hasTestTag("guide.screen"), 10_000)
        // Home can still contain the same title while the guide loads its rows.
        val program = hasText("The Evening Report") and hasAnyAncestor(hasTestTag("guide.screen"))
        compose.waitUntilAtLeastOneExists(program, 15_000)
        tapNode(compose.onNode(program, useUnmergedTree = true))
        waitFor("Record new episodes")
        tap("Record")
        waitFor("Recording scheduled")
        tap("Watch now")
        livePlayer()
    }

    private fun playFromHome() {
        tapTag("tile.live")
        livePlayer()
        compose.waitUntil(10_000) { Demo.playback.starts.isNotEmpty() }
    }

    private fun openGameFromLive() {
        launch()
        home()
        playFromHome()
        tapTag("place.tab.sports")
        waitFor("Ridgeback Foxes")
        compose.onAllNodes(hasText("Ridgeback Foxes"), useUnmergedTree = true).onFirst().performScrollTo()
        tap("Ridgeback Foxes")
        waitFor("Watch on your channels")
        tap("Northside Sports")
        val log = Demo.playback
        compose.waitUntil(10_000) { log.starts.size >= 2 }
        assertEquals(listOf("ch-harbor", "ch-northside"), log.starts.map { it.second })
        assertEquals(listOf(log.starts.first().first), log.stops)
    }

    private fun assertAllStopped(count: Int) {
        val log = Demo.playback
        compose.waitUntil(10_000) { log.stops.size >= count }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        assertEquals(count, log.starts.size)
        assertEquals(log.starts.map { it.first }, log.stops)
    }

    @Test fun leavingAGameDoesNotRestartTheFirstChannel() {
        openGameFromLive()
        tapTag("live.action.leave")
        home()
        assertAllStopped(2)
    }

    @Test fun minimizingAGameKeepsOnlyItsTicket() {
        openGameFromLive()
        tapTag("player.minimize")
        home()
        tapTag("mini.close")
        assertAllStopped(2)
    }

    @Test fun minimizeWaitsForTheLookupAndExpansionKeepsTheTicket() {
        launch()
        home()
        val gate = java.util.concurrent.CountDownLatch(1)
        Demo.playback.lookupGate = gate
        try {
            tapTag("tile.live")
            livePlayer()
            compose.onNode(hasTestTag("player.minimize")).assertIsNotEnabled()
            assertEquals(0, Demo.playback.starts.size)
        } finally {
            gate.countDown()
        }
        compose.waitUntilAtLeastOneExists(hasTestTag("player.minimize") and isEnabled(), 10_000)
        compose.waitUntil(10_000) { Demo.playback.starts.isNotEmpty() }
        tapTag("player.minimize")
        tapTag("mini.player")
        livePlayer()
        tapTag("live.action.leave")
        home()
        assertAllStopped(1)
    }

    @Test fun switchingSeparateSignInsStopsTheSmallPlayersTicket() {
        launch { putExtra("kids", "pin") }
        waitForLabel("Switch person, Sam watching")
        playFromHome()
        tapTag("player.minimize")
        waitForLabel("Switch person, Sam watching")
        tapLabel("Switch person, Sam watching")
        waitFor("Switch person")
        tap("Morgan")
        waitFor("Morgan's PIN")
        for (digit in "1234") tapTag("pin.$digit")
        waitForLabel("Switch person, Morgan watching")
        assertAllStopped(1)
    }

    @Test fun aTapOnAChannelPlaysItLive() {
        launch()
        home()
        channels()
        tapTag("phone.channel.ch-harbor")
        livePlayer()
    }

    /** Sports is a part of Live TV on a phone: a tap on a game opens its sheet, and a channel there plays it. */
    @Test fun sportsIsAPartOfLiveTvAndAGamesChannelPlays() {
        launch()
        home()
        channels()
        tapTag("live.tab.Sports")
        waitFor("For you, on every device")
        waitFor("Live now")
        tap("Harbor City Gulls")
        waitFor("Watch on your channels")
        waitFor("Total yards")
        tap("Northside Sports")
        livePlayer()
    }

    @Test fun homeClosesTheTitleSheetAndItsPlace() {
        launch()
        home()
        tapTag("dock.movies")
        waitForMovies()
        tapLabel("Saltmarsh")
        compose.waitUntilAtLeastOneExists(hasTestTag("title.play"), 10_000)
        tapTag("dock.home")
        home()
        compose.waitUntilDoesNotExist(hasTestTag("title.screen"), 5_000)
        compose.waitUntilDoesNotExist(hasTestTag("library.grid"), 5_000)
    }

    @Test fun aFilmOpensFromItsPosterAndPlaysFromItsDetail() {
        launch()
        home()
        tapTag("tile.movies")
        waitFor("Saltmarsh")
        tapLabel("Saltmarsh")
        tapTag("title.more")
        waitFor("Mark watched")
        tap("Close")
        tapTag("title.play")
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
        home()
    }

    private fun turnTo(orientation: Int) {
        scenario!!.onActivity { it.requestedOrientation = orientation }
        Thread.sleep(1500)
    }

    @Test fun turningKeepsTheSearchTextAndDialog() {
        launch()
        home()
        tapTag("dock.search")
        compose.onNode(hasTestTag("search.field")).performTextInput("salt")
        waitFor("Saltmarsh")
        turnTo(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        waitFor("salt")
        waitFor("Saltmarsh")
        androidx.test.uiautomator.UiDevice.getInstance(instrumentation).pressBack()
        tapTag("dock.movies")
        waitForMovies()
        tapTag("library.filter")
        waitFor("Saved only")
        turnTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        waitFor("Saved only")
    }

    @Test fun turningKeepsTheLivePlayerAndChannel() {
        launch()
        home()
        tapTag("tile.live")
        livePlayer()
        turnTo(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        livePlayer()
        waitFor("The Evening Report")
    }

    @Test fun turningThePhoneKeepsTheTabAndTheScreen() {
        launch()
        home()
        tapTag("tile.movies")
        waitForMovies()
        scenario!!.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        Thread.sleep(1500)
        waitForMovies()
        scenario!!.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(1500)
        waitForMovies()
    }
}
