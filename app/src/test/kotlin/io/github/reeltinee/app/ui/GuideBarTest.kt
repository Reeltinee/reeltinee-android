package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.GuidePaging
import io.github.reeltinee.app.ui.screens.GuideWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class GuideBarTest {
    private val chicago = ZoneId.of("America/Chicago")
    private val us = Locale.US
    private val twoHours = Duration.ofHours(2)

    /** JDK and Android write a narrow no-break space before AM/PM; the tests read it as a space. */
    private fun plain(s: String) = s.replace(' ', ' ').replace(' ', ' ')

    // 2026-12-10 8:15 PM in Chicago (02:15 the next day in UTC).
    private val now = Instant.parse("2026-12-11T02:15:00Z")

    @Test fun todayYesterdayTomorrowAndOtherDays() {
        assertEquals("Today", GuideWindow.dayName(Instant.parse("2026-12-10T14:00:00Z"), now, chicago, us))
        assertEquals("Yesterday", GuideWindow.dayName(Instant.parse("2026-12-10T05:00:00Z"), now, chicago, us))
        assertEquals("Tomorrow", GuideWindow.dayName(Instant.parse("2026-12-11T07:00:00Z"), now, chicago, us))
        assertEquals("Sat, Dec 12", GuideWindow.dayName(Instant.parse("2026-12-12T18:00:00Z"), now, chicago, us))
        assertEquals("Mon, Dec 7", GuideWindow.dayName(Instant.parse("2026-12-07T18:00:00Z"), now, chicago, us))
    }

    @Test fun theDayIsTheViewersNotUtcs() {
        // 5 PM Dec 10 in Chicago, where it's still Dec 10; in UTC it's already Dec 11, so that was yesterday.
        val t = Instant.parse("2026-12-10T23:00:00Z")
        assertEquals("Today", GuideWindow.dayName(t, now, chicago, us))
        assertEquals("Yesterday", GuideWindow.dayName(t, now, ZoneId.of("UTC"), us))
        // In Tokyo it's 11:15 AM Dec 11: 1 AM is today, 11 PM the night before is yesterday.
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals("Today", GuideWindow.dayName(Instant.parse("2026-12-10T16:00:00Z"), now, tokyo, us))
        assertEquals("Yesterday", GuideWindow.dayName(Instant.parse("2026-12-10T14:00:00Z"), now, tokyo, us))
    }

    @Test fun midnightStartsTomorrow() {
        val lateNow = Instant.parse("2026-12-11T05:59:00Z") // 11:59 PM Dec 10 in Chicago
        assertEquals("Today", GuideWindow.dayName(Instant.parse("2026-12-11T05:30:00Z"), lateNow, chicago, us))
        assertEquals("Tomorrow", GuideWindow.dayName(Instant.parse("2026-12-11T06:00:00Z"), lateNow, chicago, us))
    }

    @Test fun aDaylightSavingNightIsStillOneDay() {
        // The night clocks fall back (Nov 1, 2026, in Chicago): a 25-hour day.
        val before = Instant.parse("2026-11-01T04:30:00Z") // 11:30 PM Oct 31
        assertEquals("Tomorrow", GuideWindow.dayName(Instant.parse("2026-11-02T04:30:00Z"), before, chicago, us))
        assertEquals("Sun, Nov 1", GuideWindow.dayName(Instant.parse("2026-11-02T04:30:00Z"), Instant.parse("2026-10-30T12:00:00Z"), chicago, us))
    }

    @Test fun explicitClockWinsAndTheDeviceSuppliesTheDefault() {
        for (device in listOf(true, false)) {
            assertEquals(true, use24Hours("24", device))
            assertEquals(false, use24Hours("12", device))
            assertEquals(device, use24Hours("", device))
            assertEquals(device, use24Hours(null, device))
        }
    }

    @Test fun theLabelNamesTheDayAndTheTwoHours() {
        val start = Instant.parse("2026-12-11T02:00:00Z")
        assertEquals("Today · 8:00 PM – 10:00 PM", plain(GuideWindow.label(start, start.plus(twoHours), now, chicago, us)))
        assertEquals("Today · 20:00 – 22:00", GuideWindow.label(start, start.plus(twoHours), now, chicago, us, is24 = true))
        val late = Instant.parse("2026-12-11T05:00:00Z")
        // A window over midnight is named by its start.
        assertEquals("Today · 11:00 PM – 1:00 AM", plain(GuideWindow.label(late, late.plus(twoHours), now, chicago, us)))
        val sat = Instant.parse("2026-12-12T20:00:00Z")
        assertEquals("Sat, Dec 12 · 2:00 PM – 4:00 PM", plain(GuideWindow.label(sat, sat.plus(twoHours), now, chicago, us)))
    }

    @Test fun pagingMovesTwoHoursWithinTheArchiveAndHalfADay() {
        val nowHalf = Instant.parse("2026-12-11T02:00:00Z")
        val earliest = nowHalf.minus(Duration.ofHours(3))
        val latest = GuideWindow.latestStart(now.plus(GuidePaging.FORWARD), twoHours)
        assertEquals(nowHalf.plus(Duration.ofHours(10)), latest)
        assertEquals(nowHalf.plus(twoHours), GuideWindow.page(nowHalf, true, twoHours, earliest, latest))
        assertEquals(nowHalf.minus(twoHours), GuideWindow.page(nowHalf, false, twoHours, earliest, latest))
        // Held at the archive's start and at half a day ahead.
        val back = GuideWindow.page(nowHalf.minus(twoHours), false, twoHours, earliest, latest)
        assertEquals(earliest, back)
        assertFalse(GuideWindow.canPage(earliest, false, twoHours, earliest, latest))
        assertTrue(GuideWindow.canPage(earliest, true, twoHours, earliest, latest))
        assertEquals(latest, GuideWindow.page(nowHalf.plus(Duration.ofHours(9)), true, twoHours, earliest, latest))
        assertFalse(GuideWindow.canPage(latest, true, twoHours, earliest, latest))
        assertTrue(GuideWindow.canPage(latest, false, twoHours, earliest, latest))
    }

    @Test fun pagingNeverGoesTheWrongWay() {
        // The archive's start moved on past the window (a refresh): › still only moves later.
        val start = Instant.parse("2026-12-11T00:00:00Z")
        val earliest = start.plus(Duration.ofMinutes(30))
        val latest = start.plus(Duration.ofHours(10))
        assertEquals(start, GuideWindow.page(start, false, twoHours, earliest, latest))
        assertEquals(start.plus(twoHours), GuideWindow.page(start, true, twoHours, earliest, latest))
        // Past the latest start, › stays put.
        val far = latest.plus(Duration.ofHours(1))
        assertEquals(far, GuideWindow.page(far, true, twoHours, earliest, latest))
    }

    @Test fun theLatestStartIsBoundByWhatWasLoaded() {
        // Loaded an hour ago and not refreshed since: the window ends where the loaded times do.
        val loadedEnd = now.minus(Duration.ofHours(1)).plus(GuidePaging.FORWARD)
        assertEquals(Instant.parse("2026-12-11T11:00:00Z"), GuideWindow.latestStart(loadedEnd, twoHours))
    }

    @Test fun overlappingFindsOnlyTheWindowsPrograms() {
        val ps = listOf(
            Programme("2026-12-11T00:00:00Z", "2026-12-11T01:00:00Z", "A"),
            Programme("2026-12-11T01:00:00Z", "2026-12-11T02:30:00Z", "B"),
            Programme("2026-12-11T02:30:00Z", "2026-12-11T03:00:00Z", "C"),
            Programme("2026-12-11T04:00:00Z", "2026-12-11T05:00:00Z", "D"),
        )
        val from = Instant.parse("2026-12-11T02:00:00Z")
        assertEquals(listOf("B", "C"), GuideWindow.overlapping(ps, from, from.plus(twoHours)).map { it.title })
        // A program ending as the window starts, or starting as it ends, is not in it.
        assertEquals(listOf("D"), GuideWindow.overlapping(ps, Instant.parse("2026-12-11T03:00:00Z"), Instant.parse("2026-12-11T06:00:00Z")).map { it.title })
        assertTrue(GuideWindow.overlapping(ps, Instant.parse("2026-12-11T05:00:00Z"), Instant.parse("2026-12-11T07:00:00Z")).isEmpty())
    }
}
