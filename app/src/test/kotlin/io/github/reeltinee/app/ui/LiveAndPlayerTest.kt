package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.DvrInfo
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.ui.screens.at
import io.github.reeltinee.app.ui.screens.matchingRecordings
import io.github.reeltinee.app.ui.screens.dvrFor
import io.github.reeltinee.app.ui.screens.liveParts
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Permissions
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.ui.screens.guideFallbackTitle
import io.github.reeltinee.app.ui.screens.liveLabelText
import io.github.reeltinee.app.ui.screens.channelFailureReason
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Unit tests for Live TV permissions, channels without guide data, live watching label formatting,
 * and the phone small player's lifecycle, cover-pause, episode continuation, and corner math.
 */
class LiveAndPlayerTest {
    private val now = Instant.parse("2026-12-12T01:10:00Z")

    @Test fun viewingSurvivesEveryRestrictionOnRecording() {
        val allowed = DvrInfo(enabled = true, canRecord = true, series = true, stop = true)
        val permission = Permissions(record = true)
        for (viewer in listOf(
            dvrFor(allowed, kids = true, permission),
            dvrFor(allowed, kids = false, Permissions(record = false)),
            dvrFor(allowed.copy(enabled = false), kids = false, permission),
            dvrFor(allowed.copy(canRecord = false), kids = false, permission),
            dvrFor(DvrInfo(), kids = false, permission),
        )) {
            assertEquals(viewer.enabled, "Recordings" in liveParts(sports = true, recordings = viewer.enabled))
            assertFalse(viewer.canRecord)
            assertFalse(viewer.series)
            assertFalse(viewer.stop)
            assertFalse(viewer.mayChange(canDelete = true))
        }
    }

    @Test fun managingAlsoRequiresTheServersPermissionForThatRecording() {
        val server = DvrInfo(enabled = true, canRecord = true, series = true, stop = true)
        for (permission in listOf(null, Permissions(record = true))) {
            val dvr = dvrFor(server, kids = false, permission)
            assertTrue(dvr.canRecord && dvr.stop && dvr.series)
            assertTrue(dvr.mayChange(canDelete = true))
            assertFalse(dvr.mayChange(canDelete = false))
            assertFalse(dvr.mayChange(canDelete = null))
        }
    }

    @Test fun channelWithoutGuideDataShowsAndPlaysByName() {
        val ch = Channel(ref = "ch-local", title = "Harbor Community TV", number = 42.0)
        assertEquals("Harbor Community TV", guideFallbackTitle(ch))

        val label = liveLabelText(ch, nowNext = null, now = now, nextTime = "")
        assertEquals("42 Harbor Community TV", label.channelLine)
        assertEquals("Harbor Community TV", label.programTitle)
        assertNull(label.progress)
        assertEquals("Live", label.footerLine)
    }

    @Test fun searchOnlyReturnsPlayableRecordingsListedForThisProfile() {
        val recording = Recording("1", "rec1", title = "The Late Show", canDelete = false, positionMs = 5000)
        val scheduled = recording.copy(id = "2", item = null, state = "scheduled")
        val results = matchingRecordings(listOf(recording, scheduled), " late ")
        assertEquals("rec1", results.single().ref)
        assertEquals(5000L, results.single().positionMs)
        assertTrue(matchingRecordings(listOf(recording), "sports").isEmpty())
    }

    @Test fun finalFailureShowsTheServerReasonAsASentence() {
        assertEquals("No stream available.", channelFailureReason("  no stream available  "))
        assertEquals("The tuner stopped.", channelFailureReason("The tuner stopped…"))
        assertEquals("Try again later!", channelFailureReason("Try again later!"))
        assertEquals("This channel is unavailable.", channelFailureReason(null))
    }

