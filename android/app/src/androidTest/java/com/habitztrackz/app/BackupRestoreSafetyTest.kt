package com.habitztrackz.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.core.security.CredentialCipher
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.entity.HabitEntity
import com.habitztrackz.app.data.local.entity.JournalEntryEntity
import com.habitztrackz.app.data.repository.BackupPayload
import com.habitztrackz.app.data.repository.BackupRepository
import com.habitztrackz.app.data.repository.RestoreMode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Base64

/** H1: a restore must never be able to destroy the user's current data without a way back. */
@RunWith(AndroidJUnit4::class)
class BackupRestoreSafetyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var db: HabitzDatabase
    private lateinit var repo: BackupRepository
    private val photoName = "htz_restore_safety_test.jpg"
    private val safetyDir get() = File(context.filesDir, "backups/before_restore")

    @Before
    fun setup() {
        safetyDir.deleteRecursively()
        cleanPhotos()
        db = Room.inMemoryDatabaseBuilder(context, HabitzDatabase::class.java).allowMainThreadQueries().build()
        repo = BackupRepository(context, db, UserPreferencesRepository(context), json, CredentialCipher())
    }

    @After
    fun tearDown() {
        db.close()
        safetyDir.deleteRecursively()
        cleanPhotos()
    }

    private fun cleanPhotos() {
        ImageAndStorageHelper.journalPhotosDir(context).listFiles()
            ?.filter { it.name.startsWith("htz_restore_safety_test") }
            ?.forEach { it.delete() }
    }

    private fun jpeg(marker: Byte) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(16) { marker }

    @Test
    fun replaceSavesSafetyCopyFirstAndTheCopyRestoresTheOldData() = runBlocking {
        db.habitDao().insertHabit(HabitEntity(name = "Current habit", startDateIso = "2026-06-01"))
        db.journalDao().upsertEntry(JournalEntryEntity(dateIso = "2026-06-02", content = "current journal"))
        assertNull(repo.latestSafetyBackup())

        val incoming = BackupPayload(habits = listOf(HabitEntity(id = 7, name = "Backup habit", startDateIso = "2026-01-01")))
        assertTrue(repo.restoreBackup(incoming, RestoreMode.REPLACE).isSuccess)
        assertEquals(listOf("Backup habit"), db.habitDao().getAllHabits().map { it.name })
        assertNull(db.journalDao().getEntryByDate("2026-06-02"))

        // The safety copy holds the data exactly as it was before the restore ...
        val safety = repo.latestSafetyBackup()
        assertNotNull(safety)
        val validated = repo.validateBackupText(safety!!.readText(), null)
        assertTrue(validated.isValid)
        assertEquals(listOf("Current habit"), validated.parsedPayload!!.habits.map { it.name })

        // ... and restoring it ("Undo last restore") brings that data back.
        assertTrue(repo.restoreBackup(validated.parsedPayload!!, RestoreMode.REPLACE).isSuccess)
        assertEquals(listOf("Current habit"), db.habitDao().getAllHabits().map { it.name })
        assertEquals("current journal", db.journalDao().getEntryByDate("2026-06-02")?.content)
    }

    @Test
    fun safetyCopiesAreLimitedToTheNewestThree() = runBlocking {
        repeat(5) { assertTrue(repo.createPreRestoreSafetyBackup().isSuccess) }
        assertEquals(3, safetyDir.listFiles()!!.count { it.name.endsWith(".json") })
        assertTrue(safetyDir.listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun restoreNeverOverwritesAnExistingPhotoWithTheSameName() = runBlocking {
        val photosDir = ImageAndStorageHelper.journalPhotosDir(context)
        val existing = File(photosDir, photoName).apply { writeBytes(jpeg(1)) }

        val incomingBytes = jpeg(2)
        val payload = BackupPayload(
            journalEntries = listOf(
                JournalEntryEntity(
                    dateIso = "2026-06-03",
                    photoPathsJson = json.encodeToString(listOf("/old/device/path/$photoName"))
                )
            ),
            embeddedPhotosBase64 = mapOf(photoName to Base64.getEncoder().encodeToString(incomingBytes))
        )
        assertTrue(repo.restoreBackup(payload, RestoreMode.MERGE).isSuccess)

        assertArrayEquals(jpeg(1), existing.readBytes())
        val renamed = File(photosDir, "htz_restore_safety_test_restored1.jpg")
        assertArrayEquals(incomingBytes, renamed.readBytes())
        val paths = json.decodeFromString<List<String>>(db.journalDao().getEntryByDate("2026-06-03")!!.photoPathsJson)
        assertEquals(listOf(renamed.absolutePath), paths)
    }
}
