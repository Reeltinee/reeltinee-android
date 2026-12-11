package io.github.reeltinee.app.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import io.github.reeltinee.app.playback.CaptionLook.Companion.BLACK
import io.github.reeltinee.app.playback.CaptionLook.Companion.WHITE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HdrSubtitlesTest {
    @Test fun theChoicesAndDefault() {
        assertEquals(listOf(100, 85, 70, 55), HdrSubtitles.CHOICES)
        assertEquals(70, HdrSubtitles.choice(null))
        assertEquals(70, HdrSubtitles.choice(42))
        assertEquals(55, HdrSubtitles.choice(55))
        assertEquals(100, HdrSubtitles.choice(100))
    }

    @Test fun onlyPqAndHlgAreHdr() {
        assertTrue(HdrSubtitles.isHdr(C.COLOR_TRANSFER_ST2084))
        assertTrue(HdrSubtitles.isHdr(C.COLOR_TRANSFER_HLG))
        assertFalse(HdrSubtitles.isHdr(C.COLOR_TRANSFER_SDR))
        assertFalse(HdrSubtitles.isHdr(C.COLOR_TRANSFER_SRGB))
        assertFalse(HdrSubtitles.isHdr(Format.NO_VALUE))
        assertFalse(HdrSubtitles.isHdr(null))
    }

    @Test fun dimsOnlyHdrVideoOnAnHdrScreen() {
        assertEquals(0.7f, HdrSubtitles.brightness(70, C.COLOR_TRANSFER_ST2084, screenHdr = true))
        assertEquals(0.55f, HdrSubtitles.brightness(55, C.COLOR_TRANSFER_HLG, screenHdr = true))
        // The server tone-maps for an SDR screen, and SDR video never dims.
        assertEquals(1f, HdrSubtitles.brightness(55, C.COLOR_TRANSFER_ST2084, screenHdr = false))
        assertEquals(1f, HdrSubtitles.brightness(55, C.COLOR_TRANSFER_SDR, screenHdr = true))
        assertEquals(1f, HdrSubtitles.brightness(55, null, screenHdr = true))
        assertEquals(1f, HdrSubtitles.brightness(100, C.COLOR_TRANSFER_HLG, screenHdr = true))
        // A stored value that isn't a choice falls back to the default.
        assertEquals(0.7f, HdrSubtitles.brightness(3, C.COLOR_TRANSFER_HLG, screenHdr = true))
    }

    @Test fun dimScalesRgbAndKeepsAlpha() {
        assertEquals(0xFFB3B3B3.toInt(), HdrSubtitles.dim(WHITE, 0.7f))
        assertEquals(0x808C8C8C.toInt(), HdrSubtitles.dim(0x80FFFFFF.toInt(), 0.55f))
        assertEquals(0xFFB38C00.toInt(), HdrSubtitles.dim(0xFFFFC800.toInt(), 0.7f))
        assertEquals(BLACK, HdrSubtitles.dim(BLACK, 0.55f))
        assertEquals(WHITE, HdrSubtitles.dim(WHITE, 1f))
        assertEquals(WHITE, HdrSubtitles.dim(WHITE, Float.NaN))
        assertEquals(0xFF000000.toInt(), HdrSubtitles.dim(WHITE, -1f))
    }

    @Test fun applyDimsTextAndEdgesButNotTheBackgrounds() {
        val raised = CaptionLook.from(SystemCaptionStyle(enabled = true, background = 0xFF202020.toInt(), window = 0x80000000.toInt(), edgeType = CaptionLook.EDGE_RAISED))
        val dimmed = HdrSubtitles.apply(raised, 0.7f)
        assertEquals(0xFFB3B3B3.toInt(), dimmed.text)
        assertEquals(raised.lineBackground, dimmed.lineBackground)
        assertEquals(raised.box, dimmed.box)
        assertEquals(listOf(0xFFB3B3B3.toInt(), BLACK), dimmed.layers.map { it.color })
        assertEquals(raised.layers.map { it.dx }, dimmed.layers.map { it.dx })
        assertEquals(raised.scale, dimmed.scale)

        assertEquals(CaptionLook.APP.box, HdrSubtitles.apply(CaptionLook.APP, 0.55f).box)
        assertSame(CaptionLook.APP, HdrSubtitles.apply(CaptionLook.APP, 1f))
    }
}
