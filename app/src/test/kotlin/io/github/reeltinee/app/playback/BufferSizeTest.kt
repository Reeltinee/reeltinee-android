package io.github.reeltinee.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class BufferSizeTest {
    private val mib = 1024 * 1024

    @Test fun aLowMemoryDeviceBuffersLess() {
        assertEquals(32 * mib, PlayerController.targetBufferBytes(lowRam = true, memoryClassMb = 512))
        assertEquals(32 * mib, PlayerController.targetBufferBytes(lowRam = false, memoryClassMb = 192))
        assertEquals(32 * mib, PlayerController.targetBufferBytes(lowRam = false, memoryClassMb = 128))
    }

    @Test fun anyOtherDeviceBuffersMore() {
        assertEquals(64 * mib, PlayerController.targetBufferBytes(lowRam = false, memoryClassMb = 256))
    }
}
