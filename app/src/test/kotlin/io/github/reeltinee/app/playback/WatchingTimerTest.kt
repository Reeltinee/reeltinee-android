package io.github.reeltinee.app.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchingTimerTest {
    @Test fun bothPlaybackModesPromptAtFourHoursWithoutInput() {
        val start = 100L
        val timer = WatchingTimer(start)
        for (live in listOf(true, false)) {
            assertFalse(timer.shouldPrompt(start + WatchingTimer.IDLE_MS - 1, live))
            assertTrue(timer.shouldPrompt(start + WatchingTimer.IDLE_MS, live))
        }
    }

    @Test fun onlyOnDemandPromptsAfterThreeEpisodesAutomaticallyStart() {
        val timer = WatchingTimer(0)
        repeat(2) { timer.episodeAutoPlayed() }
        assertFalse(timer.shouldPrompt(0, live = false))
        timer.episodeAutoPlayed()
        assertTrue(timer.shouldPrompt(0, live = false))
        assertFalse(timer.shouldPrompt(0, live = true))
    }

    @Test fun inputResetsElapsedTimeAndConsecutiveEpisodes() {
        val timer = WatchingTimer(0)
        repeat(3) { timer.episodeAutoPlayed() }
        val inputAt = WatchingTimer.IDLE_MS
        timer.input(inputAt)
        assertFalse(timer.shouldPrompt(inputAt, live = false))
        assertFalse(timer.shouldPrompt(inputAt + WatchingTimer.IDLE_MS - 1, live = true))
        assertTrue(timer.shouldPrompt(inputAt + WatchingTimer.IDLE_MS, live = true))
    }
}
