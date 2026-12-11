package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.Programme
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The time the guide shows at once, paged with ‹ and › (two hours a press on a TV),
 * and how the bar over the grid names it: "Today · 8:00 PM – 10:00 PM".
 */
object GuideWindow {
    /**
     * The latest a window of [span] may start: it ends by [loadedEnd], the end of the times the
     * guide last loaded, so the bar never pages onto empty rows.
     */
    fun latestStart(loadedEnd: Instant, span: Duration): Instant = floorHalfHour(loadedEnd).minus(span)

    /**
     * The programs of [programmes] (in airing order) that overlap [from] to [to]: found by a
     * binary search, so a check over every row doesn't walk every program.
     */
    fun overlapping(programmes: List<Programme>, from: Instant, to: Instant): List<Programme> {
        var lo = 0
        var hi = programmes.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (programmes[mid].stopAt.isAfter(from)) hi = mid else lo = mid + 1
        }
        var end = lo
        while (end < programmes.size && programmes[end].startAt.isBefore(to)) end++
        return programmes.subList(lo, end)
    }

    /**
     * Where ‹ (or › when [later]) takes a window starting at [start]: [step] on, held
     * between [earliest] (the archive) and [latest]. Never the wrong way, even when the
     * bounds moved past [start] since it was set.
     */
    fun page(start: Instant, later: Boolean, step: Duration, earliest: Instant, latest: Instant): Instant =
        if (later) maxOf(start, minOf(start.plus(step), latest)) else minOf(start, maxOf(start.minus(step), earliest))

    /** Whether the arrow pages at all: false at the end of what the server keeps. */
    fun canPage(start: Instant, later: Boolean, step: Duration, earliest: Instant, latest: Instant): Boolean =
        page(start, later, step, earliest, latest) != start

    /** "Today", "Yesterday", "Tomorrow", or the date ("Sat, Dec 12"): the day [t] falls on in [zone], seen from [now]. */
    fun dayName(t: Instant, now: Instant, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val day = t.atZone(zone).toLocalDate()
        return when (ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), day)) {
            0L -> "Today"
            -1L -> "Yesterday"
            1L -> "Tomorrow"
            else -> DateTimeFormatter.ofPattern("EEE, MMM d", locale).format(day)
        }
    }

    /** The bar's label: the day the window starts on, then its times, the way the rest of the app writes a time. */
    fun label(start: Instant, end: Instant, now: Instant, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(zone)
        return "${dayName(start, now, zone, locale)} · ${time.format(start)} – ${time.format(end)}"
    }
}
