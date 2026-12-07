package io.github.reeltinee.app.playback

internal class WatchingTimer(startMs: Long) {
    private var lastInputMs = startMs
    private var autoPlayedEpisodes = 0

    fun input(nowMs: Long) {
        lastInputMs = nowMs
        autoPlayedEpisodes = 0
    }

    fun episodeAutoPlayed() {
        autoPlayedEpisodes++
    }

    fun shouldPrompt(nowMs: Long, live: Boolean): Boolean =
        nowMs - lastInputMs >= IDLE_MS || (!live && autoPlayedEpisodes >= AUTO_PLAYED_EPISODES)

    companion object {
        const val IDLE_MS = 4 * 60 * 60 * 1_000L
        const val AUTO_PLAYED_EPISODES = 3
        const val RESPONSE_MS = 60_000L
    }
}
