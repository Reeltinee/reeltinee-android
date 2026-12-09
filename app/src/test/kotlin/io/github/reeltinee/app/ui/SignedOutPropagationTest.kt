package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.playback.SubtitleSearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Pair approval and subtitle search pass "signed out" on, as every other call does. */
class SignedOutPropagationTest {
    @Test fun pairApprovalSignsOutInsteadOfOfferingARetry() {
        var signedOut = 0
        val step = pairFailure(ClientError.SignedOut(), ApprovalStep.Approve("Living room")) { signedOut++ }
        assertNull(step)
        assertEquals(1, signedOut)
    }

    @Test fun pairApprovalStillOffersARetryOnOtherFailures() {
        var signedOut = 0
        val retry = ApprovalStep.Approve("Living room")
        val step = pairFailure(IOException("offline"), retry) { signedOut++ }
        assertEquals(ApprovalStep.Error("Couldn't complete TV sign-in. Try again.", retry = retry), step)
        val gone = pairFailure(ClientError.Server(404, "pairing_not_found", "Not found"), ApprovalStep.Lookup) { signedOut++ }
        assertTrue(gone is ApprovalStep.Error && gone.retry == null)
        assertEquals(0, signedOut)
    }

    @Test fun subtitleSearchAndDownloadSignOut() {
        for (download in listOf(false, true)) {
            val passed = mutableListOf<Throwable>()
            val e = ClientError.SignedOut()
            assertNull(SubtitleSearchText.failureOrSignOut(e, download) { passed += it })
            assertEquals(listOf<Throwable>(e), passed)
        }
    }

    @Test fun subtitleSearchStillSaysWhatWentWrongOtherwise() {
        val passed = mutableListOf<Throwable>()
        assertEquals(
            "Couldn't search for subtitles. Try again later.",
            SubtitleSearchText.failureOrSignOut(IOException("offline"), download = false) { passed += it },
        )
        assertEquals(emptyList<Throwable>(), passed)
    }
}
