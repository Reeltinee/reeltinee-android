package io.github.reeltinee.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectLinkTest {
    private val origin = "https://media.example.com"

    @Test fun parsesAndNormalizesTheOrigin() {
        assertEquals(origin, parseConnectLink("https://reeltinee.app/connect#s=https%3A%2F%2Fmedia.example.com"))
        assertEquals(origin, parseConnectLink("HTTPS://REELTINEE.APP/connect/#s=HTTPS%3A%2F%2FMEDIA.EXAMPLE.COM%3A443%2F"))
        assertEquals(origin, parseConnectLink("https://reeltinee.app/connect?s=https%3A%2F%2Fmedia.example.com"))
        assertEquals("http://10.0.0.8:8080", parseConnectLink("https://reeltinee.app/connect#s=http%3A%2F%2F10.0.0.8%3A8080"))
    }

    @Test fun roundTrips() {
        assertEquals("https://reeltinee.app/connect#s=https%3A%2F%2Fmedia.example.com", connectLinkUrl(origin))
        for (server in listOf(origin, "http://10.0.0.8:8080", "https://[2001:db8::1]:8443")) {
            assertEquals(server, parseConnectLink(connectLinkUrl(server)))
        }
    }

    @Test fun refusesAnythingButABareOrigin() {
        for (server in listOf(
            "https://media.example.com/path",
            "https://media.example.com/?q=x",
            "https://media.example.com/%23top",
            "https://user:pass@media.example.com",
            "ftp://media.example.com",
            "javascript:alert(1)",
            "//media.example.com",
            "https://",
            "media.example.com",
            "http://media.example.com:65536",
        )) {
            val encoded = java.net.URLEncoder.encode(server, "UTF-8")
            assertNull(server, parseConnectLink("https://reeltinee.app/connect#s=$encoded"))
        }
        assertNull(parseConnectLink("https://reeltinee.app/connect"))
        assertNull(parseConnectLink("https://reeltinee.app/connect#s=%GG"))
    }

    @Test fun refusesWrongSchemeHostOrPath() {
        val fields = "s=https%3A%2F%2Fmedia.example.com"
        for (url in listOf(
            "http://reeltinee.app/connect",
            "https://reeltinee.app.example.com/connect",
            "https://user@reeltinee.app/connect",
            "https://reeltinee.app/Connect",
            "https://reeltinee.app/connect/extra",
            "https://reeltinee.app/pair",
        )) {
            assertNull(url, parseConnectLink("$url#$fields"))
        }
    }
}
