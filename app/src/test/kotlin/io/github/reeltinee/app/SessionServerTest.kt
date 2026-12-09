package io.github.reeltinee.app

import io.github.reeltinee.app.api.ServerCompat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Change server, then a server: the one in use keeps its sign-in, another signs out. */
class SessionServerTest {
    private val current = "https://tv.example.com"

    private fun chosen(typed: String) = ServerCompat.normalize(typed)!!

    @Test fun theSameServerKeepsTheSignIn() {
        assertTrue(keepsSignIn(current, chosen("https://tv.example.com")))
    }

    @Test fun theSameServerTypedAnotherWayKeepsTheSignIn() {
        for (typed in listOf("tv.example.com", "TV.Example.com/", "https://tv.example.com:443", " tv.example.com/web/index.html ")) {
            assertTrue(typed, keepsSignIn(current, chosen(typed)))
        }
        assertTrue(keepsSignIn("http://10.0.0.5:8080", chosen("http://10.0.0.5:8080/")))
    }

    @Test fun anotherServerSignsOut() {
        for (typed in listOf("other.example.com", "http://tv.example.com", "https://tv.example.com:8443", "tv.example.org")) {
            assertFalse(typed, keepsSignIn(current, chosen(typed)))
        }
    }

    @Test fun noServerYetKeepsNothing() {
        assertFalse(keepsSignIn("", chosen("tv.example.com")))
    }
}
