package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.SearchResult
import io.github.reeltinee.app.ui.screens.SEARCH_RETRIES
import io.github.reeltinee.app.ui.screens.SEARCH_RETRY_MS
import io.github.reeltinee.app.ui.screens.searchUntilComplete
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRetryTest {
    private val film = LibraryItem(ref = "aio:bladerunner", kind = "movie", title = "Blade Runner")

    @Test fun asksAgainWhileASourceIsStillSearching() = runTest {
        var calls = 0
        var pending = 0
        val result = searchUntilComplete({
            calls++
            if (calls == 1) SearchResult(emptyList(), incomplete = true) else SearchResult(listOf(film))
        }) { pending++ }
        assertEquals(2, calls)
        assertEquals(1, pending)
        assertEquals(listOf(film), result.items)
        assertEquals(SEARCH_RETRY_MS, currentTime)
    }

    @Test fun givesUpAfterAFewTries() = runTest {
        var calls = 0
        val result = searchUntilComplete({ calls++; SearchResult(emptyList(), incomplete = true) })
        assertEquals(SEARCH_RETRIES + 1, calls)
        assertTrue(result.incomplete)
        assertTrue(result.items.isEmpty())
    }

    @Test fun aCompleteAnswerIsAskedOnce() = runTest {
        var calls = 0
        val result = searchUntilComplete({ calls++; SearchResult(listOf(film)) })
        assertEquals(1, calls)
        assertFalse(result.incomplete)
        assertEquals(0L, currentTime)
    }
}
