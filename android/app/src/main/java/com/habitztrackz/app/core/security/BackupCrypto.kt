package com.habitztrackz.app.core.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated password-based encryption (PBKDF2WithHmacSHA256 + AES-256-GCM)
 * for HabitzTrackz JSON backups.
 */
object BackupCrypto {

    private const val MAGIC_PREFIX = "HTZENC1:"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun isEncryptedPayload(payload: String): Boolean = payload.startsWith(MAGIC_PREFIX)

    fun encrypt(plainText: String, password: String): String {
        require(password.length >= 4) { "Backup password must be at least 4 characters." }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

        val combined = ByteArray(salt.size + iv.size + cipherBytes.size)
        System.arraycopy(salt, 0, combined, 0, salt.size)
        System.arraycopy(iv, 0, combined, salt.size, iv.size)
        System.arraycopy(cipherBytes, 0, combined, salt.size + iv.size, cipherBytes.size)

        return MAGIC_PREFIX + Base64.getEncoder().encodeToString(combined)
    }

    fun decrypt(encryptedPayload: String, password: String): String {
        require(isEncryptedPayload(encryptedPayload)) { "Not a valid encrypted HabitzTrackz backup." }
        val raw = Base64.getDecoder().decode(encryptedPayload.removePrefix(MAGIC_PREFIX).trim())
        require(raw.size > SALT_BYTES + IV_BYTES) { "Encrypted backup payload is corrupted or truncated." }

        val salt = raw.copyOfRange(0, SALT_BYTES)
        val iv = raw.copyOfRange(SALT_BYTES, SALT_BYTES + IV_BYTES)
        val cipherBytes = raw.copyOfRange(SALT_BYTES + IV_BYTES, raw.size)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, Charsets.UTF_8)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}
