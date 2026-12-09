package io.github.reeltinee.app.api

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Start over: the guide's flag, the request while the program is on, and the ticket. */
class StartOverTest {
    private val now = Instant.parse("2026-12-08T20:30:00Z")
    private val onNow = Programme(start = "2026-12-08T20:00:00Z", stop = "2026-12-08T21:00:00Z", title = "News", startOver = true)

    @Test fun startsOverOnlyWhereTheGuideSaysSoWhileItIsOn() {
        assertTrue(onNow.canStartOver(now))
        assertFalse(onNow.canStartOver(Instant.parse("2026-12-08T21:00:00Z")))
        assertFalse(onNow.copy(startOver = null).canStartOver(now))
        assertFalse(onNow.canStartOver(Instant.parse("2026-12-08T20:02:00Z")))
        assertTrue(onNow.canStartOver(Instant.parse("2026-12-08T20:02:30Z")))
    }

    @Test fun theRequestSaysStartOverOnlyWhileTheProgramIsOn() {
        val on = ReeltineeClient.json.encodeToString(CatchupRequest.of(onNow, now))
        assertTrue(on, on.contains("\"start_over\":true"))
        val ended = ReeltineeClient.json.encodeToString(CatchupRequest.of(onNow, Instant.parse("2026-12-08T21:05:00Z")))
        assertFalse(ended, ended.contains("start_over"))
    }

    @Test fun theTicketCarriesWhatHasAired() {
        val t = ReeltineeClient.json.decodeFromString<Ticket>(
            """{"id":"t1","method":"transcode","url":"/u","live":false,"duration_ms":3600000,"start_over":true,"aired_ms":1710000}""",
        )
        assertEquals(true, t.startOver)
        assertEquals(1_710_000L, t.airedMs)
        val p = ReeltineeClient.json.decodeFromString<Programme>(
            """{"start":"2026-12-08T20:00:00Z","stop":"2026-12-08T21:00:00Z","title":"News","start_over":true}""",
        )
        assertEquals(true, p.startOver)
    }
}
