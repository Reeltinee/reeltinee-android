package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.DvrInfo
import io.github.reeltinee.app.ui.screens.removalStillAllowed
import io.github.reeltinee.app.api.DvrOwner
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.ui.screens.refOf
import io.github.reeltinee.app.ui.screens.ownedMark
import io.github.reeltinee.app.ui.screens.MarkRef
import io.github.reeltinee.app.api.name
import io.github.reeltinee.app.api.RecordingSeries
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.ProgrammeRecording
import io.github.reeltinee.app.ui.screens.recordingBadge
import io.github.reeltinee.app.ui.screens.recordingCanBeRemoved
import io.github.reeltinee.app.ui.screens.SignOutQuestion
import io.github.reeltinee.app.ui.screens.recordHint
import io.github.reeltinee.app.ui.screens.tapOpensSheet
import io.github.reeltinee.app.ui.screens.recordingOffersAnotherTry
import io.github.reeltinee.app.ui.screens.markKey
import io.github.reeltinee.app.ui.screens.openMark
import io.github.reeltinee.app.ui.screens.recordingOwnerKnown
import io.github.reeltinee.app.ui.screens.recordingSaved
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

    @Test fun confirmationOnlyAppliesToTheSameRecordingAndPermission() {
        val dvr = DvrInfo(enabled = true, canRecord = true, series = true, stop = true)
        for ((action, target) in listOf(
            Removal.Cancel to mark("scheduled"),
            Removal.Delete to mark("finished"),
            Removal.Stop to mark("recording"),
            Removal.StopDelete to mark("recording"),
            Removal.CancelSeries to mark("series", series = "rule"),
        )) {
            assertTrue(removalStillAllowed(dvr, action, target, target))
            assertFalse(removalStillAllowed(dvr.copy(canRecord = false), action, target, target))
            assertFalse(removalStillAllowed(dvr, action, target, target.copy(canDelete = false)))
            assertFalse(removalStillAllowed(dvr, action, target, target.copy(mine = false)))
            assertFalse(removalStillAllowed(dvr, action, target, target.copy(state = "changed")))
            assertFalse(removalStillAllowed(dvr, action, target, target.copy(id = "different")))
            assertFalse(removalStillAllowed(dvr, action, target, null))
        }
    }

    @Test fun removalFollowsCanDelete() {
        assertTrue(recordingCanBeRemoved(mark("scheduled")))
        assertTrue(recordingCanBeRemoved(mark("scheduled", canDelete = null)))
        assertFalse(recordingCanBeRemoved(mark("scheduled", canDelete = false)))
    }

    /** The words the web and the Apple apps use too. */
    @Test fun everyRemovalSaysWhatIsLost() {
        assertEquals("Harbor News won't be recorded.", Removal.Cancel.detail("Harbor News", null))
        assertEquals("What's recorded so far of Harbor News is kept. The rest won't be recorded.", Removal.Stop.detail("Harbor News", null))
        assertEquals("What's recorded so far of Harbor News is deleted. This can't be undone.", Removal.StopDelete.detail("Harbor News", null))
        assertEquals("Harbor News is deleted. This can't be undone.", Removal.Delete.detail("Harbor News", null))
        assertEquals(
            "Sam scheduled this. This change affects everyone. Upcoming recordings of Harbor News will be canceled. Episodes already recorded stay.",
            Removal.CancelSeries.detail("Harbor News", "Sam"),
        )
    }

    /** Deleting one under way deletes what it recorded: never offered as "Cancel". */
    @Test fun theActionFollowsTheState() {
        assertEquals("Cancel recording", Removal.deleting("scheduled").action)
        assertEquals("Stop and delete", Removal.deleting("recording").action)
        assertEquals("Delete recording", Removal.deleting("completed").action)
        assertEquals("Delete recording", Removal.deleting(null).action)
    }

    @Test fun anotherMembersRecordingNamesThem() {
        assertEquals("Sam", Removal.scheduler(mine = false, owner = "Sam"))
        assertEquals("Another member", Removal.scheduler(mine = false, owner = null))
        assertNull(Removal.scheduler(mine = true, owner = "Sam"))
        assertNull(Removal.scheduler(mine = null, owner = "Sam"))
    }

    @Test fun theGuideSaysHowToRecord() {
        fun hint(onNow: Boolean, mayRecord: Boolean = true, marked: Boolean = false, manages: Boolean = marked) =
            recordHint(onNow, later = !onNow, mayRecord = mayRecord, marked = marked, manages = manages)
        assertEquals("OK to watch · Hold OK to record", hint(onNow = true))
        assertEquals("OK to watch · Hold OK for the recording", hint(onNow = true, marked = true))
        assertEquals("OK to record", hint(onNow = false))
        assertEquals("OK for the recording", hint(onNow = false, marked = true))
        // The DVR off, a channel that can't be recorded, or Kids.
        assertNull(hint(onNow = true, mayRecord = false))
        assertNull(hint(onNow = true, mayRecord = false, marked = true, manages = false))
        assertNull(recordHint(onNow = false, later = false, mayRecord = false, marked = true, manages = true))
    }

    @Test fun aPhoneTapPlaysWhenWatchIsAllThereIs() {
        assertFalse(tapOpensSheet(mayRecord = false, manages = false, saved = false))
        assertTrue(tapOpensSheet(mayRecord = true, manages = false, saved = false))
        assertTrue(tapOpensSheet(mayRecord = false, manages = true, saved = false))
        // Kids manage nothing, and still play what was recorded.
        assertTrue(tapOpensSheet(mayRecord = false, manages = false, saved = true))
        assertTrue(recordingSaved(mark("completed")) && recordingSaved(mark("stopped")) && recordingSaved(mark("interrupted")))
        assertFalse(recordingSaved(mark("recording")) || recordingSaved(mark("scheduled")) || recordingSaved(mark("failed")) || recordingSaved(null))
    }

    @Test fun anOpenSheetKeepsItsMarkWhenTheGuideLoadsAgain() {
        val channel = Channel(ref = "c1", title = "Harbor One")
        val airing = Programme(start = "2026-12-12T01:00:00Z", stop = "2026-12-12T02:00:00Z", title = "Harbor News")
        val made = mark("series", series = "s1")
        fun open(marks: Map<String, ProgrammeRecording?> = emptyMap(), rows: List<GuideRow> = emptyList()) = openMark(marks, rows, channel, airing, made)
        // Loading, or its channel isn't on the pages loaded so far.
        assertEquals(made, open())
        // Loaded again: the server's own mark, or none once it's gone.
        val served = made.copy(id = null, canDelete = null)
        assertEquals(served, open(rows = listOf(GuideRow(channel, listOf(airing.copy(recording = served))))))
        assertNull(open(rows = listOf(GuideRow(channel, listOf(airing)))))
        // Removed here since.
        assertNull(open(marks = mapOf(markKey(channel, airing) to null)))
    }

    /** The guide loads again under an open dialog, and another rule covers the airing now. */
    @Test fun aRuleReadForOneMarkSaysNothingAboutTheNext() {
        fun series(id: String) = ProgrammeRecording(state = "series", series = id)
        val a = series("a")
        val b = series("b")
        val ruleA = RecordingSeries("a", "Harbor News", owner = DvrOwner(displayName = "Sam"), mine = true, canDelete = true)
        val ruleB = RecordingSeries("b", "Harbor News", owner = DvrOwner(displayName = "Morgan"), mine = false, canDelete = true)
        assertTrue(recordingOwnerKnown(a, read = refOf(a)))
        assertEquals(true, ownedMark(a, null, ruleA).mine)
        // B still loading, or failed: A's answer is the last one read.
        assertFalse(recordingOwnerKnown(b, read = refOf(a)))
        assertEquals(b, ownedMark(b, null, ruleA))
        // B read, on a retry: Morgan's, and the question says so.
        assertTrue(recordingOwnerKnown(b, read = refOf(b)))
        val owned = ownedMark(b, null, ruleB)
        assertEquals("Morgan", Removal.scheduler(owned.mine, owned.owner?.name))
        assertTrue(recordingCanBeRemoved(owned))
        // The same for one recording after another.
        val other = Recording(id = "r2", title = "Harbor News", state = "recording", mine = true, canDelete = true)
        val first = mark("scheduled", mine = null, canDelete = null)
        assertEquals(first, ownedMark(first, other, null))
        assertFalse(recordingOwnerKnown(first, read = MarkRef("r2", null)))
    }

    @Test fun signOutSaysForHowMany() {
        assertEquals("Sign out of Reeltinee?", SignOutQuestion.title(everyone = false, device = "TV"))
        assertEquals("Sign everyone out of this TV?", SignOutQuestion.title(everyone = true, device = "TV"))
        assertEquals("Sign everyone out of this phone?", SignOutQuestion.title(everyone = true, device = "phone"))
        assertEquals("Sign everyone out of this tablet?", SignOutQuestion.title(everyone = true, device = "tablet"))
        assertEquals("Sign everyone out", SignOutQuestion.action(everyone = true))
        assertEquals("Everyone will need to sign in again with a code.", SignOutQuestion.detail(everyone = true))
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
        assertEquals("Recording", recordingBadge("recording"))
        assertEquals("Scheduled", recordingBadge("scheduled"))
        assertEquals("Failed", recordingBadge("failed"))
        assertNull(recordingBadge(null))
    }

    /** Cancel and Stop showed before the guide knew whose recording it was. */
    @Test fun actionsWaitUntilTheOwnerIsKnown() {
        // The guide's mark carries no can_delete: unknown until the recording is read.
        assertFalse(recordingOwnerKnown(mark("recording", mine = null, canDelete = null), read = null))
        assertTrue(recordingOwnerKnown(mark("recording", mine = null, canDelete = null), read = MarkRef("r1", null)))
        // A mark that says (one the dialog just made, or a newer server's) needs no read.
        assertTrue(recordingOwnerKnown(mark("scheduled"), read = null))
        assertTrue(recordingOwnerKnown(null, read = null))
        // Only a series rule so far: the rule has to be read.
        val rule = mark("series", series = "s1", mine = null, canDelete = null).copy(id = null)
        assertFalse(recordingOwnerKnown(rule, read = null))
        assertTrue(recordingOwnerKnown(rule, read = refOf(rule)))
    }
}
