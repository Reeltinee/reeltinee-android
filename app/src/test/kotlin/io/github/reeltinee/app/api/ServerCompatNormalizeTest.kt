package io.github.reeltinee.app.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerCompatNormalizeTest {
    @Test fun aUserNameOrPasswordIsRefused() {
        assertNull(ServerCompat.normalize("https://morgan:secret@tv.example.com"))
        assertNull(ServerCompat.normalize("morgan@tv.example.com"))
        assertNull(ServerCompat.normalize("http://:secret@10.0.0.5:8080"))
        assertNull(ServerCompat.normalize("https://@tv.example.com"))
    }

    @Test fun onlyTheOriginIsKept() {
        assertEquals("https://tv.example.com", ServerCompat.normalize("https://tv.example.com/web/index.html"))
        assertEquals("http://10.0.0.5:8080", ServerCompat.normalize("http://10.0.0.5:8080/pair?code=ABCD#x"))
        assertEquals("https://tv.example.com", ServerCompat.normalize("tv.example.com/api/v1/"))
    }

    @Test fun theDefaultPortGoesAndIPv6KeepsItsBrackets() {
        assertEquals("https://tv.example.com", ServerCompat.normalize("https://tv.example.com:443"))
        assertEquals("http://[fd00::5]:8080", ServerCompat.normalize("http://[fd00::5]:8080/"))
    }
}
