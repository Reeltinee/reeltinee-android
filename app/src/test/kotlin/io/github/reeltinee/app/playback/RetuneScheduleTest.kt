package io.github.reeltinee.app.playback

import io.github.reeltinee.app.playback.RetuneSchedule.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetuneScheduleTest {
    /** Tries as fast as the schedule allows from [start]; the times each was made, until it gives up. */
    private fun run(s: RetuneSchedule, start: Long, hadPicture: Boolean): List<Long> {
        var now = start
        val made = mutableListOf<Long>()
        while (true) {
            when (val p = s.plan(now, hadPicture)) {
                Plan.GiveUp -> return made
                is Plan.After -> now += p.ms
            }
            s.record(now)
            made += now
        }
    }

    @Test fun triesAtOnceThenThreeFiveTenTwentyAndEveryThirtySeconds() {
        val made = run(RetuneSchedule(), 1_000, hadPicture = true)
        assertEquals(listOf(0L, 3_000, 8_000, 18_000, 38_000, 68_000, 98_000), made.take(7).map { it - 1_000 })
    }

    @Test fun givesUpFiveMinutesAfterTheTroubleBegan() {
        val made = run(RetuneSchedule(), 0, hadPicture = true)
        // The last try was planned inside the five minutes; the next plan gives up.
        assertEquals(308_000L, made.last())
        assertEquals(14, made.size)
    }

    @Test fun aPlayThatNeverShowedAPictureGetsAMinute() {
        val made = run(RetuneSchedule(), 0, hadPicture = false)
        assertEquals(listOf(0L, 3_000, 8_000, 18_000, 38_000, 68_000), made)
        assertEquals(Plan.GiveUp, RetuneSchedule().apply { plan(0, false); record(0) }.plan(60_000, false))
    }

    @Test fun aTryAskedForEarlyWaitsOutTheSpacing() {
        val s = RetuneSchedule()
        s.plan(0, true); s.record(0)
        assertEquals(Plan.After(3_000), s.plan(0, true))
        assertEquals(Plan.After(1_000), s.plan(2_000, true))
        assertEquals(Plan.After(0), s.plan(10_000, true))
    }

    @Test fun recoveringStartsTheScheduleOver() {
        val s = RetuneSchedule()
        run(s, 0, hadPicture = true)
        assertTrue(s.troubled)
        s.recovered()
        assertFalse(s.troubled)
        assertEquals(0, s.attempts)
        assertEquals(Plan.After(0), s.plan(1_000_000, true))
    }
}
