package io.github.reeltinee.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings, Help opens the website's help pages (a QR code on a TV); the site keeps that address. */
class HelpTest {
    @Test
    fun opensTheWebsitesHelpPages() {
        assertEquals("https://reeltinee.app/help/", Help.URL)
        assertTrue(Help.URL.removePrefix("https://").startsWith(Help.SHOWN))
    }
}
