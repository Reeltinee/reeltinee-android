package io.github.reeltinee.app.playback

/**
 * A converted play's seek the server answers without a restart lands in the run the player has, but
 * the player's playlist may not reach the target yet: a jump then clamps to its end. With the picture
 * held ([SeekHold]) the player jumps once the end is a second past the target. ExoPlayer rereads an
 * EVENT playlist only about every target duration (4 s), so after [REREAD_MS] without the target the
 * session is loaded again there, a fresh read: a server from 1.16.2 answers once its run has written
 * the target, so the fresh playlist holds it.
 */
object SeekReach {
    /** How long a held seek waits for the loaded playlist to reach its target before loading it again. */
    const val REREAD_MS = 1_500L

    /** How far past the target the playlist must reach. */
    const val PAST_MS = 1_000L

    /** Whether a playlist ending at [endMs] (player time; null: not known, which doesn't hold a seek) holds [targetMs]. */
    fun reached(endMs: Long?, targetMs: Long): Boolean = endMs == null || endMs >= targetMs + PAST_MS
}
