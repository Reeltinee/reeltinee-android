package io.github.reeltinee.app

import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.ui.approvalWaits
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pairing guards from the GPT Astra review (reeltinee-android issues 115 and 117). */
class PairingGuardTest {
    private fun pairing(server: String) =
        Pairing(ReeltineeClient.forAddress("https://tv.example.com", TokenStore.Memory(), okhttp3.OkHttpClient()), TokenStore.Memory(), server)

    @Test fun aPairingBelongsOnlyToTheServerItWasMadeWith() {
        assertTrue(pairing("https://tv.example.com").belongsTo("https://tv.example.com"))
        // Use another server while the approval was under way: the old server's sign-in isn't kept.
        assertFalse(pairing("https://tv.example.com").belongsTo("https://other.example.com"))
        assertFalse(pairing("").belongsTo(""))
    }

    @Test fun aTvApprovalWaitsBehindWhosWatching() {
        assertTrue(approvalWaits(Phase.SignedIn, picker = "k1", step = null))
        assertTrue(approvalWaits(Phase.SignedIn, picker = null, step = PeopleStep.Panel))
        assertFalse(approvalWaits(Phase.SignedIn, picker = null, step = null))
        // Signed out, the dialog offers the browser instead: nothing to wait for.
        assertFalse(approvalWaits(Phase.SignedOut, picker = "k1", step = null))
    }
}
