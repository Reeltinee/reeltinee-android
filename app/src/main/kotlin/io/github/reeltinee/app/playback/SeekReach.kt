package io.github.reeltinee.app.playback

/**
 * A converted play's seek the server answers without a restart lands in the run the player has, but
 * the player's playlist may not reach the target yet: a jump then clamps to its end. The player keeps
 * playing (its playlist reloads) and jumps once the end is a second past the target, or after
 * [WAIT_MS] whatever (the web player's rule).
 */
object SeekReach {
    /** How long a seek waits for the playlist to reach its target before it jumps anyway. */
    const val WAIT_MS = 20_000L

    /** How far past the target the playlist must reach. */
    const val PAST_MS = 1_000L

    /** Whether a playlist ending at [endMs] (player time; null: not known, which doesn't hold a seek) holds [targetMs]. */
    fun reached(endMs: Long?, targetMs: Long): Boolean = endMs == null || endMs >= targetMs + PAST_MS
}
