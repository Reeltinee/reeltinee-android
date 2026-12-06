package io.github.reeltinee.app.ui

import io.github.reeltinee.app.ui.screens.floorHalfHour
import io.github.reeltinee.app.ui.screens.shiftWindow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class GuideWindowTest {
    private fun t(s: String) = Instant.parse("2026-11-29T${s}:00Z")
    private val min = t("09:00")

    @Test fun floorsToTheHalfHour() {
        assertEquals(t("10:30"), floorHalfHour(Instant.parse("2026-11-29T10:59:59Z")))
    }

    @Test fun forwardShowsTheNextProgrammeWithHalfAnHourBeforeIt() {
        assertEquals(t("12:00"), shiftWindow(t("10:00"), t("12:40"), forward = true, min = min))
    }

    @Test fun forwardMovesAtLeastHalfAnHour() {
        assertEquals(t("10:30"), shiftWindow(t("10:00"), t("10:10"), forward = true, min = min))
    }

    @Test fun backwardStartsAtTheProgrammeButNeverBeforeTheArchive() {
        assertEquals(t("09:30"), shiftWindow(t("10:00"), t("09:40"), forward = false, min = min))
        assertEquals(min, shiftWindow(t("09:30"), t("07:00"), forward = false, min = min))
    }
}
