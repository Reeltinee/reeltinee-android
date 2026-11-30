package io.github.reeltinee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The top bar's pill (labels vanished on a real TV box). */
class TopBarTest {
    @Test fun followsTheFocusedTabWhileTheRowHasFocus() {
        assertEquals("Home open, focus on Live TV", 1, pillTab(selected = 0, focused = 1, rowHasFocus = true))
    }

    @Test fun staysUnderTheOpenTabOnceFocusLeavesTheRow() {
        assertEquals(0, pillTab(selected = 0, focused = 1, rowHasFocus = false))
    }
}
