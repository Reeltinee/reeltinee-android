package io.github.reeltinee.app.playback

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The player's choices kept on this device (Settings › Playback): how far behind the live edge
 * live TV plays, and night mode. One instance per app, so Settings and the player agree.
 */
@Stable
class PlayerPrefs private constructor(private val prefs: SharedPreferences) {
    /** Seconds behind the live edge, one of [LIVE_DELAYS]; 0 is the live edge. */
    var liveDelaySeconds by mutableIntStateOf(prefs.getInt(KEY_LIVE_DELAY, 0).takeIf { it in LIVE_DELAYS } ?: 0)
        private set

    /** Night mode: quiet and loud parts of the sound brought closer together. Off by default. */
    var nightMode by mutableStateOf(prefs.getBoolean(KEY_NIGHT, false))
        private set

    fun chooseLiveDelay(seconds: Int) {
        if (seconds !in LIVE_DELAYS) return
        liveDelaySeconds = seconds
        prefs.edit().putInt(KEY_LIVE_DELAY, seconds).apply()
    }

    fun chooseNightMode(on: Boolean) {
        nightMode = on
        prefs.edit().putBoolean(KEY_NIGHT, on).apply()
    }

    companion object {
        val LIVE_DELAYS = listOf(0, 10, 20, 30)
        private const val KEY_LIVE_DELAY = "live_delay_seconds"
        private const val KEY_NIGHT = "night_mode"

        @Volatile private var instance: PlayerPrefs? = null

        fun get(context: Context): PlayerPrefs = instance ?: synchronized(this) {
            instance ?: PlayerPrefs(context.applicationContext.getSharedPreferences("player", Context.MODE_PRIVATE)).also { instance = it }
        }

        /** "Live edge", or "20 seconds behind". */
        fun liveDelayLabel(seconds: Int): String = if (seconds <= 0) "Live edge" else "$seconds seconds behind"

        /** The live configuration's target offset for [seconds] behind; null keeps the stream's own (the live edge). */
        fun targetOffsetMs(seconds: Int): Long? = seconds.takeIf { it > 0 }?.let { it * 1000L }
    }
}
