package io.github.reeltinee.app.playback

/**
 * The picture held during a converted play's seek (the web player's rule from reeltinee PR 438): from
 * the moment the app asks the server until the jump lands, a playing video is paused, so its old place
 * doesn't play on with sound, and the controls show it as playing under a "Seeking…" spinner. It plays
 * on when the jump lands; a video the viewer had paused stays paused. Play/pause during the hold only
 * changes which of the two it ends in. A play lost during the hold (a new ticket, a reconnect) isn't
 * the viewer's pause: it goes on as the hold would have ended.
 */
class SeekHold {
    var active = false
        private set
    /** Play on when the jump lands. */
    var resume = false
        private set

    /** A seek goes to the server. True when the player must pause now; a seek during a hold keeps it. */
    fun begin(playing: Boolean): Boolean {
        if (active) return false
        active = true
        resume = playing
        return playing
    }

    /** The viewer's play/pause during the hold: the player stays paused. */
    fun toggle() {
        if (active) resume = !resume
    }

    /** The jump landed: true when the player must play. */
    fun land(): Boolean {
        val on = active && resume
        drop()
        return on
    }

    /** The play was lost or replaced: no hold. */
    fun drop() {
        active = false
        resume = false
    }

    /** What the play/pause button and the auto-hiding controls show. */
    fun shownPlaying(player: Boolean): Boolean = if (active) resume else player
}
