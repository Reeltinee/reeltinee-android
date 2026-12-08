package io.github.reeltinee.app.playback

import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import io.github.reeltinee.app.api.ClientError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketException

/**
 * The verdicts. A load's HTTP status and body go through [Recovery.ofStatus] (Media3's
 * InvalidResponseCodeException needs a real Uri; the device test, PlayerControllerRecoveryTest,
 * throws real ones through the player); other load errors are Media3's own exceptions.
 */
class RecoveryTest {
    private fun httpError(status: Int, body: String = "") = Recovery.ofStatus(status, body.toByteArray())

    private fun ioError(code: Int, cause: IOException = SocketException("Connection reset")): PlaybackException =
        ExoPlaybackException.createForSource(cause, code)

    @Test fun aGoneOrDeadTicketsLoadErrorRecovers() {
        val gone = """{"error":{"code":"ticket_gone","message":"this playback session has ended; start it again"}}"""
        assertEquals(Recovery.Verdict.Gone, (httpError(410, gone)))
        for (status in listOf(500, 502, 503, 504)) assertEquals("$status", Recovery.Verdict.Gone, (httpError(status)))
    }

    @Test fun anOlderServers404IsLegacy() {
        assertEquals(Recovery.Verdict.Legacy, (httpError(404, """{"error":{"code":"not_found","message":"no such playback session"}}""")))
    }

    @Test fun aDeliberateEndCarriesTheServersMessage() {
        val ended = """{"error":{"code":"ticket_ended","message":"an admin stopped this play"}}"""
        assertEquals(Recovery.Verdict.Ended("an admin stopped this play"), (httpError(409, ended)))
        assertEquals(Recovery.Verdict.Other, (httpError(409, "conflict")))
    }

    @Test fun aRefusedLoadIsThePlaysOwnError() {
        for (status in listOf(400, 401, 403, 416)) assertEquals("$status", Recovery.Verdict.Other, (httpError(status)))
    }

    @Test fun aLostConnectionRecovers() {
        assertEquals(Recovery.Verdict.Gone, Recovery.of(ioError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
        assertEquals(Recovery.Verdict.Gone, Recovery.of(ioError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)))
        assertEquals(Recovery.Verdict.Gone, Recovery.of(ioError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)))
    }

    @Test fun decoderAndFormatErrorsDoNot() {
        assertEquals(Recovery.Verdict.Other, Recovery.of(ioError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)))
        assertEquals(Recovery.Verdict.Other, Recovery.of(ExoPlaybackException.createForUnexpected(RuntimeException("x"), PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertEquals(Recovery.Verdict.Other, Recovery.of(PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED)))
    }

    @Test fun ticketCallsFollowTheContract() {
        assertEquals(Recovery.Verdict.Gone, Recovery.of(ClientError.Server(410, "ticket_gone", "ended") as Throwable))
        assertEquals(Recovery.Verdict.Legacy, Recovery.of(ClientError.Server(404, "not_found", "no such playback session") as Throwable))
        assertEquals(Recovery.Verdict.Ended("your account started another play, so this one stopped"),
            Recovery.of(ClientError.Server(409, "ticket_ended", "your account started another play, so this one stopped") as Throwable))
    }

    @Test fun ticketCallBlipsAreMaybe() {
        assertEquals(Recovery.Verdict.Maybe, Recovery.of(ClientError.Server(502, "http", "Your server answered 502.") as Throwable))
        assertEquals(Recovery.Verdict.Maybe, Recovery.of(SocketException("Connection reset") as Throwable))
        assertEquals(Recovery.Verdict.Maybe, Recovery.of(ClientError.Busy(5) as Throwable))
        assertEquals(Recovery.Verdict.Other, Recovery.of(ClientError.Server(400, "bad_request", "no") as Throwable))
        assertEquals(Recovery.Verdict.Other, Recovery.of(ClientError.SignedOut() as Throwable))
    }

    @Test fun aBusyOrAbsentServerIsAskedAgain() {
        assertTrue(Recovery.retryableRequest(ClientError.Busy(10, "Your server is restarting. Trying again…")))
        assertTrue(Recovery.retryableRequest(ClientError.Server(502, "http", "Your server answered 502.")))
        assertTrue(Recovery.retryableRequest(java.net.ConnectException("refused")))
        assertFalse(Recovery.retryableRequest(ClientError.SignedOut()))
        assertFalse(Recovery.retryableRequest(ClientError.Server(404, "not_found", "No such title.")))
        assertFalse(Recovery.retryableRequest(ClientError.Server(403, "forbidden", "no")))
    }
}
