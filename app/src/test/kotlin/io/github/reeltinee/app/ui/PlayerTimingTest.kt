package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.nowNextRefreshMs
import io.github.reeltinee.app.ui.screens.uniqueKeys
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class PlayerTimingTest {
    private val now = Instant.parse("2026-12-08T20:00:00Z")

    @Test fun nowAndNextIsAskedAgainJustAfterTheProgramEnds() {
        assertEquals(5 * 60_000L + 1_000, nowNextRefreshMs(now.plusSeconds(300), now))
    }

    @Test fun theWaitIsKeptBetweenHalfAMinuteAndFifteen() {
        assertEquals(30_000L, nowNextRefreshMs(now.plusSeconds(5), now))
        assertEquals(30_000L, nowNextRefreshMs(now.minusSeconds(600), now))
        assertEquals(15 * 60_000L, nowNextRefreshMs(now.plusSeconds(7_200), now))
        assertEquals(15 * 60_000L, nowNextRefreshMs(null, now))
    }

    @Test fun repeatedRowKeysAreMadeUnique() {
        assertEquals(listOf("p-a", "p-b", "p-a~2", "p-a~3"), uniqueKeys(listOf("p-a", "p-b", "p-a", "p-a")))
        assertEquals(emptyList<String>(), uniqueKeys(emptyList()))
    }
}
