package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.SearchResult
import io.github.reeltinee.app.ui.screens.ReadyDismissals
import io.github.reeltinee.app.ui.screens.searchNote
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Failures Home and Search used to keep quiet (reeltinee-android issue 118). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadyDismissalsTest {
    @Test fun aDismissTheServerTakesStaysGone() = runTest {
        val d = ReadyDismissals(this) { }
        d.dismiss("n1")
        assertEquals(setOf("n1"), d.dismissed)
        advanceUntilIdle()
        assertEquals(setOf("n1"), d.dismissed)
        assertNull(d.error)
    }

    @Test fun aFailedDismissPutsTheCardBackAndSaysSo() = runTest {
        val d = ReadyDismissals(this) { throw IOException("offline") }
        d.dismiss("n1")
        assertEquals("the card leaves at once", setOf("n1"), d.dismissed)
        advanceUntilIdle()
        assertTrue(d.dismissed.isEmpty())
        assertEquals("Couldn't dismiss that. Try again.", d.error)
    }

    @Test fun signedOutIsTheAppsToHandle() = runTest {
        val d = ReadyDismissals(this) { throw ClientError.SignedOut() }
        d.dismiss("n1")
        advanceUntilIdle()
        assertNull(d.error)
    }

    @Test fun aSourceStillSearchingIsNotNothingCalled() {
        val film = LibraryItem(ref = "m1", kind = "movie", title = "Blade Runner")
        assertEquals("A source is still searching for \"blade\". Try again in a moment.", searchNote("blade", SearchResult(emptyList(), incomplete = true)))
        assertEquals("Nothing called \"blade\".", searchNote("blade", SearchResult(emptyList())))
        assertEquals("A source is still searching; more may show if you search again.", searchNote("blade", SearchResult(listOf(film), incomplete = true)))
        assertNull(searchNote("blade", SearchResult(listOf(film))))
    }
}
