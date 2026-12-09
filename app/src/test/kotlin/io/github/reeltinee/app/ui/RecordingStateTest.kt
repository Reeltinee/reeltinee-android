package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.DvrOwner
import io.github.reeltinee.app.api.ProgrammeRecording
import io.github.reeltinee.app.ui.screens.recordingBadge
import io.github.reeltinee.app.ui.screens.recordingCanBeRemoved
import io.github.reeltinee.app.ui.screens.recordingNeedsConfirmation
import io.github.reeltinee.app.ui.screens.recordingOffersAnotherTry
import io.github.reeltinee.app.ui.screens.seriesRuleChanged
import io.github.reeltinee.app.ui.screens.seriesRuleToCancel
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class RecordingStateTest {
    private fun mark(state: String, mine: Boolean? = true, canDelete: Boolean? = true, series: String? = null) =
        ProgrammeRecording("r1", state, series, DvrOwner(displayName = "Sam"), mine, null, canDelete)

    @Test fun removalFollowsCanDelete() {
        assertTrue(recordingCanBeRemoved(mark("scheduled")))
        assertTrue(recordingCanBeRemoved(mark("scheduled", canDelete = null)))
        assertFalse(recordingCanBeRemoved(mark("scheduled", canDelete = false)))
    }

    @Test fun anotherMembersRecordingAsks() {
        assertTrue(recordingNeedsConfirmation(mark("recording", mine = false)))
        assertFalse(recordingNeedsConfirmation(mark("recording", mine = true)))
        assertFalse(recordingNeedsConfirmation(null))
    }

    @Test fun failedRecordingOffersAnotherTryOnlyWhenRecordable() {
        assertTrue(recordingOffersAnotherTry(mark("failed"), true))
        assertFalse(recordingOffersAnotherTry(mark("failed"), false))
        assertFalse(recordingOffersAnotherTry(mark("scheduled"), true))
        assertFalse(recordingOffersAnotherTry(null, true))
    }

    @Test fun seriesRuleCancelNeedsARuleAndPermission() {
        assertEquals("s1", seriesRuleToCancel(mark("series", series = "s1")))
        assertNull(seriesRuleToCancel(mark("series", series = "s1", canDelete = false)))
        assertNull(seriesRuleToCancel(mark("series")))
        assertNull(seriesRuleToCancel(mark("scheduled", series = "s1")))
    }

    @Test fun seriesRulesReloadTheGuide() {
        assertTrue(seriesRuleChanged(null, mark("series")))
        assertTrue(seriesRuleChanged(mark("series"), null))
        assertFalse(seriesRuleChanged(null, mark("scheduled")))
    }

    @Test fun badgeIsRecOnlyWhileRecording() {
        assertEquals("REC", recordingBadge("recording"))
        assertEquals("Scheduled", recordingBadge("scheduled"))
        assertEquals("Failed", recordingBadge("failed"))
        assertNull(recordingBadge(null))
    }
}
