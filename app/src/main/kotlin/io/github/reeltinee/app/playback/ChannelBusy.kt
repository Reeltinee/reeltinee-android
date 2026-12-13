package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ClientError

/**
 * A live channel whose feeds are all at their connection limit: the server answers 503 with
 * `channel_busy` (an older one, or a full server, with `busy`). The player says so and asks again
 * every few seconds for about a minute, then stops with [FINAL].
 */
object ChannelBusy {
    const val CODE = "channel_busy"
    const val MESSAGE = "All connections for this channel are in use. Trying again…"
    const val FINAL = "All connections for this channel are still in use. Try again in a few minutes, or watch another channel."
    /** How long the player keeps asking. */
    const val FOR_MS = 60_000L
    /** Between asks when the server doesn't say (Retry-After). */
    const val EVERY_MS = 5_000L

    /** Whether [e] is a busy channel, for a play of a live channel. */
    fun applies(e: Throwable, liveChannel: Boolean): Boolean =
        liveChannel && e is ClientError.Busy && e.status == 503 && (e.code == CODE || e.code == "busy")

    /**
     * How long to wait before asking again, after [elapsedMs] of asking: the server's Retry-After
     * (between 1 and 15 s), else [EVERY_MS]; null once [FOR_MS] has gone by (or the next ask would
     * come after it).
     */
    fun nextDelayMs(retryAfterSeconds: Long?, elapsedMs: Long): Long? {
        val wait = retryAfterSeconds?.takeIf { it > 0 }?.coerceIn(1, 15)?.times(1000) ?: EVERY_MS
        return if (elapsedMs + wait > FOR_MS) null else wait
    }
}
