package io.github.reeltinee.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app on a TV, driven the way a viewer drives it: with the remote's D-pad,
 * against the demo catalog (debug builds only; nothing leaves the device).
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

    /** D-pad flows: a TV's. On a phone the touch flows run instead (PhoneFlowTest). */
    @Before fun tvOnly() {
        assumeFalse("a phone", io.github.reeltinee.app.ui.isPhone(instrumentation.targetContext))
    }

    @After fun close() {
        scenario?.close()
    }

    /** Waits for [text]; on a timeout the failure carries what the screen showed, to see why. */
    private fun waitFor(text: String, ms: Long = 15_000) {
        try {
            compose.waitUntilAtLeastOneExists(hasText(text, substring = true), ms)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            // One line: the instrumentation report keeps only a few lines of a failure.
            val seen = runCatching {
                compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }, useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).mapNotNull { n ->
                        val c = n.config
                        val t = c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }
                        val f = c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused) == true
                        when { t != null && f -> "[$t]*"; t != null -> t; f -> "*focus*"; else -> null }
                    }.joinToString(" | ")
            }.getOrDefault("(no tree)")
            throw AssertionError("'$text' never showed. Screen: $seen", e)
        }
    }

    private fun poster(grid: String, title: String) = compose.waitUntilAtLeastOneExists(
        hasContentDescription(title) and hasAnyAncestor(hasTestTag(grid)), 15_000,
    )

    private fun tag(name: String) = compose.waitUntilAtLeastOneExists(hasTestTag(name), 15_000)

    private fun focused(name: String) = compose.waitUntilAtLeastOneExists(hasTestTag(name) and isFocused(), 15_000)

    private fun home() {
        waitFor("The Evening Report", 20_000)
        focused("tile.live")
    }

    private fun livePart(name: String) {
        home()
        device.executeShellCommand("input keyevent --longpress KEYCODE_DPAD_CENTER")
        compose.waitUntilAtLeastOneExists(hasText("Channels") and isFocused(), 10_000)
        // The menu opens on Channels. Use the actual list, including optional parts.
        repeat(4) {
            if (compose.onAllNodes(hasText(name) and isFocused()).fetchSemanticsNodes().isNotEmpty()) {
                press("center")
                return
            }
            press("down")
        }
        error("Couldn't reach $name from the Live TV tile")
    }

    private fun openSports() = livePart("Sports")

    private fun openMovies() {
        home()
        press("down")
        focused("tile.movies")
        press("center")
        tag("library.grid")
        waitFor("A lighthouse keeper's last winter")
    }

    private fun openSaved() {
        home()
        press("down", "right", "right")
        focused("tile.saved")
        press("center")
        tag("favorites.grid")
        waitFor("One last summer at the drive-in")
    }

    private fun openContinue() {
        home()
        press("right", "center")
        tag("continue.grid")
        waitFor("A lighthouse keeper's last winter")
    }

    private fun startLive() {
        home()
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        tag("player")
        tag("live.label")
        waitFor("Harbor 4 News")
    }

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

    @Test fun continueWatchingMovesThePanelAndEndsWithTheNextEpisode() {
        launch()
        openContinue()
        press("right")
        waitFor("Two sisters, one borrowed truck")
        press("right")
        check(focusedLabel().contains("Blue River"))
        press("left", "left", "down")
        check(focusedLabel().contains("Harbor Lights"))
        waitFor("High Tide")
        val last = focusedLabel()
        press("down")
        assertEquals(last, focusedLabel())
    }

    @Test fun suggestionsKeepTheMembersOrderAndReasons() {
        launch { putExtra("catalog", "reasons") }
        home()
        press("right", "right", "center")
        tag("suggestions.list")
        waitFor("New movie")
        // Cross each row in turn. A duplicate gets the first reason in the person's order.
        val rows = listOf(
            listOf("The Ninth Signal, New movie", "The Night Shift Diner, New episode",
                "Saltmarsh, Because you watched The Long Light", "Starfall Drive-In, Holiday Classics"),
            listOf("The Long Light, Holiday Classics", "Blue River, Holiday Classics",
                "The Quiet Year, Trending", "Harbor Lights, Trending"),
            listOf("Marigold Lane, Start S1 E1 · ★ 8.5", "Lighthouse Stories, Collection",
                "Night Shift, Collection", "A Kite for Clara, Top rated"),
        )
        for ((index, row) in rows.withIndex()) {
            val forward = index % 2 == 0
            if (index > 0) press("down")
            for ((column, entry) in (if (forward) row else row.reversed()).withIndex()) {
                if (column > 0) press(if (forward) "right" else "left")
                assertEquals(entry, focusedDescription())
            }
        }
        for (gone in listOf("Pick up", "On now", "Up next", "Recently added", "Favourite", "Trending series", "My Library")) {
            check(compose.onAllNodes(hasText(gone)).fetchSemanticsNodes().isEmpty()) { "$gone is in Suggestions" }
        }
    }

    private fun openTheGuide() {
        launch()
        home()
        press("center")
        tag("guide-clock")
        waitFor("All channels")
        waitFor("Hold OK to record")
        check(focusedText().contains("The Evening Report"))
    }

    /** The bar's day and times over the grid: "Today · 8:00 PM – 10:00 PM". */
    private fun barLabel(): String =
        compose.onNode(hasTestTag("guide-day")).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    private fun focusedDescription(): String {
        compose.waitUntilAtLeastOneExists(isFocused(), 5_000)
        return compose.onNode(isFocused()).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
    }

    /** Up from the first row reaches the bar; › pages two hours on, ‹ back, and Down returns to the grid. */
    @Test fun theBarPagesTheGuideTwoHoursAtATime() {
        openTheGuide()
        val before = barLabel()
        check(before.startsWith("Today · ")) { "the bar reads '$before'" }
        press("up")
        assertEquals("Earlier", focusedDescription())
        press("right")
        assertEquals("Later", focusedDescription())
        press("center")
        val after = barLabel()
        // The next two hours: this page starts where the last one ended.
        check(after != before && after.substringAfter(" · ").substringBefore(" – ") == before.substringAfter(" – ")) {
            "'$before' paged to '$after'"
        }
        press("left", "center")
        assertEquals(before, barLabel())
        press("down")
        check(focusedDescription() !in setOf("Earlier", "Later")) { "Down stayed on the bar" }
        waitFor("min left")
    }

    @Test fun guidePlaysAChannelAndBrowsesBeforeTuning() {
        openTheGuide()
        press("down", "center")
        tag("live.label")
        waitFor("Northside Sports")
        press("center")
        focused("switcher.channel.ch-northside")
        press("down", "center")
        compose.waitUntilDoesNotExist(hasTestTag("switcher"), 5_000)
        waitFor("Cinema Classics")
        compose.waitUntil(5_000) { Demo.playback.starts.lastOrNull()?.second == "ch-cinema" }
        val before = Demo.playback.starts.size
        press("up")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Match of the Week", substring = true), 5_000)
        assertEquals(before, Demo.playback.starts.size)
        press("center")
        tag("live.label")
        waitFor("Northside Sports")
    }

    @Test fun theGuideRecordsAProgramStillToCome() {
        openTheGuide()
        press("down")
        waitFor("min left")
        // The next program on that channel; OK opens the Record dialog, on Record.
        press("right")
        waitFor("starts in")
        press("center")
        waitFor("Record new episodes")
        press("center")
        // Recorded: the dialog now offers to cancel it.
        press("center")
        waitFor("Cancel recording")
        waitFor("Recording scheduled")
        // It asks first, on Keep: two stray presses lose nothing.
        press("center")
        waitFor("won't be recorded")
        press("center")
        waitFor("OK for the recording")
        // The confirmation starts on Keep. Cancel recording is beside it.
        press("center", "center")
        waitFor("won't be recorded")
        press("right", "center")
        waitFor("OK to record")
    }

    /** What's on now records too, and the strip under the grid says how. */
    @Test fun theGuideSaysHoldToRecordWhatsOnNow() {
        openTheGuide()
        waitFor("Hold OK to record")
        device.executeShellCommand("input keyevent --longpress KEYCODE_DPAD_CENTER")
        waitFor("Record new episodes")
        waitFor("Watch now")
        press("back")
    }

    @Test fun aMovieOpensAndPlaysFromItsDetail() {
        openStarfall()
        press("center")
        tag("player")
        waitFor("Starfall Drive-In")
        waitFor("2022 · Comedy")
        waitFor("1:34:00")
    }

    @Test fun tilesOpenOnSelectNotOnFocus() {
        launch()
        home()
        press("down", "right")
        focused("tile.shows")
        tag("tile.continue")
        compose.waitUntilDoesNotExist(hasTestTag("library.grid"), 5_000)
        press("center")
        tag("library.grid")
        poster("library.grid", "Harbor Lights")
        compose.waitUntilDoesNotExist(hasTestTag("tile.continue"), 5_000)
    }

    @Test fun recordingsPlayFromLiveTv() {
        launch()
        livePart("Recordings")
        waitFor("Tidewater Live", 20_000)
        // The demo profile can manage rules, so its first stop below the tab is Recording rules.
        waitFor("Recording rules")
        compose.waitUntilAtLeastOneExists(hasText("Recordings") and isFocused(), 10_000)
        device.pressDPadDown()
        compose.waitUntilAtLeastOneExists(hasText("Recording rules") and isFocused(), 10_000)
        device.pressDPadDown()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Tidewater Live") and isFocused(), 10_000)
        device.pressDPadCenter()
        tag("player")
        waitFor("Tidewater Live")
        waitFor("1:41:00")
    }

    @Test fun dpadSeekMovesThePosition() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("25:0")
        // Back hides the controls; Left then seeks back 10 s, as in Media3's player.
        press("back", "left")
        waitFor("24:5")
    }

    private fun pauseLive() {
        startLive()
        // The label hides only once playback is running. A pause while tuning can be undone by startup.
        compose.waitUntilDoesNotExist(hasTestTag("live.label"), 15_000)
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
        tag("player.controls")
        waitFor("Jump to live", 20_000)
    }

    @Test fun liveShowsJumpToLiveWhenBehind() {
        launch()
        pauseLive()
    }

    @Test fun backLeavesAPausedMovie() {
        launch()
        openContinue()
        press("center")
        tag("player")
        waitFor("32:")
        pauseOnPlayPause()
        press("back", "back")
        tag("continue.grid")
        check(focusedLabel().contains("The Long Light"))
    }

    /** Focus can sit on the player itself with the controls up: OK still pauses. */
    @Test fun okPausesWhenFocusIsOnThePlayerItself() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("25:0")
        compose.waitUntilAtLeastOneExists(androidx.compose.ui.test.hasContentDescription("Pause"), 10_000)
        compose.onNode(androidx.compose.ui.test.hasTestTag("player")).requestFocus()
        press("center")
        compose.waitUntilAtLeastOneExists(androidx.compose.ui.test.hasContentDescription("Play"), 5_000)
    }

    @Test fun backFromThePlayerReturnsToTheCard() {
        launch()
        openContinue()
        press("right")
        waitFor("Two sisters, one borrowed truck")
        press("center")
        tag("player")
        waitFor("Northbound")
        press("back", "back")
        tag("continue.grid")
        check(focusedLabel().contains("Northbound"))
        press("center")
        tag("player")
        waitFor("Northbound")
    }

    @Test fun backLeavesPausedLiveTv() {
        launch()
        pauseLive()
        press("back", "back")
        focused("tile.live")
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        tag("live.label")
        waitFor("Harbor 4 News")
    }

    @Test fun thePanelListsReeltineePreferredFirst() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("25:0")
        // Play/pause has focus; Right twice reaches Subtitles past forward 30 s.
        press("right", "right", "center")
        compose.waitUntilAtLeastOneExists(androidx.compose.ui.test.hasTestTag("panel-subtitles-0"), 10_000)
        compose.onNode(androidx.compose.ui.test.hasTestTag("panel-subtitles-0")).assert(hasText("Reeltinee Preferred", substring = true))
        compose.onNode(androidx.compose.ui.test.hasTestTag("panel-subtitles-1")).assert(hasText("Off", substring = true))
    }

    @Test fun pairingSignsTheTvIn() {
        launch { putExtra("signedOut", true); putExtra("pairPolls", 2) }
        waitFor("RLTN-4823")
        home()
    }

    @Test fun firstRunAsksForTheServer() {
        launch { putExtra("noServer", true) }
        waitFor("Server address")
        waitFor("Type the address")
    }

    @Test fun backReturnsFromTitleToTheWallThenItsTile() {
        launch()
        openMovies()
        press("center")
        focused("title.play")
        press("back")
        tag("library.grid")
        press("back")
        focused("tile.movies")
    }

    @Test fun continueWatchingOnTheHomeScreenOpensThePlayerWhereItStopped() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light")
        }
        waitFor("The Long Light")
        waitFor("25:0")
    }

    /** Auto-skip: playing into the intro skips it with "Skipped intro"; OK is Undo, and the intro then plays. */
    @Test fun anIntroAutoSkipsAndOkUndoesIt() {
        launch {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("reeltinee://play?ref=demo-intro&t=0&title=Intro")
        }
        // The intro starts 7 s in; the notice shows once the skip has landed.
        waitFor("Skipped intro", 30_000)
        // With the controls up (a seek's buffering keeps them a while), OK is theirs: Back hides them.
        if (runCatching { compose.waitUntilAtLeastOneExists(hasText("Undo  ·  OK"), 1_500) }.isFailure) press("back")
        waitFor("Undo  ·  OK", 3_000)
        press("center")
        // Back at the intro's start: not skipped again, so the Skip intro button offers it instead.
        waitFor("Skip intro", 10_000)
        Thread.sleep(2_000)
        check(compose.onAllNodes(hasText("Skipped intro", substring = true)).fetchSemanticsNodes().isEmpty()) { "the intro skipped again after Undo" }
        check(compose.onAllNodes(hasText("Skip intro", substring = true)).fetchSemanticsNodes().isNotEmpty()) { "Undo didn't go back into the intro" }
    }

    /** The text of the focused card or control, merged as TalkBack reads it. */
    private fun focusedText(): String {
        compose.waitUntilAtLeastOneExists(isFocused(), 5_000)
        val n = compose.onNode(isFocused()).fetchSemanticsNode()
        return n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
    }

    private val film = "reeltinee://play?ref=m-long-light&t=1500000&title=The%20Long%20Light"

    @Test fun homeHasTwoTileRowsAndASeparateHeader() {
        launch()
        home()
        fun bounds(tag: String) = compose.onNode(hasTestTag(tag)).fetchSemanticsNode().boundsInRoot
        val top = listOf("live", "continue", "suggestions").map { bounds("tile.$it") }
        val bottom = listOf("movies", "shows", "saved", "search").map { bounds("tile.$it") }
        for (row in listOf(top, bottom)) {
            for ((a, b) in row.zipWithNext()) check(a.right < b.left && a.top == b.top)
        }
        check(top.first().bottom < bottom.first().top)
        check(bounds("topbar.person").right < bounds("topbar.Settings").left)
        check(bounds("topbar.Settings").bottom < top.first().top)
        for (gone in listOf("Sports", "Library", "My Library")) {
            check(compose.onAllNodes(hasText(gone)).fetchSemanticsNodes().isEmpty())
        }
    }

    private fun posterCount(grid: String, count: Int) {
        val poster = hasAnyAncestor(hasTestTag(grid)) and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.ContentDescription,
        )
        compose.waitUntil(10_000) { compose.onAllNodes(poster).fetchSemanticsNodes().size == count }
    }

    @Test fun savedOpensEveryMovieAndShowAndSwitchesToChannels() {
        launch()
        openSaved()
        posterCount("favorites.grid", 9)
        poster("favorites.grid", "The Ninth Signal")
        poster("favorites.grid", "Harbor Lights")
        press("up", "right", "center")
        tag("favorites.channels")
        waitFor("Harbor 4 News")
        compose.waitUntilDoesNotExist(hasTestTag("favorites.grid"), 5_000)
        press("back")
        focused("tile.saved")
    }

    /** The focused node's words: its text, else what it's read out as (a poster). */
    private fun focusedLabel(): String {
        compose.waitUntilAtLeastOneExists(isFocused(), 5_000)
        val c = compose.onNode(isFocused()).fetchSemanticsNode().config
        return (c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }.orEmpty() + " " +
            c.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().joinToString()).trim()
    }

    private fun removeFromSaved() {
        focused("title.play")
        compose.onNode(hasTestTag("title.save")).assert(hasText("Saved"))
        press("right", "center")
        compose.waitUntilAtLeastOneExists(hasTestTag("title.save") and hasText("Save"), 5_000)
        press("back")
    }

    @Test fun moviesSavedFilterFollowsATitlePageAfterBack() {
        launch()
        openMovies()
        compose.onNode(hasTestTag("library.filter")).requestFocus()
        press("center")
        waitFor("Saved only")
        compose.onNode(hasText("Saved only")).performClick()
        posterCount("library.grid", 7)
        for ((title, left) in listOf("The Long Light" to 6, "Saltmarsh" to 5)) {
            compose.onNode(hasContentDescription(title) and hasAnyAncestor(hasTestTag("library.grid"))).requestFocus()
            press("center")
            removeFromSaved()
            posterCount("library.grid", left)
        }
    }

    @Test fun backToSavedKeepsItsPlace() {
        launch()
        openSaved()
        press("right", "right")
        val opened = focusedLabel()
        check(opened.contains("The Quiet Year"))
        press("center")
        focused("title.play")
        press("back")
        tag("favorites.grid")
        check(compose.onAllNodes(hasText("Loading…")).fetchSemanticsNodes().isEmpty())
        assertEquals(opened, focusedLabel())
        press("center")
        removeFromSaved()
        posterCount("favorites.grid", 8)
        compose.waitUntilDoesNotExist(hasContentDescription("The Quiet Year") and hasAnyAncestor(hasTestTag("favorites.grid")), 5_000)
    }

    @Test fun aCollectionOpensFromSuggestionsWithItsDetailsAndTitles() {
        launch()
        home()
        press("right", "right", "center")
        tag("suggestions.list")
        val match = hasContentDescription("Lighthouse Stories", substring = true) and hasAnyAncestor(hasTestTag("suggestions.list"))
        compose.onNode(hasTestTag("suggestions.list")).performScrollToNode(match)
        compose.onNode(match).requestFocus()
        press("center")
        tag("collection.grid")
        waitFor("Lighthouse Stories")
        waitFor("3 titles")
        waitFor("Every lighthouse stories title on this server, in order.")
        poster("collection.grid", "Saltmarsh")
        press("back")
        tag("suggestions.list")
    }

    /** No Reeltinee wordmark or mark over the picture, controls up or hidden. */
    @Test fun noReeltineeMarkDuringPlayback() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitFor("25:0")
        fun noMark(moment: String) {
            val mark = hasText("Reeltinee", substring = true, ignoreCase = true).or(hasContentDescription("Reeltinee", substring = true, ignoreCase = true))
            // The merged tree, as TalkBack reads it: the tabs under the player are hidden from it.
            val found = compose.onAllNodes(mark).fetchSemanticsNodes().map { it.config }
            check(found.isEmpty()) { "a Reeltinee mark shows during playback ($moment): $found" }
        }
        noMark("controls up")
        // The controls hide themselves while it plays; the player stays.
        compose.waitUntilDoesNotExist(hasContentDescription("Pause"), 15_000)
        check(compose.onAllNodes(hasTestTag("player")).fetchSemanticsNodes().isNotEmpty()) { "the player closed" }
        noMark("controls hidden")
    }

    /** Pauses the player from its play/pause button, up to three tries; see forwardSkipsThirtySeconds. */
    private fun pauseOnPlayPause() {
        val play = hasContentDescription("Play")
        val pauseFocused = hasContentDescription("Pause") and isFocused()
        fun exists(m: androidx.compose.ui.test.SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        repeat(3) {
            // The controls hid themselves: Down brings them back with focus on play/pause.
            if (!exists(play) && !exists(hasContentDescription("Pause"))) press("down")
            runCatching { compose.waitUntilAtLeastOneExists(pauseFocused, 10_000) }
            if (exists(pauseFocused)) {
                press("center")
                if (runCatching { compose.waitUntilAtLeastOneExists(play, 3_000) }.isSuccess) {
                    // Held, not a pause the player undid as it started.
                    Thread.sleep(500)
                    if (exists(play)) return
                }
            }
        }
        compose.waitUntilAtLeastOneExists(play, 1_000)
    }

    @Test fun forwardSkipsThirtySeconds() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitFor("25:0")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Forward 30 seconds"), 5_000)
        // Pause at 25:0x on play/pause, so the clock holds still; Up then puts focus on the seek bar.
        // Before the stream plays the button already says Play, and on a busy emulator OK can land
        // before focus reaches the button (or after the controls hid, when it only shows them):
        // wait for a playing player with focus on Pause, press, and check that the pause held.
        pauseOnPlayPause()
        press("up")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Seek bar") and isFocused(), 5_000)
        // On the seek bar Left and Right seek. Back 10, back 10, forward, in quick succession,
        // add up (the demo clip is 30 s long, so a lone +30 s would run off its end):
        // -20 +30 lands 10 s on; a forward skip of 10 s would land 10 s back, on 24:5x.
        for (k in listOf(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT)) {
            instrumentation.sendKeyDownUpSync(k)
        }
        // Paused at 25:0x (or 25:10 on a slow TV): +10 net lands on 25:1x or 25:2x.
        val landed = androidx.compose.ui.test.SemanticsMatcher("the clock on 25:1x or 25:2x") { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { Regex("^25:[12][0-9]$").matches(it.text) }
        }
        compose.waitUntilAtLeastOneExists(landed, 5_000)
        // Settled there, not passing through.
        Thread.sleep(1_000)
        compose.waitUntilAtLeastOneExists(landed, 1_000)
    }

    /** Audio starts with Reeltinee Preferred, as Subtitles does. */
    @Test fun theAudioListStartsWithReeltineePreferredToo() {
        launch { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(film) }
        waitFor("25:0")
        // Play/pause has focus; past forward 30 s and Subtitles, Audio.
        press("right", "right", "right", "center")
        // The panel opens on Audio's first row, focused.
        compose.waitUntilAtLeastOneExists(hasTestTag("panel-audio-0") and isFocused(), 10_000)
        compose.onNode(hasTestTag("panel-audio-0")).assert(hasText("Reeltinee Preferred", substring = true))
        // The first row under the Audio heading.
        val heading = compose.onAllNodes(hasText("Audio"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val first = compose.onNode(hasTestTag("panel-audio-0")).fetchSemanticsNode().boundsInRoot
        check(first.top >= heading.bottom) { "Reeltinee Preferred is above the Audio heading" }
        for (n in compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("an audio row") {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("panel-audio-") == true
        }).fetchSemanticsNodes()) {
            check(n.boundsInRoot.top >= first.top) { "an audio track is listed above Reeltinee Preferred" }
        }
    }

    /**
     * Sports: the live games on the person's channels; Down from the chips lands on
     * the first game, whose score, stats and channels fill the panel, and Select plays its first channel.
     */
    @Test fun sportsShowsTheLiveGamesAndPlaysAGamesChannel() {
        launch()
        openSports()
        waitFor("Live now · 4 games on your channels")
        waitFor("Started ")
        waitFor("No score: no data source covers this league")
        // Down from Live TV's chips reaches Sports' chips, Down again the game under the chip; Left the first.
        press("down", "down")
        waitFor("Watch on your channels")
        waitFor("24 – 17")
        waitFor("Total yards")
        press("center")
        tag("live.label")
    }

    /**
     * Team logos and Finals (as on Apple TV): badges draw the server's logo,
     * a team whose logo the server can't get (the demo's Rattlers, a 404) keeps its letters, and the Finals
     * row under the games plays a final from its start on the channel that kept it.
     */
    @Test fun sportsShowsLogosAndAFinalPlaysFromTheStart() {
        launch()
        openSports()
        waitFor("Live now · 4 games on your channels")
        // The badges are inside the cards' merged nodes: look in the unmerged tree.
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Ridgeback Foxes") and hasTestTag("team-logo"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Mesa Rattlers") and hasTestTag("team-letters"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        check(compose.onAllNodes(hasContentDescription("Mesa Rattlers") and hasTestTag("team-logo"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) { "the Rattlers' missing logo drew" }
        // Down: the chips, the two rows of live games, Later today, then Finals, most recent first.
        press("down", "down", "down", "down", "down")
        waitFor("Finals")
        waitFor("Start over on")
        waitFor("No replay on your channels")
        waitFor("Start over")
        check(focusedText().contains("Final/OT")) { "Down to Finals focused '${focusedText()}'" }
        press("center")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Forward 30 seconds"), 15_000)
    }

    /** Hide scores (the switch right of the chips) hides every score at once, with a hold-to-reveal pill on each game. */
    @Test fun hideScoresHidesTheScoresAndSelectRevealsNothing() {
        launch()
        openSports()
        waitFor("Live now · 4 games on your channels")
        waitFor("24 – 17")
        press("down")
        repeat(9) { if (!focusedLabel().contains("Hide scores")) press("right") }
        check(focusedLabel().contains("Hide scores"))
        press("center")
        waitFor("Score hidden · hold to reveal")
        check(compose.onAllNodes(hasText("24 – 17", substring = true)).fetchSemanticsNodes().isEmpty()) { "a score shows with Hide scores on" }
        // And back on, for the tests after this one.
        press("center")
        waitFor("24 – 17")
    }

    @Test fun channelsKeepsSavedAndRecentAheadOfTheCategories() {
        launch()
        livePart("Channels")
        val ids = listOf("reeltinee:recent", "reeltinee:favorites", "reeltinee:yours", "all")
        val tops = ids.map {
            val tag = "channels.category.$it"
            tag(tag)
            compose.onNode(hasTestTag(tag)).fetchSemanticsNode().boundsInRoot.top
        }
        check(tops.zipWithNext().all { (a, b) -> a < b })
        compose.onNode(hasTestTag("channels.category.reeltinee:favorites")).requestFocus()
        press("center")
        focused("channels.channel.ch-harbor")
        waitFor("Garden & Home")
    }

    private fun openStarfall() {
        launch()
        openMovies()
        press("right", "right", "center")
        focused("title.play")
        tag("title-logo")
    }

    /**
     * A title page: logo art as its title, one primary button with Save beside it, a row of
     * round cast photos the remote reaches (directors first), then More like this.
     */
    @Test fun aTitlePageShowsItsLogoPrimaryButtonCastAndMoreLikeThis() {
        openStarfall()
        compose.waitUntilAtLeastOneExists(hasTestTag("title-logo"), 10_000)
        compose.onNode(hasTestTag("title-logo")).assert(hasContentDescription("Starfall Drive-In"))
        // The primary button has focus, Saved beside it.
        check(focusedText().contains("Play")) { "the primary button isn't focused: '${focusedText()}'" }
        waitFor("Saved")
        check(compose.onAllNodes(hasText("My list", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty()) { "My list is on the page" }
        press("down")
        waitFor("More like this")
        press("down")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Ana Ruiz, Director"), 10_000)
        val cast = listOf("Ana Ruiz, Director", "Sam Okafor, Mara's brother", "Lena Marsh, Mara", "Theo Brandt, The keeper")
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().joinToString()
        check(focused in cast) { "Down from the buttons focused '$focused', not a cast photo" }
        val director = compose.onNode(hasContentDescription("Ana Ruiz, Director")).fetchSemanticsNode().boundsInRoot
        val actor = compose.onNode(hasContentDescription("Sam Okafor, Mara's brother")).fetchSemanticsNode().boundsInRoot
        check(director.left < actor.left) { "the director isn't first" }
    }

    @Test fun aShowPageListsSeasonsAboveEpisodesAndSelectPlaysOne() {
        launch()
        home()
        press("down", "right", "center")
        tag("library.grid")
        waitFor("A harbor town's long summer")
        press("center")
        waitFor("Resume from 18:00 · S1 · E2", 20_000)
        focused("title.play")
        press("down")
        check(focusedLabel().contains("Season 1"))
        waitFor("Season 2")
        press("down")
        check(focusedLabel().contains("Pilot"))
        check(focusedLabel().contains("45 min"))
        press("center")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Forward 30 seconds"), 15_000)
    }
}
