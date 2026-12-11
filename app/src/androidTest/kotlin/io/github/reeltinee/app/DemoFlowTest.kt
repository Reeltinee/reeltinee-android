package io.github.reeltinee.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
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

    /** The Sports tab comes once the server answered that it has the sports view (the demo has). */
    private fun waitForSportsTab() {
        compose.waitUntilAtLeastOneExists(hasText("Sports"), 15_000)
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

    @Test fun downFromTheHomeTabLandsOnContinueWatchingAndRightMovesTheBackdrop() {
        launch()
        waitFor("Continue Watching")
        // Down lands on the first card (The Long Light); Right moves to the second, whose story leads.
        press("down")
        waitFor("A lighthouse keeper's last winter")
        press("right")
        waitFor("Two sisters, one borrowed truck")
        // Right never leaves the row: past its last card focus stays in Continue Watching.
        press("right", "right", "right", "right", "right", "right", "right", "right")
        waitFor("LIVE ·")
    }

    /**
     * Home's rows in the owner's order (2026-12-01; Because you watched last, 2026-12-08; Games on now after
     * Your channels; the channel and trending rows after Continue Watching, 2026-12-10), labels in American
     * English, Start a series after the unfinished ones, and none of the rows Home leaves out.
     */
    @Test fun homeHasTheOwnersRowsInOrder() {
        launch()
        waitFor("Continue Watching")
        // The channel rows are in once the now-and-nexts have come.
        waitFor("LIVE ·")
        // Down moves a row at a time: from the tabs to Continue Watching, the channel and trending rows,
        // Unfinished series, then Your channels and the rows after it, in order.
        press("down")
        for (row in NEW_ROWS + "Unfinished series") {
            press("down")
            waitFor(row)
        }
        // Start a series follows the unfinished ones: the row's caption names the focused card.
        var start = false
        repeat(5) {
            if (!start) {
                press("right")
                start = compose.onAllNodes(hasText("Start S1 E1 · ★ 8.5", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        check(start) { "Start S1 E1 · ★ 8.5 never showed along Unfinished series" }
        for (row in listOf("Your channels", "Games on now", "Favorites", "Top rated you haven't seen", "New films", "New episodes", "Because you watched The Long Light")) {
            press("down")
            waitFor(row)
        }
        for (gone in listOf("Pick up", "On now", "Up next", "Recently added", "Favourite", "Trending series")) {
            check(compose.onAllNodes(hasText(gone, substring = true)).fetchSemanticsNodes().isEmpty()) { "$gone is on Home" }
        }
    }

    /**
     * Opens Live TV's guide with focus on the first channel's program on now: tabs open on OK,
     * the Guide chip next to Channels, then Down through the category chips and the bar's ‹.
     */
    private fun openTheGuide() {
        launch()
        waitFor("Continue Watching")
        openGuide()
        // From the Guide chip: the category chips, the bar, then row 0.
        press("down", "down", "down")
        waitFor("min left")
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

    @Test fun guidePlaysAChannelLiveAndZaps() {
        openTheGuide()
        press("down")
        waitFor("min left")
        press("center")
        waitFor("CH +")
        // Down opens the channel switcher over the picture while the controls are hidden; Select
        // switches to the channel under Northside Sports, and Right closes the list.
        press("back", "down")
        compose.waitUntilAtLeastOneExists(hasTestTag("switcher"), 5_000)
        press("down", "center", "right")
        compose.waitUntilDoesNotExist(hasTestTag("switcher"), 5_000)
        waitFor("Cinema Classics")
    }

    /** Live TV opens on its channels screen (Fjord parity, section A); the Guide chip is next to Channels. */
    private fun openGuide() {
        // Tabs open on OK; Channels | Guide | Recordings sits above Live TV.
        press("right", "center")
        waitFor("CATEGORIES")
        press("down", "right", "center")
        waitFor("All channels")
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
        press("back")
    }

    @Test fun aFilmOpensAndPlaysFromItsDetail() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        press("right", "right", "right", "center")
        waitFor("Trending now")
        // Down past Library's Films | Shows chips to the first poster: Trending now's Starfall Drive-In.
        press("down", "down", "center")
        waitFor("Mark watched")
        press("center")
        // The player's controls: the title and the time left.
        waitFor("Starfall Drive-In")
        // The detail line and the total time under the bar.
        waitFor("2022 · Comedy")
        waitFor("1:34:00")
    }

    @Test fun tabsOpenOnSelectNotOnFocus() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        // Passing along the bar leaves Home in place; OK opens the tab.
        press("right", "right", "right")
        waitFor("Continue Watching")
        press("center")
        waitFor("Films")
    }

    @Test fun recordingsPlayFromLiveTv() {
        launch()
        waitFor("Continue Watching")
        press("right", "center")
        waitFor("CATEGORIES")
        // Down lands on the selected chip (Channels); Right twice then OK opens Recordings.
        press("down", "right", "right", "center")
        waitFor("Tidewater Live", 20_000)
        press("down", "center")
        // The player's controls (the tabs under it are hidden from the test): the title and the total time.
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

    @Test fun liveShowsJumpToLiveWhenBehind() {
        launch()
        waitFor("Continue Watching")
        // Continue Watching: three titles to resume, a next episode, then the live channels.
        press("down", "right", "right", "right", "right", "center")
        waitFor("LIVE")
        waitFor("CH +")
        // Pause live: the picture falls behind the edge, and Jump to live appears.
        press("center")
        waitFor("Jump to live", 20_000)
    }

    /** On a real TV box Back did nothing once a film was paused. */
    @Test fun backLeavesAPausedFilm() {
        launch()
        waitFor("Continue Watching")
        // The first card resumes The Long Light.
        press("down", "center")
        waitFor("The Long Light")
        // Pause with OK on play/pause: the controls stay.
        press("center")
        waitFor("The Long Light")
        // Back hides the controls, Back again leaves the player.
        press("back", "back")
        waitFor("Continue Watching")
    }

    /** On the TV box focus sat on the player itself with the controls up, and OK did nothing. */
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

    /** Back from the player lands on the card it was opened from, not the first tab. */
    @Test fun backFromThePlayerReturnsToTheCard() {
        launch()
        waitFor("Continue Watching")
        press("down", "right", "right", "right", "right", "center")
        waitFor("CH +")
        press("back", "back")
        waitFor("Continue Watching")
        // OK on the same card opens the same channel again.
        press("center")
        waitFor("CH +")
    }

    /** The same on live TV: paused, Back still leaves. */
    @Test fun backLeavesPausedLiveTv() {
        launch()
        waitFor("Continue Watching")
        press("down", "right", "right", "right", "right", "center")
        waitFor("CH +")
        press("center")
        waitFor("Jump to live", 20_000)
        press("back", "back")
        waitFor("Continue Watching")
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
        waitFor("Continue Watching", 20_000)
    }

    @Test fun firstRunAsksForTheServer() {
        launch { putExtra("noServer", true) }
        waitFor("Server address")
        waitFor("Type the address")
    }

    @Test fun backReturnsToTheTabsThenHome() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        press("right", "right", "right", "center")
        waitFor("Trending now")
        press("down", "back", "back")
        waitFor("Continue Watching")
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

    /** The tabs, left to right: Home, Live TV, Sports (a server with the sports view), Library, Search, then the Settings gear (owner decision). */
    @Test fun tabsAreHomeLiveTvLibrarySearchAndASettingsGear() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        val tabs = listOf(
            hasText("Home") to "Home", hasText("Live TV") to "Live TV", hasText("Sports") to "Sports", hasText("Library") to "Library",
            hasContentDescription("Search") to "Search", hasContentDescription("Settings") to "Settings",
        ).map { (matcher, name) ->
            val nodes = compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
            check(nodes.size == 1) { "expected one $name tab, found ${nodes.size}" }
            name to nodes.single().boundsInRoot
        }
        val row = tabs.first().second
        for ((name, b) in tabs) check(kotlin.math.abs(b.center.y - row.center.y) < row.height) { "$name is not on the tab row" }
        assertEquals(listOf("Home", "Live TV", "Sports", "Library", "Search", "Settings"), tabs.sortedBy { it.second.left }.map { it.first })
        // Search and Settings are icons; the gear is the last tab.
        check(compose.onAllNodes(hasText("Settings"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) { "Settings is a label, not a gear" }
    }

    /**
     * Because you watched follows New episodes and is Home's last row (owner, 2026-12-08): Down from
     * New episodes reaches its first poster, and Down from there goes nowhere.
     */
    @Test fun becauseYouWatchedIsTheLastHomeRow() {
        launch()
        waitFor("Continue Watching")
        // The live cards (and so Your channels) are in once the now-and-nexts have come.
        waitFor("LIVE ·")
        // Continue Watching, the channel and trending rows, Unfinished series, Your channels, Games on now, Favorites,
        // Top rated, New films, then New episodes, a row at a time: Games on now comes in with the sports answer, after Home's.
        press("down", "down", "down", "down", "down", "down")
        for (row in listOf("Your channels", "Games on now", "Favorites", "Top rated you haven't seen", "New films", "New episodes")) {
            press("down")
            waitFor(row)
        }
        // Down keeps to the same place across the screen, and Games on now's wider cards move it along a poster or
        // two, so any of a row's posters will do: New episodes' are the demo's three series.
        val poster = focusedText()
        check(listOf("Marigold Lane", "Harbor Lights", "The Night Shift Diner").any { poster.contains(it) }) {
            "Down to New episodes focused '$poster', not one of its posters"
        }
        press("down")
        waitFor("Because you watched The Long Light")
        val because = focusedText()
        // The demo's Because you watched row: Saltmarsh, The Quiet Year, A Kite for Clara, Starfall Drive-In.
        check(listOf("Saltmarsh", "The Quiet Year", "A Kite for Clara", "Starfall Drive-In").any { because.contains(it) }) {
            "Down from New episodes focused '$because', not one of Because you watched's posters"
        }
        press("down", "down", "down")
        val after = focusedText()
        check(after == because) { "Down from Because you watched moved focus to '$after': a row follows it" }
    }

    /** No Reeltinee wordmark or mark over the picture, controls up or hidden (owner decision). */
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

    /** Forward skips 30 s on the remote, and the controls offer "Forward 30 seconds" (owner decision). */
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
        // wait for a playing player with focus on Pause, press, and check that the pause held (issue 26).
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

    /** Audio starts with Reeltinee Preferred, as Subtitles does (owner decision). */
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
     * Sports (owner, 2026-12-08): the live games on the person's channels; Down from the chips lands on
     * the first game, whose score, stats and channels fill the panel, and Select plays its first channel.
     */
    @Test fun sportsShowsTheLiveGamesAndPlaysAGamesChannel() {
        launch()
        waitFor("Continue Watching")
        // Games on now is below the first screen of Home: homeHasTheOwnersNineRows walks down to it.
        waitForSportsTab()
        press("right", "right", "center")
        waitFor("Live now · 4 games on your channels")
        waitFor("Later today")
        waitFor("Started ")
        waitFor("No score: no data source covers this league")
        // Down from the tabs reaches the chips, Down again the first game.
        press("down", "down")
        waitFor("Watch on your channels")
        waitFor("24 – 17")
        waitFor("Total yards")
        press("center")
        waitFor("CH +")
    }

    /** Hide scores (the switch right of the chips) hides every score at once, with a hold-to-reveal pill on each game. */
    @Test fun hideScoresHidesTheScoresAndSelectRevealsNothing() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        press("right", "right", "center")
        waitFor("Live now · 4 games on your channels")
        waitFor("24 – 17")
        // Down to the chips, then Right past Live now, My teams, the four sports and All teams… to the switch.
        press("down", "right", "right", "right", "right", "right", "right", "right", "center")
        waitFor("Score hidden · hold to reveal")
        check(compose.onAllNodes(hasText("24 – 17", substring = true)).fetchSemanticsNodes().isEmpty()) { "a score shows with Hide scores on" }
        // And back on, for the tests after this one.
        press("center")
        waitFor("24 – 17")
    }

    /** The tops of [labels] on screen, in order: each shown one below the one before it. */
    private fun checkTopToBottom(labels: List<String>) {
        val tops = labels.mapNotNull { l ->
            compose.onAllNodes(hasText(l), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let { l to it.boundsInRoot.top }
        }
        for ((a, b) in tops.zipWithNext()) check(a.second < b.second) { "${a.first} is not above ${b.first}: $tops" }
    }

    /**
     * The channel and trending rows (issue 176, owner 2026-12-10) come straight after Continue Watching, in
     * order: Recent channels, Favorite channels (logo tiles, named for TalkBack), Trending movies and Trending
     * shows, then Unfinished series (Ready for you would follow them; the demo has none).
     */
    @Test fun homeShowsTheChannelAndTrendingRowsUnderContinueWatching() {
        launch()
        waitFor("Continue Watching")
        waitFor("LIVE ·")
        press("down")
        checkTopToBottom(listOf("Continue Watching") + NEW_ROWS)
        press("down")
        waitFor("Recent channels")
        press("down")
        waitFor("Favorite channels")
        // A favorite channel's tile: the demo's favorites are Harbor 4 News, Coastline Weather and Garden & Home.
        val tile = compose.onNode(isFocused()).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().joinToString()
        check(listOf("Harbor 4 News", "Coastline Weather", "Garden & Home").any { tile.contains(it) }) { "Down to Favorite channels focused '$tile'" }
        press("down")
        waitFor("Trending movies")
        press("down")
        waitFor("Trending shows")
        checkTopToBottom(NEW_ROWS + "Unfinished series")
        val show = focusedText()
        check(listOf("Harbor Lights", "Marigold Lane", "The Night Shift Diner").any { show.contains(it) }) { "Down to Trending shows focused '$show'" }
        press("down")
        waitFor("Unfinished series")
    }

    /** Library's Films tab, then its first poster's title page (Trending now's Starfall Drive-In). */
    private fun openFirstFilm() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        press("right", "right", "right", "center")
        waitFor("Trending now")
        press("down", "down", "center")
        waitFor("Mark watched")
    }

    /**
     * A title page (issue 176): logo art as its title, one primary button with Favorite beside it, a row of
     * round cast photos the remote reaches (directors first), then More like this.
     */
    @Test fun aTitlePageShowsItsLogoPrimaryButtonCastAndMoreLikeThis() {
        openFirstFilm()
        compose.waitUntilAtLeastOneExists(hasTestTag("title-logo"), 10_000)
        compose.onNode(hasTestTag("title-logo")).assert(hasContentDescription("Starfall Drive-In"))
        // The primary button has focus, Favorite beside it ("My List" is the app's Favorite).
        check(focusedText().contains("Play")) { "the primary button isn't focused: '${focusedText()}'" }
        waitFor("Favorite")
        check(compose.onAllNodes(hasText("My list", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty()) { "My list is on the page" }
        // Down reaches the cast: round photos named with their roles, the director first.
        press("down")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Ana Ruiz, Director"), 10_000)
        val cast = listOf("Ana Ruiz, Director", "Sam Okafor, Mara's brother", "Lena Marsh, Mara", "Theo Brandt, The keeper")
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().joinToString()
        check(focused in cast) { "Down from the buttons focused '$focused', not a cast photo" }
        val director = compose.onNode(hasContentDescription("Ana Ruiz, Director")).fetchSemanticsNode().boundsInRoot
        val actor = compose.onNode(hasContentDescription("Sam Okafor, Mara's brother")).fetchSemanticsNode().boundsInRoot
        check(director.left < actor.left) { "the director isn't first" }
        press("down")
        waitFor("More like this")
    }

    /**
     * A show's page (issue 176): seasons down the left, the season's episodes on the right with their facts,
     * "Resume S1 · E2" as the primary button (the demo's Harbor Lights is part-way through), and Select on an
     * episode plays it.
     */
    @Test fun aShowPageListsSeasonsLeftAndEpisodesRightAndSelectPlaysOne() {
        launch()
        waitFor("Continue Watching")
        waitForSportsTab()
        press("right", "right", "right", "center")
        waitFor("Trending now")
        // Down to the Films | Shows chips, Right and OK to Shows, then Down to Trending now's first show.
        press("down", "right", "center")
        waitFor("The Night Shift Diner")
        press("down", "center")
        waitFor("Resume S1 · E2", 20_000)
        waitFor("Season 1")
        waitFor("Pilot")
        waitFor("45 min")
        val season = compose.onAllNodes(hasText("Season 1"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val episode = compose.onAllNodes(hasText("Pilot"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        check(season.right <= episode.left) { "the seasons aren't left of the episodes: $season, $episode" }
        check(compose.onAllNodes(hasText("Season 2"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top > season.top) {
            "the seasons aren't one under another"
        }
        // Down from the buttons into the panes; Right from the seasons to the episodes.
        press("down")
        if (!focusedText().contains("Pilot")) press("right")
        check(focusedText().contains("Pilot")) { "the first episode isn't focused: '${focusedText()}'" }
        press("center")
        compose.waitUntilAtLeastOneExists(hasContentDescription("Forward 30 seconds"), 15_000)
    }

    private companion object {
        /** The channel and trending rows' headings, in their default order. */
        val NEW_ROWS = listOf("Recent channels", "Favorite channels", "Trending movies", "Trending shows")
    }
}
