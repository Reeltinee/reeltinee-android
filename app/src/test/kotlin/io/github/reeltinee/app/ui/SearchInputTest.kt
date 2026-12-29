package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.ui.screens.DialogueSearch
import io.github.reeltinee.app.ui.screens.SEARCH_DEBOUNCE_MS
import io.github.reeltinee.app.ui.screens.applySearchKey
import io.github.reeltinee.app.ui.screens.filterMatchingChannels
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchInputTest {
    @Test fun namesNumbersAndSpaces() {
        val station = Channel("one", number = 12.0, title = "One TV")
        assertEquals(listOf(station), filterMatchingChannels(listOf(station, station), " ONE "))
        assertEquals(listOf(station), filterMatchingChannels(listOf(station), "12"))
        assertEquals(emptyList<Channel>(), filterMatchingChannels(listOf(station), "  "))
        val query = listOf("O", "N", "E", "SPACE", "SPACE", "T", "X", "BACK", "V").fold("", ::applySearchKey)
        assertEquals("ONE TV", query)
        assertEquals("", applySearchKey(query, "CLEAR"))
        assertEquals(250L, SEARCH_DEBOUNCE_MS)
        assertEquals(250L, DialogueSearch.DEBOUNCE_MS)
    }
}
