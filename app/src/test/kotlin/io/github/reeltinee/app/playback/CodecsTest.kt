package io.github.reeltinee.app.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecsTest {
    @Test fun theEmulatorsHostDecodersGoLast() {
        assertTrue(Codecs.isEmulatorHost("c2.goldfish.h264.decoder"))
        assertTrue(Codecs.isEmulatorHost("OMX.google.goldfish.vp9.decoder"))
        assertFalse(Codecs.isEmulatorHost("c2.android.avc.decoder"))
        assertFalse(Codecs.isEmulatorHost("c2.qti.avc.decoder"))
        assertFalse(Codecs.isEmulatorHost("OMX.amlogic.avc.decoder.awesome"))
    }
}
