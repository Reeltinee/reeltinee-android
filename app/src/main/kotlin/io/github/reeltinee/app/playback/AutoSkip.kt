package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.Segment
import io.github.reeltinee.app.api.Ticket

/**
 * Auto-skip (server 1.16.0): the ticket's `auto_skip` names the kinds of segments the player skips
 * by itself for this viewer; the server has already weighed their setting, its own default and a
 * series' first episode. The rules are the web player's (`autoSkipEntered` in reeltinee's
 * web/src/lib/player.ts), so every player skips the same way.
 */
object AutoSkip {
    /** How far one position may move from the last for playback to count as playing into a segment, not seeking into it. */
    const val STEP_MS = 3_000L

    /** How close to a segment's start a play may start and still skip it. */
    const val START_WINDOW_MS = 1_500L

    /** How long the notice after a skip offers Undo. */
    const val UNDO_MS = 8_000L

    /** How near its target a skip's seek must settle for the notice to show. */
    const val LANDED_MS = 1_500L

    /** How many checks in a row (one a clock tick, 250 ms) decide whether a skip landed. */
    const val LANDED_CHECKS = 2

    /**
     * Whether a skip's seek to [targetMs] has landed: no seek is waiting ([seeking]: on a converted
     * play it goes to the server and may wait for the playlist), the player isn't [loading], and
     * [positionMs] is within [LANDED_MS] of the target. The notice shows only after
     * [LANDED_CHECKS] such checks, so it never claims a skip the player hasn't made.
     */
    fun landed(targetMs: Long, positionMs: Long, seeking: Boolean, loading: Boolean): Boolean =
        !seeking && !loading && positionMs >= targetMs - LANDED_MS && positionMs <= targetMs + LANDED_MS

    /** The values of the auto_skip_intros preference. */
    val CHOICES = listOf("default", "on", "off")

    /**
     * The segment to skip by itself now: one of a kind [ticket] auto-skips that playback has just
     * entered by playing (from [prevMs], before its start, to [nowMs], inside it, no further than
     * [STEP_MS]), or whose start a play begins at (within [START_WINDOW_MS]; [prevMs] null). A seek
     * into it is not entering it, its last second isn't worth a skip, and each segment is skipped
     * once a play ([done] holds the start of those skipped), so Undo stays undone. Never live, and
     * never a marker with a [Segment.credit] (from a community database, not the source).
     */
    fun entered(ticket: Ticket?, prevMs: Long?, nowMs: Long, done: Set<Long>): Segment? {
        val kinds = ticket?.autoSkip
        if (ticket == null || ticket.live || kinds.isNullOrEmpty()) return null
        for (s in ticket.segments.orEmpty()) {
            // A community database's marker (IntroDB, SkipDB) only shows the button: never skipped by itself.
            if (s.type !in kinds || s.credit != null || s.startMs in done) continue
            if (nowMs < s.startMs || nowMs >= s.endMs - 1000) continue
            val entered = if (prevMs == null) nowMs - s.startMs <= START_WINDOW_MS
            else prevMs < s.startMs && nowMs - prevMs <= STEP_MS
            if (entered) return s
        }
        return null
    }

    /** The settings row's label for [choice], with the server's own setting ([serverDefault]) when it says. */
    fun choiceLabel(choice: String, serverDefault: Boolean?): String = when (choice) {
        "on" -> "On"
        "off" -> "Off"
        else -> if (serverDefault == null) "Server default" else "Server default (${if (serverDefault) "on" else "off"})"
    }
}
