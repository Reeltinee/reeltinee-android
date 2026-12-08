package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.Trickplay
import io.github.reeltinee.app.api.ReeltineeClient
import kotlin.math.abs

/** Where a thumbnail is: its number, its sheet, and its cell's corner on the sheet in pixels. */
data class ThumbPlace(val index: Int, val sheet: Int, val x: Int, val y: Int)

/** Which sheet and cell hold the preview for a time, and where the preview sits over the bar. */
object TrickplayMath {
    /** The thumbnail at or before [ms], kept to the first and the last. */
    fun index(ms: Long, t: Trickplay): Int {
        if (t.intervalMs <= 0 || t.count <= 0) return 0
        return (ms / t.intervalMs).coerceIn(0L, (t.count - 1).toLong()).toInt()
    }

    fun place(ms: Long, t: Trickplay): ThumbPlace {
        val index = index(ms, t)
        val per = (t.tileWidth * t.tileHeight).coerceAtLeast(1)
        val cell = index % per
        val columns = t.tileWidth.coerceAtLeast(1)
        return ThumbPlace(index, index / per, (cell % columns) * t.width, (cell / columns) * t.height)
    }

    /** The sheet wanted now, then its neighbors, within the sheets there are. */
    fun sheetsNear(sheet: Int, t: Trickplay): List<Int> = listOf(sheet, sheet + 1, sheet - 1).filter { it >= 0 && it < t.sheets }

    /** Which held sheets to drop so at most [max] stay, keeping those nearest [sheet]. */
    fun evict(held: Collection<Int>, sheet: Int, max: Int): List<Int> =
        if (held.size <= max) emptyList() else held.sortedByDescending { abs(it - sheet) }.take(held.size - max)

    /** The preview's left edge, centered on [center] but kept inside a bar [barWidth] wide. */
    fun left(center: Float, barWidth: Float, previewWidth: Float): Float =
        (center - previewWidth / 2).coerceIn(0f, (barWidth - previewWidth).coerceAtLeast(0f))

    /** How much to shrink a sheet so one picture decodes about [shownPx] wide; never enlarged. */
    fun decodeScale(shownPx: Float, t: Trickplay): Float =
        if (t.width <= 0 || shownPx <= 0f) 1f else (shownPx / t.width).coerceAtMost(1f)

    /** A full sheet's size in pixels at [scale], at least 1 each way. */
    fun sheetSize(t: Trickplay, scale: Float): Pair<Int, Int> = Pair(
        (t.tileWidth.coerceAtLeast(1) * t.width * scale).toInt().coerceAtLeast(1),
        (t.tileHeight.coerceAtLeast(1) * t.height * scale).toInt().coerceAtLeast(1),
    )

    /** The path of a sheet of a playback ticket. */
    fun sheetPath(ticketId: String, sheet: Int): String = "/api/v1/playback/${ReeltineeClient.q(ticketId)}/trickplay/$sheet.jpg"
}
