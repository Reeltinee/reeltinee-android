package io.github.reeltinee.app.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchNextTest {
    @Test fun keepsWhatWasStoppedPartWay() {
        assertTrue(WatchNext.worthKeeping(30 * 60_000L, 100 * 60_000L))
        assertTrue(WatchNext.worthKeeping(5 * 60_000L, 0))
    }

    @Test fun dropsBarelyStartedAndFinished() {
        assertFalse(WatchNext.worthKeeping(30_000, 100 * 60_000L))
        assertFalse(WatchNext.worthKeeping(96 * 60_000L, 100 * 60_000L))
    }
}
