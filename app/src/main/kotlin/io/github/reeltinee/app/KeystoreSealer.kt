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
        val sealed = runCatching { encrypt(plain) }.getOrElse {
            // A key the Keystore no longer opens (a restore, a reset): a fresh one.
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
                encrypt(plain)
            }.getOrNull()
        }
        if (sealed == null) {
            // The Keystore failed twice (a flaky TEE): no crash, and no old token left to read back.
            // This run stays signed in; the next start asks to sign in again.
            return null
        }
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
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
}

/** The people list, in the app's private preferences (left out of backups), where the one token was. */
class PrefsKeyValue(context: Context) : KeyValue {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        if (value == null) prefs.edit().remove(key).apply() else prefs.edit().putString(key, value).apply()
    }
}