    @Test fun liveLabelFormatsCurrentAndNextProgramWithProgress() {
        val ch = Channel(ref = "ch-harbor", title = "Harbor 4 News", number = 4.0)
        val cur = Programme("2026-12-12T01:00:00Z", "2026-12-12T02:00:00Z", "The Evening Report")
        val next = Programme("2026-12-12T02:00:00Z", "2026-12-12T02:30:00Z", "Late Headlines")
        val row = NowNext(ch, now = cur, next = next)
        assertEquals(cur, row.at(now).now)
        assertEquals(next, row.at(cur.stopAt).now)
        assertNull(row.at(next.stopAt).now)
        val label = liveLabelText(ch, row, now, "20:00")
        assertEquals("4 Harbor 4 News", label.channelLine)
        assertEquals("The Evening Report", label.programTitle)
        assertNotNull(label.progress)
        assertEquals(10f / 60f, label.progress!!, 0.01f)
        assertTrue(label.footerLine.contains("50 min left"))
        assertTrue(label.footerLine.contains("Next at 20:00: Late Headlines"))
    }

    @Test fun miniPlayerNeverPlaysTwoSoundsAndPausesWhenCovered() {
        val released = mutableListOf<PlayerController>()
        val paused = mutableListOf<PlayerController>()
        val resumed = mutableListOf<PlayerController>()
        var playing = true
        val mini = MiniPlayerState(
            releaseController = { released += it },
            wantsPlayback = { playing },
            resumeController = { resumed += it },
            pauseController = { paused += it },
            parkController = {},
            unparkController = {},
            playTitleOn = { _, _ -> },
        )
        val c1 = mockk<PlayerController>(relaxed = true)
        val c2 = mockk<PlayerController>(relaxed = true)
        val p1 = Play.Title("m1", "Movie One", null, 0)
        val p2 = Play.Title("m2", "Movie Two", null, 0)

        mini.adopt(p1, c1)
        assertTrue(mini.active)

        // Covering the small player (profile picker, trailer, sheet) pauses it.
        mini.pauseForCover()
        assertEquals(listOf(c1), paused)
        assertTrue(mini.pausedByCover)
        mini.pauseForCover()
        mini.resumeAfterCover()
        mini.resumeAfterCover()
        assertEquals(listOf(c1), resumed)
        playing = false
        mini.pauseForCover()
        mini.resumeAfterCover()
        assertFalse(mini.pausedByCover)
        assertEquals(listOf(c1), paused)
        assertEquals(listOf(c1), resumed)

        // Opening a different player stops and releases the old one so two sounds never play.
        mini.onNewPlayerOpening(p2)
        assertEquals(listOf(c1), released)
        assertFalse(mini.active)

        // Adopting a new controller and expanding hands back the same controller without releasing.
        mini.adopt(p2, c2)
        val expanded = mini.beginExpand()
        assertEquals(p2, expanded)
        assertFalse(mini.active)
        assertSame(c2, mini.claimExpanded(p2))
        assertEquals(listOf(c1), released)
    }

    @Test fun miniPlayerKeepsTheArchiveOrRecordingUntilTheLiveEdge() {
        val mini = MiniPlayerState()
        val c = mockk<PlayerController>(relaxed = true)
        val channel = Channel("a", title = "A")
        val lineup = listOf(channel, Channel("b", title = "B"))
        val archive = Play.Catchup(channel, Programme("start", "stop", "News"), lineup)
        val recording = Play.Live(channel, lineup, recording = Recording("id", item = "item", title = "News", state = "recording"))
        for (mode in listOf(archive, recording)) {
            mini.adopt(mode, c)
            assertEquals(mode, mini.beginExpand())
            assertSame(c, mini.claimExpanded(mode))
            mini.adopt(mode, c)
            mini.jumpToLive()
            assertEquals(Play.Live(channel, lineup), mini.play)
        }
        io.mockk.verify(exactly = 2) { c.play(io.github.reeltinee.app.playback.Source.Live(channel)) }
    }

