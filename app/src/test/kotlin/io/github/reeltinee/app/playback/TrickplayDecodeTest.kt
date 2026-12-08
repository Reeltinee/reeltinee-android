package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.Trickplay
import org.junit.Assert.assertEquals
import org.junit.Test

class TrickplayDecodeTest {
    // 320x180 pictures, 10 across and 10 down: a 3200x1800 sheet.
    private val t = Trickplay(width = 320, height = 180, tileWidth = 10, tileHeight = 10, count = 250, intervalMs = 10_000, sheets = 3)

    @Test fun aSheetShrinksSoOnePictureIsAsWideAsItsDrawn() {
        assertEquals(0.875f, TrickplayMath.decodeScale(280f, t), 0.0001f)
        assertEquals(Pair(2800, 1575), TrickplayMath.sheetSize(t, 0.875f))
    }

    @Test fun aSheetIsNeverEnlarged() {
        assertEquals(1f, TrickplayMath.decodeScale(600f, t), 0f)
        assertEquals(Pair(3200, 1800), TrickplayMath.sheetSize(t, 1f))
    }

    @Test fun nothingToMeasureKeepsTheFullSize() {
        assertEquals(1f, TrickplayMath.decodeScale(0f, t), 0f)
        assertEquals(1f, TrickplayMath.decodeScale(200f, t.copy(width = 0)), 0f)
    }
}
