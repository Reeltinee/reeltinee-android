package io.github.reeltinee.app.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.Segment

/** Stays with the controller through minimization, expansion and episode changes. */
internal class PlaybackWatch {
    var ticket: String? = null
    var prevMs: Long = 0
    var pending: Segment? = null
    var hits = 0
    var misses = 0
    val done = mutableSetOf<Long>()
    val timer = WatchingTimer(android.os.SystemClock.elapsedRealtime())
    var deadline by mutableStateOf<Long?>(null)
    var undoSkip by mutableStateOf<Segment?>(null)
    private var undoUntil = 0L

    fun newTitle() {
        done.clear()
        ticket = null
        pending = null
        undoSkip = null
    }

    fun tick(controller: PlayerController, now: Long) {
        if (undoSkip != null && now >= undoUntil) undoSkip = null
        val t = controller.ticket
        if (t == null || controller.reconnecting || controller.failed) return
        val at = controller.positionMs
        pending?.let { s ->
            if (controller.seekTarget != null || controller.loading) { hits = 0; misses = 0; return }
            if (AutoSkip.landed(s.endMs, at, seeking = false, loading = false)) { hits++; misses = 0 } else { misses++; hits = 0 }
            if (hits >= AutoSkip.LANDED_CHECKS) {
                undoSkip = s
                undoUntil = now + AutoSkip.UNDO_MS
            }
            if (hits >= AutoSkip.LANDED_CHECKS || misses >= AutoSkip.LANDED_CHECKS) pending = null
            return
        }
        if (controller.loading || !controller.showedPicture) return
        val same = ticket == t.id
        if (!controller.playing || controller.seekTarget != null) {
            if (same) prevMs = at
            return
        }
        val s = AutoSkip.entered(t, if (same) prevMs else null, at, done)
        ticket = t.id
        prevMs = at
        if (s == null) return
        done += s.startMs
        prevMs = s.endMs
        controller.seekTo(s.endMs)
        pending = s
        hits = 0
        misses = 0
    }
}