    @Test fun miniPlayerContinuesNextEpisodeInsideSmallPlayer() {
        val played = mutableListOf<Play.Title>()
        val saved = mutableListOf<String>()
        val mini = MiniPlayerState(
            releaseController = {},
            pauseController = {},
            parkController = {},
            unparkController = {},
            playTitleOn = { _, t -> played += t },
            saveWatching = { title, _ -> saved += title.ref },
        )
        val c = mockk<PlayerController>(relaxed = true)
        val ep1 = Play.Title("ep1", "Pilot", "Harbor Lights", 0, episode = true)
        val ep2 = Play.Title("ep2", "High Tide", "Harbor Lights", 0, episode = true)

        mini.adopt(ep1, c)
        mini.advanceToEpisode(ep2)

        assertTrue(mini.active)
        assertEquals(ep2, mini.play)
        assertEquals(listOf(ep2), played)
        mini.onBackground(false)
        mini.stop()
        // Minimize, advance, park, close.
        assertEquals(listOf("ep1", "ep1", "ep2", "ep2"), saved)
    }

    @Test fun miniPlayerRequiresBothForegroundAndAnUncoveredProfileToResume() {
        val controller = mockk<PlayerController>(relaxed = true)
        io.mockk.every { controller.parked } returns true
        val mini = MiniPlayerState(wantsPlayback = { false })
        mini.adopt(Play.Title("m1", "The Long Light", null, 0), controller)
        mini.onBackground(inPip = false)
        // The idle check has just opened the picker. Its Compose effect has not run yet.
        mini.onForeground(coveredNow = true)
        io.mockk.verify(exactly = 0) { controller.unpark(any()) }
        mini.pauseForCover()
        mini.onBackground(inPip = false)
        mini.resumeAfterCover()
        io.mockk.verify(exactly = 0) { controller.unpark(any()) }
        mini.onForeground(coveredNow = false)
        io.mockk.verify(exactly = 1) { controller.unpark(false) }
    }

    @Test fun miniPlayerStopsLiveOnBackgroundUnlessInPipAndParksTitles() {
        val released = mutableListOf<PlayerController>()
        val parked = mutableListOf<PlayerController>()
        val mini = MiniPlayerState(
            releaseController = { released += it },
            pauseController = {},
            parkController = { parked += it },
            unparkController = {},
            playTitleOn = { _, _ -> },
        )
        val liveController = mockk<PlayerController>(relaxed = true)
        val livePlay = Play.Live(Channel("ch-harbor", title = "Harbor 4 News"), emptyList())

        mini.adopt(livePlay, liveController)
        // Entering system PiP keeps live playback running.
        mini.onBackground(inPip = true)
        assertTrue(mini.active)
        assertTrue(released.isEmpty())

        // Going to background without system PiP stops the live stream and frees the tuner.
        mini.onBackground(inPip = false)
        assertFalse(mini.active)
        assertEquals(listOf(liveController), released)

        // A minimized movie parks instead of releasing on background.
        val titleController = mockk<PlayerController>(relaxed = true)
        mini.adopt(Play.Title("m1", "The Long Light", null, 0), titleController)
        mini.onBackground(inPip = false)
        assertTrue(mini.active)
        assertEquals(listOf(titleController), parked)
    }

    @Test fun miniCornerMathSnapsToAllFourCornersAndDismissesOffSide() {
        assertEquals(MiniCornerMath.TOP_LEFT, MiniCornerMath.chooseCorner(10f, 40f, 172f, 97f, 412f, 915f))
        assertEquals(MiniCornerMath.TOP_RIGHT, MiniCornerMath.chooseCorner(230f, 40f, 172f, 97f, 412f, 915f))
        assertEquals(MiniCornerMath.BOTTOM_LEFT, MiniCornerMath.chooseCorner(10f, 700f, 172f, 97f, 412f, 915f))
        assertEquals(MiniCornerMath.BOTTOM_RIGHT, MiniCornerMath.chooseCorner(230f, 700f, 172f, 97f, 412f, 915f))

        assertTrue(MiniCornerMath.shouldDismiss(-90f, 172f, 412f))
        assertTrue(MiniCornerMath.shouldDismiss(330f, 172f, 412f))
        assertFalse(MiniCornerMath.shouldDismiss(120f, 172f, 412f))
    }
}
