package io.github.reeltinee.app.playback

import io.github.reeltinee.app.playback.CaptionLook.Companion.BLACK
import io.github.reeltinee.app.playback.CaptionLook.Companion.TRANSPARENT
import io.github.reeltinee.app.playback.CaptionLook.Companion.WHITE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionLookTest {
    private val yellow = 0xFFFFFF00.toInt()
    private val blue = 0x800000FF.toInt()

    @Test fun captionPreferencesOffKeepTheAppsLook() {
        assertEquals(CaptionLook.APP, CaptionLook.from(SystemCaptionStyle.OFF))
        // Off is only a hint: a chosen style and size don't apply until the person turns it on.
        val chosenButOff = SystemCaptionStyle(enabled = false, fontScale = 2f, foreground = yellow, edgeType = CaptionLook.EDGE_OUTLINE)
        assertEquals(CaptionLook.APP, CaptionLook.from(chosenButOff))
    }

    @Test fun androidsStockStyleKeepsTheAppsLookAtTheChosenSize() {
        val stock = SystemCaptionStyle(enabled = true, fontScale = 1.5f, foreground = WHITE, background = BLACK, window = TRANSPARENT, edgeType = CaptionLook.EDGE_NONE)
        assertEquals(CaptionLook.APP.copy(scale = 1.5f), CaptionLook.from(stock))
        assertEquals(CaptionLook.APP, CaptionLook.from(SystemCaptionStyle(enabled = true)))
    }

    @Test fun theSizeStaysWithinAndroidsRange() {
        assertEquals(0.25f, CaptionLook.from(SystemCaptionStyle(enabled = true, fontScale = 0.1f)).scale)
        assertEquals(4f, CaptionLook.from(SystemCaptionStyle(enabled = true, fontScale = 9f)).scale)
        assertEquals(1f, CaptionLook.from(SystemCaptionStyle(enabled = true, fontScale = Float.NaN)).scale)
        assertEquals(1f, CaptionLook.from(SystemCaptionStyle(enabled = true, fontScale = 0f)).scale)
    }

    @Test fun chosenColorsReplaceTheAppsBox() {
        val look = CaptionLook.from(SystemCaptionStyle(enabled = true, foreground = yellow, background = blue, window = TRANSPARENT))
        assertEquals(yellow, look.text)
        assertEquals(blue, look.lineBackground)
        assertEquals(TRANSPARENT, look.box)
        assertTrue(look.layers.isEmpty())
        assertFalse(look.systemFont)
    }

    @Test fun aWindowColorFillsTheBox() {
        val look = CaptionLook.from(SystemCaptionStyle(enabled = true, background = TRANSPARENT, window = blue))
        assertEquals(blue, look.box)
        assertEquals(TRANSPARENT, look.lineBackground)
        assertEquals(WHITE, look.text)
    }

    @Test fun onlyATextColorKeepsTheAppsBox() {
        val look = CaptionLook.from(SystemCaptionStyle(enabled = true, foreground = yellow))
        assertEquals(yellow, look.text)
        assertEquals(CaptionLook.APP.box, look.box)
        assertEquals(TRANSPARENT, look.lineBackground)
    }

    @Test fun edgeTypesMatchMedia3sPainter() {
        val red = 0xFFFF0000.toInt()
        assertEquals(listOf(CaptionLayer(outline = true, color = red)), CaptionLook.layers(CaptionLook.EDGE_OUTLINE, red))
        assertEquals(listOf(CaptionLayer(false, red, 2f, 2f, 2f)), CaptionLook.layers(CaptionLook.EDGE_DROP_SHADOW, red))
        assertEquals(listOf(CaptionLayer(false, WHITE, -1f, -1f, 1f), CaptionLayer(false, red, 1f, 1f, 1f)), CaptionLook.layers(CaptionLook.EDGE_RAISED, red))
        assertEquals(listOf(CaptionLayer(false, red, -1f, -1f, 1f), CaptionLayer(false, WHITE, 1f, 1f, 1f)), CaptionLook.layers(CaptionLook.EDGE_DEPRESSED, red))
        assertTrue(CaptionLook.layers(CaptionLook.EDGE_NONE, red).isEmpty())
        assertTrue(CaptionLook.layers(CaptionLook.EDGE_UNSPECIFIED, red).isEmpty())
    }

    @Test fun anEdgeWithoutAColorIsBlackAndATypefaceIsUsed() {
        val look = CaptionLook.from(SystemCaptionStyle(enabled = true, edgeType = CaptionLook.EDGE_OUTLINE, hasTypeface = true))
        assertEquals(listOf(CaptionLayer(outline = true, color = BLACK)), look.layers)
        assertTrue(look.systemFont)
        // Neither background nor window chosen: the app's box stays behind the outlined text.
        assertEquals(CaptionLook.APP.box, look.box)
    }
}
