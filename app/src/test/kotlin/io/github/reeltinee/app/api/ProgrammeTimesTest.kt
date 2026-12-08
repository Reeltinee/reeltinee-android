package io.github.reeltinee.app.api

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Instant

class ProgrammeTimesTest {
    private val text = """{"start":"2026-11-29T00:00:00Z","stop":"2026-11-29T01:00:00-06:00","title":"News"}"""

    @Test fun timesParseAndTheRawStringsGoBackAsSent() {
        val p = ReeltineeClient.json.decodeFromString<Programme>(text)
        assertEquals(Instant.parse("2026-11-29T00:00:00Z"), p.startAt)
        assertEquals(Instant.parse("2026-11-29T07:00:00Z"), p.stopAt)
        val out = ReeltineeClient.json.encodeToString(p)
        // The parsed times are cached, not fields: only the server's strings are written.
        assertFalse(out.contains("startAt") || out.contains("start_at") || out.contains("stop_at"))
        assertEquals(p, ReeltineeClient.json.decodeFromString<Programme>(out))
        assertEquals("2026-11-29T01:00:00-06:00", ReeltineeClient.json.decodeFromString<Programme>(out).stop)
    }

    @Test fun anUnreadableTimeIsTheEpoch() {
        val p = Programme(start = "soon", stop = "", title = "News")
        assertEquals(Instant.EPOCH, p.startAt)
        assertEquals(Instant.EPOCH, p.stopAt)
        assertEquals(p.copy(start = "2026-11-29T00:00:00Z").startAt, Instant.parse("2026-11-29T00:00:00Z"))
    }
}
