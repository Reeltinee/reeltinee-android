package io.github.reeltinee.app.playback

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

/**
 * Night mode: a compressor on the player's audio session, so quiet speech comes up and loud
 * scenes come down. Android 9 and newer use the platform's dynamics processing (one full-band
 * compressor and a limiter); older ones only lift quiet sound with the loudness enhancer, whose
 * own limiter holds the peaks. Sound sent on to a receiver undecoded (passthrough) isn't touched.
 * Main thread only.
 */
class NightMode {
    private var effect: AudioEffect? = null
    private var session = 0

    /** Night mode [on] for audio session [sessionId] (0 or less: none yet); off releases the effect. */
    fun apply(on: Boolean, sessionId: Int) {
        if (!on || sessionId <= 0) return release()
        if (effect != null && session == sessionId) return
        release()
        // A device without the effect plays on without it.
        effect = runCatching { create(sessionId) }.getOrNull()?.also { runCatching { it.enabled = true } }
        session = if (effect != null) sessionId else 0
    }

    val active: Boolean get() = effect != null

    fun release() {
        effect?.let { runCatching { it.enabled = false }; runCatching { it.release() } }
        effect = null
        session = 0
    }

    private fun create(sessionId: Int): AudioEffect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) dynamics(sessionId) else LoudnessEnhancer(sessionId).apply { setTargetGain(LIFT_MB) }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun dynamics(sessionId: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS,
            false, 0, // no pre-EQ
            true, 1, // one compressor band across the whole range
            false, 0, // no post-EQ
            true, // limiter
        ).build()
        config.setMbcBandAllChannelsTo(
            0,
            DynamicsProcessing.MbcBand(
                true, 20_000f,
                ATTACK_MS, RELEASE_MS, RATIO, THRESHOLD_DB, KNEE_DB,
                -90f, 1f, // no noise gate, no expander
                0f, MAKEUP_DB,
            ),
        )
        config.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f))
        return DynamicsProcessing(0, sessionId, config)
    }

    companion object {
        /** Up to 7.1: a stereo stream uses the first two. */
        private const val CHANNELS = 8
        private const val THRESHOLD_DB = -28f
        private const val RATIO = 4f
        private const val KNEE_DB = 6f
        private const val ATTACK_MS = 10f
        private const val RELEASE_MS = 250f
        /** What the compressor takes off loud parts, given back to all of it. */
        private const val MAKEUP_DB = 8f
        /** Android 8: the loudness enhancer's lift, in millibels. */
        private const val LIFT_MB = 600
    }
}
