package io.github.reeltinee.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekHoldTest {
    @Test fun aPlayingVideoIsHeldShownPlayingThenPlaysOn() {
        val hold = SeekHold()
        assertTrue("a playing video pauses when the seek asks the server", hold.begin(playing = true))
        assertTrue(hold.active)
        assertTrue("the held picture shows as playing", hold.shownPlaying(false))
        assertTrue("it plays on once the jump lands", hold.land())
        assertFalse(hold.active)
        assertFalse("after the hold the player says", hold.shownPlaying(false))
    }

    @Test fun aVideoTheViewerPausedStaysPaused() {
        val hold = SeekHold()
        assertFalse("nothing to pause", hold.begin(playing = false))
        assertFalse("it shows as paused", hold.shownPlaying(false))
        assertFalse("it doesn't play when the jump lands", hold.land())
    }

    @Test fun aSeekDuringAHoldKeepsIt() {
        val hold = SeekHold()
        hold.begin(playing = true)
        // The player is paused now, so the second seek sees it paused.
        assertFalse("no second pause", hold.begin(playing = false))
        assertTrue(hold.shownPlaying(false))
        assertTrue("it was playing before the first seek", hold.land())
    }

    @Test fun playPauseDuringTheHoldDecidesHowItEnds() {
        val hold = SeekHold()
        hold.begin(playing = true)
        hold.toggle()
        assertTrue("still held", hold.active)
        assertFalse(hold.shownPlaying(false))
        assertFalse("stays paused after the jump", hold.land())

        hold.begin(playing = false)
        hold.toggle()
        assertTrue(hold.shownPlaying(false))
        assertTrue("plays after the jump", hold.land())
    }

    @Test fun aLostPlayIsNotParked() {
        val hold = SeekHold()
        hold.begin(playing = true)
        // The reconnect reads the hold's intent before it drops it.
        assertTrue("a reconnect plays on", hold.resume)
        hold.drop()
        assertFalse(hold.active)
        assertFalse(hold.land())
        assertTrue(hold.shownPlaying(true))
        hold.toggle()
        assertFalse("a toggle outside a hold changes nothing", hold.active)
    }

    @Test fun aHeldSeekRereadsAfterAboutOneAndAHalfSeconds() {
        assertEquals(1_500L, SeekReach.REREAD_MS)
    }
}
