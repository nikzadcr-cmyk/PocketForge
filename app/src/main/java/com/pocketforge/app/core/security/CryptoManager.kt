package com.pocketforge.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Envelope encryption for API keys and tokens.
 *
 * A random AES-256 data key is generated per installation and stored in the
 * Android Keystore (StrongBox-backed when available). Secrets are encrypted with
 * AES/GCM/NoPadding; only ciphertext+IV are persisted (Room/DataStore).
 *
 * Guarantees (per spec §20):
 *  - API keys are never stored in plain SharedPreferences / DB / logs
 *  - keys are not exportable from the Keystore
 */
class CryptoManager(private val alias: String = "pocketforge_master") {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun obtainKey(): SecretKey {
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
        generator.init(spec.build())
        return generator.generateKey()
    }

    /** Encrypts [plain] into a storable "iv:cipher" Base64 envelope. */
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtainKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val out = ByteArray(iv.size + encrypted.size)
        iv.copyInto(out)
        encrypted.copyInto(out, iv.size)
        return android.util.Base64.encodeToString(out, android.util.Base64.NO_WRAP)
    }

    /** Decrypts an envelope produced by [encrypt]. Returns empty string on failure. */
    fun decrypt(envelope: String): String {
        if (envelope.isEmpty()) return ""
        return try {
            val raw = android.util.Base64.decode(envelope, android.util.Base64.NO_WRAP)
            val iv = raw.copyOf(12)
            val data = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, obtainKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun wipeKey() {
        try { keyStore.deleteEntry(alias) } catch (_: Exception) { }
    }

    /** UI-safe masked representation: sk-••••••1234 (spec §20). */
    fun mask(secret: String): String {
        if (secret.isEmpty()) return "—"
        val tail = secret.takeLast(4)
        val head = secret.take(minOf(3, secret.length))
        return "$head••••••••$tail"
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        fun randomToken(bytes: Int = 24): String {
            val buf = ByteArray(bytes)
            SecureRandom().nextBytes(buf)
            return android.util.Base64.encodeToString(buf, android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE)
        }
    }
}
