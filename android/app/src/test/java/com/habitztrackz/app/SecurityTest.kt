package com.habitztrackz.app

import com.habitztrackz.app.core.security.BackupCrypto
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.data.repository.BackupRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.AEADBadTagException

class SecurityTest {

    @Test fun backupEncryptionRoundTripsAndUsesRandomSalt() {
        val plain = """{"appId":"com.habitztrackz.app","habits":[{"name":"Read 20 min"}]}"""
        val a = BackupCrypto.encrypt(plain, "correct horse")
        val b = BackupCrypto.encrypt(plain, "correct horse")
        assertTrue(a.startsWith("HTZENC2:"))
        assertNotEquals(a, b)
        assertFalse(a.contains("Read 20 min"))
        assertEquals(plain, BackupCrypto.decrypt(a, "correct horse"))
    }

    @Test fun wrongPasswordOrTamperingIsRejected() {
        val enc = BackupCrypto.encrypt("secret journal", "password123")
        assertThrows(AEADBadTagException::class.java) { BackupCrypto.decrypt(enc, "password124") }
        val raw = Base64.getDecoder().decode(enc.removePrefix("HTZENC2:"))
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 1).toByte()
        val tampered = "HTZENC2:" + Base64.getEncoder().encodeToString(raw)
        assertThrows(AEADBadTagException::class.java) { BackupCrypto.decrypt(tampered, "password123") }
    }

    @Test fun shortPasswordsAndGarbageAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.encrypt("x", "short") }
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.decrypt("HTZENC2:AAAA", "password123") }
        assertThrows(IllegalArgumentException::class.java) { BackupCrypto.decrypt("not a backup", "password123") }
    }

    @Test fun relockHonoursGracePeriodAndFailsClosed() {
        assertTrue(BiometricAuthManager.shouldRelock(1_000, 1_000, 0))
        assertFalse(BiometricAuthManager.shouldRelock(1_000, 20_000, 30))
        assertTrue(BiometricAuthManager.shouldRelock(1_000, 31_000, 30))
        assertTrue(BiometricAuthManager.shouldRelock(50_000, 1_000, 300)) // clock went backwards
    }

    @Test fun restoredPhotoNamesAreSanitised() {
        assertTrue(BackupRepository.isSafePhotoName("img_3f2a.jpg"))
        listOf("../../databases/habitztrackz_v1.db", "..jpg", ".hidden.jpg", "a/b.jpg", "x.apk", "", "img.jpg\u0000.png")
            .forEach { assertFalse(it, BackupRepository.isSafePhotoName(it)) }
    }

    @Test fun onlyRealImageBytesAreRestored() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + ByteArray(20)
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()) + ByteArray(20)
        assertTrue(BackupRepository.looksLikeImage(jpeg))
        assertTrue(BackupRepository.looksLikeImage(png))
        assertFalse(BackupRepository.looksLikeImage("#!/bin/sh rm -rf".toByteArray()))
    }
}
