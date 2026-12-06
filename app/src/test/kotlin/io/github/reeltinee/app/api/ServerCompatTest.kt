package io.github.reeltinee.app.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerCompatTest {
    private fun info(version: String, api: String = "1") = ServerInfo("Reeltinee", version, api)

    @Test fun releasesAtOrAboveTheMinimumAreSupported() {
        assertEquals(ServerCompat.Verdict.Supported, ServerCompat.check(info("v0.21.0")))
        assertEquals(ServerCompat.Verdict.Supported, ServerCompat.check(info("v1.0.0")))
        assertEquals(ServerCompat.Verdict.Supported, ServerCompat.check(info("0.25.3-rc.1")))
    }

    @Test fun olderReleasesAreTooOld() {
        assertEquals(ServerCompat.Verdict.TooOld("v0.20.9"), ServerCompat.check(info("v0.20.9")))
    }

    @Test fun buildsThatAreNotReleasesCountAsCurrent() {
        assertEquals(ServerCompat.Verdict.Supported, ServerCompat.check(info("dev")))
        assertEquals(ServerCompat.Verdict.Supported, ServerCompat.check(info("sha-abc123")))
    }

    @Test fun anotherApiVersionIsRefused() {
        assertEquals(ServerCompat.Verdict.OtherApi("2"), ServerCompat.check(info("v9.0.0", "2")))
    }

    @Test fun addressesAreNormalized() {
        assertEquals("https://tv.example.com", ServerCompat.normalize(" tv.example.com/ "))
        assertEquals("http://10.0.0.5:8080", ServerCompat.normalize("http://10.0.0.5:8080"))
        assertNull(ServerCompat.normalize(""))
        assertNull(ServerCompat.normalize("ftp://x"))
        assertNull(ServerCompat.normalize("https://"))
        assertNull(ServerCompat.normalize("tv.example.com:99999"))
    }
}
