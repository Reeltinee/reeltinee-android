package io.github.reeltinee.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Refresh tokens sealed with an AES key that never leaves the Android Keystore. A token that
 * no longer opens (a restored device, a lost key) reads as signed out. The same key and format
 * as the one token an install from before people kept, so that token moves over as it is.
 */
object KeystoreSealer : Sealer {
    @Synchronized
    override fun open(sealed: String): String? = runCatching {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()

    @Synchronized
    override fun seal(plain: String): String? {
        val sealed = sealWithRetry(
            encrypt = { encrypt(plain) },
            // A key the Keystore no longer opens (a restore, a reset): a fresh one. Every person's
            // token is sealed with this key, so it goes only when it is really dead.
            deleteKey = { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) },
        )
        if (sealed == null) {
            // The Keystore kept failing (a flaky TEE): no crash, and no old token left to read back.
            // This run stays signed in; the next start asks to sign in again.
            return null
        }
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    /**
     * Seals with [encrypt], trying a transient Keystore failure again a few times. Only a key that
     * really no longer opens ([keyIsDead]) is deleted (with [deleteKey]) for a fresh one: one hiccup
     * mustn't make every person's sealed token unreadable and sign the whole TV out.
     */
    internal fun sealWithRetry(encrypt: () -> ByteArray, deleteKey: () -> Unit, pause: (Int) -> Unit = { Thread.sleep(50L * it) }): ByteArray? {
        for (attempt in 1..TRIES) {
            try {
                return encrypt()
            } catch (e: Exception) {
                if (keyIsDead(e)) {
                    return runCatching { deleteKey(); encrypt() }.getOrNull()
                }
                if (attempt < TRIES) pause(attempt)
            }
        }
        return null
    }

    /** Whether [e] says the key itself is gone for good (invalidated, unrecoverable), not a passing failure. */
    internal fun keyIsDead(e: Throwable): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is android.security.keystore.KeyPermanentlyInvalidatedException || c is java.security.UnrecoverableKeyException) return true
            c = c.cause
        }
        return false
    }

    private fun encrypt(token: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private const val ALIAS = "reeltinee.session"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TRIES = 3
}

/** The people list, in the app's private preferences (left out of backups), where the one token was. */
class PrefsKeyValue(context: Context) : KeyValue {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        if (value == null) prefs.edit().remove(key).apply() else prefs.edit().putString(key, value).apply()
    }
}
