package io.github.reeltinee.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    @Test fun aFourKHdrBoxGetsHevcTenBitWithHdrAndDolbyAudio() {
        val p = Profiles.from(Capabilities(setOf("video/avc", "video/hevc", "video/av01", "audio/ac3", "audio/eac3"), true, true, true, 2160))
        val hevc = p.video.single { it.codec == "hevc" }
        assertEquals(10, hevc.maxBitDepth)
        assertEquals(listOf("hdr10", "hlg"), hevc.hdr)
        assertTrue(p.audio.any { it.codec == "eac3" })
        assertEquals(2160, p.maxHeight)
        assertTrue("hls" in p.containers)
    }

    @Test fun aScreenWithoutHdrAsksForToneMappingAndOnlyItsOwnDecoders() {
        val p = Profiles.from(Capabilities(setOf("video/avc", "video/hevc"), false, false, false, 1080))
        assertNull(p.video.single { it.codec == "hevc" }.hdr)
        assertEquals(8, p.video.single { it.codec == "hevc" }.maxBitDepth)
        assertFalse(p.video.any { it.codec == "av1" })
        assertFalse(p.audio.any { it.codec == "ac3" })
        assertTrue(p.video.any { it.codec == "h264" })
    }

    @Test fun aDeviceWhoseDecodersCantBeReadGetsH264At1080() {
        val c = Profiles.readOrBasic { throw IllegalStateException("codec list") }
        val p = Profiles.from(c)
        assertEquals(listOf("h264"), p.video.map { it.codec })
        assertEquals(1080, p.maxHeight)
    }
}
