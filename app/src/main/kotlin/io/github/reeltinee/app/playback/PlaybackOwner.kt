package io.github.reeltinee.app.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val HANDOFF_MS = 5_000L

/** One session, one decoder. All claims and ticket operations run on the main dispatcher.
 * A canceled start still owns its eventual response until it has sent the matching DELETE.
 */
class PlaybackOwner {
    private var current: PlayerController? = null
    private val pending = mutableSetOf<Job>()

    internal fun claim(controller: PlayerController) {
        if (controller !== current) current?.release()
        current = controller
    }

    internal fun drop(controller: PlayerController) {
        if (current === controller) current = null
    }

    internal fun launch(scope: CoroutineScope, cleanup: Boolean = false, block: suspend CoroutineScope.() -> Unit): Job {
        // A stop never needs to wait for another ticket.
        val previous = if (cleanup) emptyList() else pending.toList()
        val job = scope.launch {
            // Bound only the wait. A late start still owns its reply and must DELETE it.
            if (previous.isNotEmpty()) withTimeoutOrNull(HANDOFF_MS) { previous.joinAll() }
            block()
        }
        pending.add(job)
        job.invokeOnCompletion { pending.remove(job) }
        return job
    }

    /** Release the tuner before a household switch can retire the client. A rejected PIN
     * must leave the covered player's source intact so dismissing the picker can resume it.
     */
    suspend fun parkForSwitch() {
        drain { it.park() }
    }

    /** Called before discarding the old credentials, even if Compose already released the player. */
    suspend fun finish() {
        drain { it.release() }
    }

    /** The household switch already spent its wait before the server retired the old client. */
    internal fun completeSwitch() {
        current?.release()
    }

    private suspend fun drain(stopLocal: (PlayerController) -> Unit) {
        current?.let(stopLocal)
        withTimeoutOrNull(HANDOFF_MS) {
            while (pending.isNotEmpty()) {
                pending.toList().joinAll()
                current?.let(stopLocal)
            }
        }
    }
}
