package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.Ticket
import io.github.reeltinee.app.api.Trickplay
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrickplayMathTest {
    // 160x90 pictures every 10 s, 5 across and 4 down: 20 a sheet; 45 pictures on 3 sheets.
    private val t = Trickplay(width = 160, height = 90, tileWidth = 5, tileHeight = 4, count = 45, intervalMs = 10_000, sheets = 3)

    @Test fun indexIsTheThumbnailAtOrBeforeTheTime() {
        assertEquals(0, TrickplayMath.index(0, t))
        assertEquals(0, TrickplayMath.index(9_999, t))
        assertEquals(1, TrickplayMath.index(10_000, t))
        assertEquals(7, TrickplayMath.index(75_000, t))
    }

    @Test fun indexStaysWithinTheFirstAndLast() {
        assertEquals(0, TrickplayMath.index(-5_000, t))
        assertEquals(44, TrickplayMath.index(10_000_000, t))
        assertEquals(0, TrickplayMath.index(5_000, t.copy(intervalMs = 0)))
        assertEquals(0, TrickplayMath.index(5_000, t.copy(count = 0)))
    }

    @Test fun placeFindsSheetColumnAndRow() {
        assertEquals(ThumbPlace(0, 0, 0, 0), TrickplayMath.place(0, t))
        // Thumbnail 7: sheet 0, cell 7, column 2, row 1.
        assertEquals(ThumbPlace(7, 0, 320, 90), TrickplayMath.place(75_000, t))
        // Thumbnail 19 is the last cell of sheet 0; 20 starts sheet 1.
        assertEquals(ThumbPlace(19, 0, 640, 270), TrickplayMath.place(190_000, t))
        assertEquals(ThumbPlace(20, 1, 0, 0), TrickplayMath.place(200_000, t))
        // Thumbnail 44: sheet 2, cell 4, column 4, row 0.
        assertEquals(ThumbPlace(44, 2, 640, 0), TrickplayMath.place(999_000_000, t))
    }

    @Test fun sheetsNearAreTheOneAndItsNeighborsThatExist() {
        assertEquals(listOf(0, 1), TrickplayMath.sheetsNear(0, t))
        assertEquals(listOf(1, 2, 0), TrickplayMath.sheetsNear(1, t))
        assertEquals(listOf(2, 1), TrickplayMath.sheetsNear(2, t))
    }

    @Test fun evictDropsTheFarthestSheets() {
        assertEquals(emptyList<Int>(), TrickplayMath.evict(listOf(0, 1, 2), 1, 3))
        assertEquals(listOf(0), TrickplayMath.evict(listOf(0, 1, 2, 3), 2, 3))
        assertEquals(listOf(5), TrickplayMath.evict(listOf(1, 2, 3, 5), 2, 3))
    }

    @Test fun previewIsCenteredAndKeptInsideTheBar() {
        assertEquals(400f, TrickplayMath.left(500f, 1000f, 200f), 0.001f)
        assertEquals(0f, TrickplayMath.left(20f, 1000f, 200f), 0.001f)
        assertEquals(800f, TrickplayMath.left(990f, 1000f, 200f), 0.001f)
        assertEquals(0f, TrickplayMath.left(50f, 100f, 200f), 0.001f)
    }

    @Test fun sheetPathEscapesTheTicketId() {
        assertEquals("/api/v1/playback/abc/trickplay/2.jpg", TrickplayMath.sheetPath("abc", 2))
        assertEquals("/api/v1/playback/a%2Fb/trickplay/0.jpg", TrickplayMath.sheetPath("a/b", 0))
    }

    @Test fun ticketReadsTrickplayWhenThereIsSome() {
        val with = ReeltineeClient.json.decodeFromString<Ticket>(
            """{"id":"x","method":"direct","url":"/p","live":false,"trickplay":{"width":160,"height":90,"tile_width":5,"tile_height":4,"count":45,"interval_ms":10000,"sheets":3}}""",
        )
        assertEquals(t, with.trickplay)
        val without = ReeltineeClient.json.decodeFromString<Ticket>("""{"id":"x","method":"direct","url":"/p","live":false}""")
        assertNull(without.trickplay)
    }
}
