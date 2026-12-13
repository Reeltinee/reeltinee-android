package io.github.reeltinee.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.ProviderException
import java.security.UnrecoverableKeyException

/**
 * One Keystore hiccup used to delete the key every person's token is sealed with, signing the
 * whole TV out (reeltinee-android issue 116). A passing failure is tried again; only a dead key goes.
 */
class KeystoreSealerRetryTest {
    private val sealed = byteArrayOf(1, 2, 3)

    @Test fun aPassingFailureIsTriedAgainAndKeepsTheKey() {
        var calls = 0
        var deleted = 0
        val out = KeystoreSealer.sealWithRetry(
            encrypt = { if (++calls == 1) throw ProviderException("Keystore busy") else sealed },
            deleteKey = { deleted++ }, pause = {},
        )
        assertArrayEquals(sealed, out)
        assertEquals(0, deleted)
    }

    @Test fun failuresThatKeepComingGiveUpWithoutDeletingTheKey() {
        var calls = 0
        var deleted = 0
        val out = KeystoreSealer.sealWithRetry(encrypt = { calls++; throw ProviderException("TEE") }, deleteKey = { deleted++ }, pause = {})
        assertNull(out)
        assertEquals(3, calls)
        assertEquals(0, deleted)
    }

    @Test fun aKeyThatNoLongerOpensIsReplaced() {
        var dead = true
        var deleted = 0
        val out = KeystoreSealer.sealWithRetry(
            encrypt = { if (dead) throw IllegalStateException("wrapped", UnrecoverableKeyException("gone")) else sealed },
            deleteKey = { deleted++; dead = false }, pause = {},
        )
        assertArrayEquals(sealed, out)
        assertEquals(1, deleted)
    }
}
