package io.github.reeltinee.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import io.github.reeltinee.app.api.ApiErrorBody
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.ReeltineeClient
import java.io.IOException

/**
 * Which failures mean the server lost the ticket (it restarted, or the pod
 * moved), so a fresh ticket at the same place plays on; which mean it ended
 * the play on purpose; and which are the play's own (the server's client API, docs/client-api.md).
 */
@OptIn(UnstableApi::class)
object Recovery {
    /** The server doesn't know the ticket (a restart): ask for a new one, with backoff. */
    const val TICKET_GONE = "ticket_gone"
    /** The server ended the ticket on purpose (a newer play, an admin, access): show why, and stop. */
    const val TICKET_ENDED = "ticket_ended"

    sealed interface Verdict {
        /** 410 `ticket_gone`, a 5xx or a lost connection: a new ticket where the play was. */
        data object Gone : Verdict
        /**
         * 404: an older server's answer both for a ticket it lost and for one it
         * ended because the account started another play. Re-ticketed only a few
         * times, so two devices can't keep replacing each other.
         */
        data object Legacy : Verdict
        /** 409 `ticket_ended`: the server's [message] is shown as it is. */
        data class Ended(val message: String) : Verdict
        /** A 5xx or lost connection on an API call: maybe a blip; gone if it happens again. */
        data object Maybe : Verdict
        /** The play's own error (a decoder, a refusal): shown, not retried. */
        data object Other : Verdict
    }

    /** A Media3 load error on the playlist, a segment or the file. */
    fun of(error: PlaybackException): Verdict {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) return ofStatus(cause.responseCode, cause.responseBody)
            cause = cause.cause
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            -> Verdict.Gone
            else -> Verdict.Other
        }
    }

    /** A ticket call's failure (progress, seek). */
    fun of(e: Throwable): Verdict = when {
        e is ClientError.Server -> when {
            e.code == TICKET_ENDED -> Verdict.Ended(e.message ?: "This play was stopped.")
            e.code == TICKET_GONE || e.status == 410 -> Verdict.Gone
            e.status == 404 -> Verdict.Legacy
            e.status in 500..599 -> Verdict.Maybe
            else -> Verdict.Other
        }
        // 429 and 503 on a ticket call: the server is busy or draining, not done with the ticket.
        e is ClientError.Busy -> Verdict.Maybe
        e is ClientError -> Verdict.Other
        e is IOException -> Verdict.Maybe
        else -> Verdict.Other
    }

    /** A load's HTTP [status] and its error [body] (the server's JSON error, or nothing). */
    internal fun ofStatus(status: Int, body: ByteArray): Verdict = ofStatus(status, errorBody(body))

    private fun ofStatus(status: Int, body: ApiErrorBody.Detail?): Verdict = when {
        body?.code == TICKET_ENDED -> Verdict.Ended(body.message)
        status == 410 -> Verdict.Gone
        status == 404 -> Verdict.Legacy
        status in 500..599 -> Verdict.Gone
        else -> Verdict.Other
    }

    private fun errorBody(bytes: ByteArray): ApiErrorBody.Detail? =
        runCatching { ReeltineeClient.json.decodeFromString<ApiErrorBody>(bytes.decodeToString()).error }.getOrNull()

    /**
     * Whether asking for a new ticket again later may work: the server is busy or
     * starting (429, 503 and other 5xx), or not answering at all. A refusal such as
     * a lost sign-in or a title that's gone is the play's end.
     */
    fun retryableRequest(e: Throwable): Boolean = when (e) {
        is ClientError.Busy -> true
        is ClientError.Server -> e.status == 408 || e.status in 500..599
        is ClientError.BadResponse -> true
        is ClientError.SignedOut -> false
        is IOException -> true
        else -> false
    }
}
