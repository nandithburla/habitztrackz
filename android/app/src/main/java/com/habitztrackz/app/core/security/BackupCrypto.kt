package com.habitztrackz.app.core.security

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated password-based encryption (PBKDF2WithHmacSHA256 + AES-256-GCM) for backups.
 *
 * Formats:
 *  - HTZENC2 (current): "HTZENC2:" + base64( iterations[4] | salt[16] | iv[12] | ciphertext+tag )
 *  - HTZENC1 (V1.0 legacy, read-only): "HTZENC1:" + base64( salt[16] | iv[12] | ciphertext+tag ), 120k iterations
 * The magic prefix is bound as GCM associated data in v2, so it cannot be swapped.
 */
object BackupCrypto {

    private const val PREFIX_V1 = "HTZENC1:"
    private const val PREFIX_V2 = "HTZENC2:"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val LEGACY_ITERATIONS = 120_000
    const val ITERATIONS = 310_000
    private const val MAX_ITERATIONS = 5_000_000
    private const val KEY_BITS = 256
    const val MIN_PASSWORD_LENGTH = 8

    fun isEncryptedPayload(payload: String): Boolean =
        payload.startsWith(PREFIX_V2) || payload.startsWith(PREFIX_V1)

    fun encrypt(plainText: String, password: String): String {
        require(password.length >= MIN_PASSWORD_LENGTH) {
            "Backup password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(PREFIX_V2.toByteArray(Charsets.US_ASCII))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

        val out = ByteBuffer.allocate(4 + SALT_BYTES + IV_BYTES + cipherBytes.size)
            .putInt(ITERATIONS).put(salt).put(iv).put(cipherBytes).array()
        return PREFIX_V2 + Base64.getEncoder().encodeToString(out)
    }

    fun decrypt(encryptedPayload: String, password: String): String {
        val payload = encryptedPayload.trim()
        return when {
            payload.startsWith(PREFIX_V2) -> {
                val raw = Base64.getDecoder().decode(payload.removePrefix(PREFIX_V2))
                require(raw.size > 4 + SALT_BYTES + IV_BYTES + TAG_BITS / 8) { "Encrypted backup is corrupted or truncated." }
                val buf = ByteBuffer.wrap(raw)
                val iterations = buf.int
                require(iterations in LEGACY_ITERATIONS..MAX_ITERATIONS) { "Encrypted backup header is invalid." }
                val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
                val iv = ByteArray(IV_BYTES).also { buf.get(it) }
                val ct = ByteArray(buf.remaining()).also { buf.get(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(PREFIX_V2.toByteArray(Charsets.US_ASCII))
                String(cipher.doFinal(ct), Charsets.UTF_8)
            }
            payload.startsWith(PREFIX_V1) -> {
                val raw = Base64.getDecoder().decode(payload.removePrefix(PREFIX_V1))
                require(raw.size > SALT_BYTES + IV_BYTES) { "Encrypted backup is corrupted or truncated." }
                val salt = raw.copyOfRange(0, SALT_BYTES)
                val iv = raw.copyOfRange(SALT_BYTES, SALT_BYTES + IV_BYTES)
                val ct = raw.copyOfRange(SALT_BYTES + IV_BYTES, raw.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, LEGACY_ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
                String(cipher.doFinal(ct), Charsets.UTF_8)
            }
            else -> throw IllegalArgumentException("Not a valid encrypted HabitzTrackz backup.")
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        try {
            val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
