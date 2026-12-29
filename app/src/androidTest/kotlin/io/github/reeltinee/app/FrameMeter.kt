package io.github.reeltinee.app

import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale

/**
 * Counts late frames in a window while the D-pad walks a screen: the Android side of the Apple
 * TV app's HitchProbe. A frame is late when it took more than one and a half frame times from
 * input to swap (FrameMetrics' total). Each walk's figure is the time lost to late frames per
 * second of walking (ms/s, lower is better), with the count and the worst frame.
 *
 * The figures compare one build with another on the same device (an emulator may render in
 * software), not a real box's.
 */
class FrameMeter(private val window: Window) {
    private val thread = HandlerThread("frame-meter").apply { start() }
    private val frames = mutableListOf<Long>()
    private val lock = Any()
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        // The first frame after a layout pass or a window change is not a walk's frame.
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
        synchronized(lock) { frames += metrics.getMetric(FrameMetrics.TOTAL_DURATION) }
    }
    private val frameNs: Long = (1_000_000_000.0 / (window.windowManager.defaultDisplay.refreshRate.takeIf { it > 1f } ?: 60f)).toLong()
    private var startedAt = 0L
    val results = mutableListOf<Walk>()

    data class Walk(val name: String, val seconds: Double, val frames: Int, val late: Int, val lateMs: Double, val worstMs: Double) {
        val msPerSecond: Double get() = if (seconds > 0) lateMs / seconds else 0.0
        override fun toString(): String = String.format(
            Locale.US, "%s: %.1f ms/s, %d late of %d frames, worst %.0f ms", name, msPerSecond, late, frames, worstMs,
        )
    }

    fun attach() = window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))

    fun detach() {
        runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        thread.quitSafely()
    }

    fun start() {
        synchronized(lock) { frames.clear() }
        startedAt = System.nanoTime()
    }

    /** Ends a walk started with [start], keeps it and reports it in the instrumentation's output. */
    fun stop(name: String): Walk {
        // Frames still in flight report a little after the last key.
        Thread.sleep(300)
        val seconds = (System.nanoTime() - startedAt) / 1e9
        val got = synchronized(lock) { frames.toList() }
        val lateLimit = frameNs * 3 / 2
        val late = got.filter { it > lateLimit }
        val walk = Walk(
            name, seconds, got.size, late.size,
            late.sumOf { (it - frameNs).toDouble() } / 1e6,
            (got.maxOrNull() ?: 0L) / 1e6,
        )
        results += walk
        report("hitches", walk.toString())
        return walk
    }

    companion object {
        /** A line in `am instrument -r`'s output (INSTRUMENTATION_STATUS: key=value), which CI's log keeps. */
        fun report(key: String, value: String) {
            InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply { putString(key, value) })
            android.util.Log.i("FrameMeter", value)
        }
    }
}
