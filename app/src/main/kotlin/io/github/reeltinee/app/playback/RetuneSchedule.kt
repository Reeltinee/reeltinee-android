package io.github.reeltinee.app.playback

/**
 * When a play that stopped is asked for again: a channel retuned, or a film
 * re-ticketed where it got to (the same rule as the iOS app's).
 *
 * A server restart, a node moving or an upstream stall each take 30 s to a
 * couple of minutes and then come back by themselves. This keeps trying on a
 * growing interval while the player is open: at once, then 3, 5, 10, 20 and
 * every 30 s, never two tries within [RecoveryTiming.minimumSpacingMs]. It gives up after
 * [PATIENCE_MS] without a recovery ([PATIENCE_BEFORE_PICTURE_MS] while the
 * play has never shown a picture, which is one that doesn't play rather than
 * one that dropped). Playing for [HEALTHY_AFTER_MS] counts as recovered and
 * starts it over. Times are the device's monotonic clock, in ms.
 */
class RetuneSchedule(private val timing: RecoveryTiming = RecoveryTiming()) {
    sealed interface Plan {
        /** Try again once this many ms have passed. */
        data class After(val ms: Long) : Plan
        /** Stop trying; the viewer chooses Try again. */
        data object GiveUp : Plan
    }

    /** Tries made since the trouble began. */
    var attempts = 0
        private set
    /** When the trouble began: the first try asked for since the last recovery. */
    var troubleSince: Long? = null
        private set
    var lastRetuneAt: Long? = null
        private set

    /** The plan for a try asked for at [now]. */
    fun plan(now: Long, hadPicture: Boolean): Plan {
        val since = troubleSince ?: now
        troubleSince = since
        if (now - since >= if (hadPicture) timing.patienceMs else timing.patienceBeforePictureMs) return Plan.GiveUp
        val last = lastRetuneAt ?: return Plan.After(0)
        val delays = timing.delaysMs
        val delay = maxOf(delays[minOf(attempts, delays.size - 1)], timing.minimumSpacingMs)
        return Plan.After((last + delay - now).coerceAtLeast(0))
    }

    /** A planned try is being made. */
    fun record(now: Long) {
        attempts++
        lastRetuneAt = now
        if (troubleSince == null) troubleSince = now
    }

    /** Whether there has been trouble since the last recovery. */
    val troubled: Boolean get() = troubleSince != null

    /** The play has gone on for [HEALTHY_AFTER_MS]: the next trouble starts afresh. */
    fun recovered() {
        attempts = 0
        troubleSince = null
        lastRetuneAt = null
    }

    companion object {
        const val PATIENCE_MS = 5 * 60_000L
        const val PATIENCE_BEFORE_PICTURE_MS = 60_000L
        const val HEALTHY_AFTER_MS = 30_000L
    }
}

/** How recovery is timed; tests shorten it. */
data class RecoveryTiming(
    val delaysMs: List<Long> = listOf(0, 3_000, 5_000, 10_000, 20_000, 30_000),
    val minimumSpacingMs: Long = 3_000,
    val patienceMs: Long = RetuneSchedule.PATIENCE_MS,
    val patienceBeforePictureMs: Long = RetuneSchedule.PATIENCE_BEFORE_PICTURE_MS,
    val healthyAfterMs: Long = RetuneSchedule.HEALTHY_AFTER_MS,
    /** How long a live picture may stand still, while it should play, before the channel is retuned. */
    val liveStallMs: Long = 15_000,
    /** The same before the ticket's first picture (a cold channel start). */
    val liveStartStallMs: Long = 60_000,
    /** How often a film's position goes to the server. */
    val progressEveryMs: Long = 10_000,
    /** The watchdog's tick. */
    val watchEveryMs: Long = 1_000,
)
