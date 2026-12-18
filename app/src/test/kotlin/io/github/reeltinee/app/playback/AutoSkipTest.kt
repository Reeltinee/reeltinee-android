package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.Segment
import io.github.reeltinee.app.api.Ticket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

// The cases of the web player's autoSkipEntered (reeltinee web/src/lib/player.test.ts).
class AutoSkipTest {
    private val intro = Segment("intro", 60_000, 90_000)
    private val credits = Segment("credits", 1_200_000, 1_300_000)
    private fun ticket(autoSkip: List<String>? = listOf("intro"), live: Boolean = false) =
        Ticket(id = "t", method = "hls", url = "/p", live = live, segments = listOf(intro, credits), autoSkip = autoSkip)

    @Test fun playingIntoTheIntroSkipsIt() {
        assertEquals(intro, AutoSkip.entered(ticket(), 59_800, 60_050, emptySet()))
        assertEquals(intro, AutoSkip.entered(ticket(), 57_500, 60_400, emptySet()))
    }

    @Test fun aSeekIntoTheIntroDoesNot() {
        // A jump bigger than a step, from before it; and any move from inside or after it.
        assertNull(AutoSkip.entered(ticket(), 30_000, 65_000, emptySet()))
        assertNull(AutoSkip.entered(ticket(), 120_000, 65_000, emptySet()))
        assertNull(AutoSkip.entered(ticket(), 61_000, 61_250, emptySet()))
    }

    @Test fun aPlayStartingAtTheIntroSkipsIt() {
        assertEquals(intro, AutoSkip.entered(ticket(), null, 60_000, emptySet()))
        assertEquals(intro, AutoSkip.entered(ticket(), null, 61_500, emptySet()))
        assertNull(AutoSkip.entered(ticket(), null, 61_501, emptySet()))
    }

    @Test fun itsLastSecondIsLeftAlone() {
        assertNull(AutoSkip.entered(ticket(), null, 89_000, emptySet()))
        assertNull(AutoSkip.entered(Ticket("t", "hls", "/p", false, segments = listOf(Segment("intro", 0, 1_000)), autoSkip = listOf("intro")), null, 0, emptySet()))
    }

    @Test fun eachSegmentSkipsOnceSoUndoStaysUndone() {
        assertNull(AutoSkip.entered(ticket(), 59_800, 60_050, setOf(60_000L)))
    }

    @Test fun onlyTheKindsTheTicketNamesAndNeverLive() {
        assertNull(AutoSkip.entered(ticket(autoSkip = null), 59_800, 60_050, emptySet()))
        assertNull(AutoSkip.entered(ticket(autoSkip = emptyList()), 59_800, 60_050, emptySet()))
        assertNull(AutoSkip.entered(ticket(live = true), 59_800, 60_050, emptySet()))
        assertNull(AutoSkip.entered(ticket(), 1_199_800, 1_200_050, emptySet()))
        assertNull(AutoSkip.entered(null, 59_800, 60_050, emptySet()))
    }

    @Test fun theNoticeWaitsForTheSeekToLand() {
        // Still asking the server, or the player reloading: not yet.
        assertFalse(AutoSkip.landed(90_000, 90_000, seeking = true, loading = false))
        assertFalse(AutoSkip.landed(90_000, 90_000, seeking = false, loading = true))
        // Landed at the intro's end, or a moment after it.
        assertTrue(AutoSkip.landed(90_000, 90_000, seeking = false, loading = false))
        assertTrue(AutoSkip.landed(90_000, 91_500, seeking = false, loading = false))
        assertFalse(AutoSkip.landed(90_000, 92_000, seeking = false, loading = false))
        // A jump clamped short (a converted play's loaded 8 s): no notice over a playing intro.
        assertFalse(AutoSkip.landed(90_000, 68_000, seeking = false, loading = false))
    }

    @Test fun settingsLabelsSayTheServersSetting() {
        assertEquals("Server default (on)", AutoSkip.choiceLabel("default", true))
        assertEquals("Server default (off)", AutoSkip.choiceLabel("default", false))
        assertEquals("Server default", AutoSkip.choiceLabel("default", null))
        assertEquals("On", AutoSkip.choiceLabel("on", true))
        assertEquals("Off", AutoSkip.choiceLabel("off", true))
    }

    @Test fun aCommunityIntroOnlyShowsTheButton() {
        // IntroDB's or SkipDB's times: the button shows (with its caption), the player never skips by itself.
        val community = Segment("intro", 60_000, 90_000, credit = "IntroDB", creditText = "Contains data from IntroDB")
        val t = Ticket(id = "t", method = "hls", url = "/p", live = false, segments = listOf(community, credits), autoSkip = listOf("intro"))
        assertNull(AutoSkip.entered(t, 59_800, 60_050, emptySet()))
        assertNull(AutoSkip.entered(t, null, 60_000, emptySet()))
        // The source's own intro beside it still skips.
        val own = Segment("intro", 200_000, 230_000)
        val both = t.copy(segments = listOf(community, own))
        assertEquals(own, AutoSkip.entered(both, 199_800, 200_050, emptySet()))
    }

    @Test fun aCreditedSegmentSaysWhereItsTimesCameFrom() {
        assertEquals("Skip times from SkipDB", Segment("credits", 0, 10_000, credit = "SkipDB").creditCaption)
        assertNull(Segment("intro", 0, 10_000).creditCaption)
        assertNull(Segment("intro", 0, 10_000, credit = " ").creditCaption)
    }
}
