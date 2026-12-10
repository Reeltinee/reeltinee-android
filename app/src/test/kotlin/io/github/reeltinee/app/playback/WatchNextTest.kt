package io.github.reeltinee.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WatchNextTest {
    @Test fun keepsWhatWasStoppedPartWay() {
        assertTrue(WatchNext.worthKeeping(30 * 60_000L, 100 * 60_000L))
        assertTrue(WatchNext.worthKeeping(5 * 60_000L, 0))
    }

    @Test fun dropsBarelyStartedAndFinished() {
        assertFalse(WatchNext.worthKeeping(30_000, 100 * 60_000L))
        assertFalse(WatchNext.worthKeeping(96 * 60_000L, 100 * 60_000L))
    }

    @Test fun postersAreBoundedAndHalfWrittenOnesGo() {
        val dir = Files.createTempDirectory("posters").toFile()
        try {
            val files = (0 until WatchNext.MAX_POSTERS + 5).map { i ->
                File(dir, "%032x.img".format(i)).apply { writeText("x"); setLastModified(1_000_000L + i * 1000L) }
            }
            val part = File(dir, "abc.img.part").apply { writeText("half") }
            // The oldest is the one just fetched (its time can lag): it stays all the same.
            WatchNext.prunePosters(dir, keep = files[0])
            val left = dir.listFiles()!!.map { it.name }.toSet()
            assertEquals(WatchNext.MAX_POSTERS, left.size)
            assertTrue(files[0].name in left)
            assertTrue(files.last().name in left)
            assertFalse(files[1].name in left)
            assertFalse(part.name in left)
        } finally {
            dir.deleteRecursively()
        }
    }
}
