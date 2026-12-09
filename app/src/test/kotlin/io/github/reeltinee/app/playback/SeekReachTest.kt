package io.github.reeltinee.app.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekReachTest {
    @Test fun aSeekWaitsUntilThePlaylistIsASecondPastTheTarget() {
        assertFalse(SeekReach.reached(8_000, 30_000))
        assertFalse(SeekReach.reached(30_999, 30_000))
        assertTrue(SeekReach.reached(31_000, 30_000))
        assertTrue(SeekReach.reached(600_000, 30_000))
    }

    @Test fun anUnknownEndDoesntHoldTheSeek() {
        assertTrue(SeekReach.reached(null, 30_000))
    }
}
