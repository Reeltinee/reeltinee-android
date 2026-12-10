package io.github.reeltinee.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairLinkTest {
    private val origin = "https://media.example.com"
    private val expected = PairLink(origin, "ABCD-EFGH")
    private val fields = "s=https%3A%2F%2Fmedia.example.com&c=ABCD-EFGH"

    @Test fun parsesAndNormalizesAFragment() {
        assertEquals(
            expected,
            parsePairLink("HTTPS://REELTINEE.APP/pair/#s=HTTPS%3A%2F%2FMEDIA.EXAMPLE.COM%3A443%2Fpath%3Fq%3Dx%23top&c=ab+cd-ef%20gh"),
        )
    }

    @Test fun acceptsQueryFallbackAndPrefersFragment() {
        assertEquals(expected, parsePairLink("https://reeltinee.app/pair?$fields"))
        assertEquals(expected, parsePairLink("https://reeltinee.app/pair?s=http%3A%2F%2Fother.example&c=2345-6789#$fields"))
    }

    @Test fun rejectsWrongSchemeHostOrPath() {
        for (url in listOf(
            "http://reeltinee.app/pair",
            "https://reeltinee.app.example.com/pair",
            "https://user@reeltinee.app/pair",
            "https://reeltinee.app",
            "https://reeltinee.app/Pair",
            "https://reeltinee.app/pair/extra",
            "https://reeltinee.app/%70air",
        )) {
            assertNull(url, parsePairLink("$url#$fields"))
        }
    }

    @Test fun rejectsMissingMalformedAndInvalidCodes() {
        assertNull(parsePairLink("https://reeltinee.app/pair"))
        for (code in listOf("", "ABC-EFGH", "ABCDE-EFGH", "ABCD-IOL1", "ABCD-EFG0", "ABCD%09EFGH", "%GG")) {
            assertNull(code, parsePairLink("https://reeltinee.app/pair#s=$origin&c=$code"))
        }
    }

    @Test fun rejectsInvalidServerOrigins() {
        for (server in listOf("ftp://media.example.com", "https://user@media.example.com", "//media.example.com", "https://", "http://media.example.com:65536")) {
            assertNull(server, parsePairLink(pairLinkUrl(server, expected.code)))
        }
    }

    @Test fun roundTripsTheTvQrAndRetainsNonDefaultPorts() {
        assertEquals("https://reeltinee.app/pair#$fields", pairLinkUrl(origin, expected.code))
        for (server in listOf(origin, "http://10.0.0.8:8080", "https://[2001:db8::1]:8443")) {
            assertEquals(PairLink(server, expected.code), parsePairLink(pairLinkUrl(server, expected.code)))
        }
        assertEquals(PairLink("http://media.example.com", expected.code), parsePairLink(pairLinkUrl("http://media.example.com:80", expected.code)))
    }

    @Test fun comparesServerOrigins() {
        assertTrue(sameServer(origin, "HTTPS://MEDIA.EXAMPLE.COM:443/"))
        assertTrue(sameServer("http://media.example.com:80/", "http://media.example.com"))
        assertTrue(sameServer("http://media.example.com:8080", "HTTP://MEDIA.EXAMPLE.COM:8080/"))
        assertFalse(sameServer(origin, "http://media.example.com"))
        assertFalse(sameServer(origin, "https://media.example.com:80"))
        assertFalse(sameServer(origin, "https://other.example.com"))
        assertFalse(sameServer("invalid", "invalid"))
    }

    // Review: Continue watching's link can come from any app; its artwork only from the server.
    @Test fun aLinksArtworkComesOnlyFromTheServer() {
        assertEquals("/api/v1/items/m1/image", serverImage("/api/v1/items/m1/image", origin))
        assertEquals("https://media.example.com/img/a.jpg", serverImage("https://media.example.com/img/a.jpg", origin))
        for (bad in listOf("https://evil.example/a.jpg", "//evil.example/a.jpg", "/\\evil.example", "file:///sdcard/a.jpg", "http://media.example.com/a.jpg", "")) {
            assertNull(bad, serverImage(bad, origin))
        }
        assertNull(serverImage(null, origin))
    }
}
