package com.habitztrackz.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.habitztrackz.app.core.security.BackupCrypto
import com.habitztrackz.app.core.security.CredentialCipher
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.entity.AchievementEntity
import com.habitztrackz.app.data.local.entity.HabitEntity
import com.habitztrackz.app.data.local.entity.HabitRecordEntity
import com.habitztrackz.app.data.local.entity.HabitReminderEntity
import com.habitztrackz.app.data.local.entity.HabitScheduleVersionEntity
import com.habitztrackz.app.data.local.entity.JournalEntryEntity
import com.habitztrackz.app.data.local.entity.LocalProfileEntity
import com.habitztrackz.app.data.local.entity.PersonalChallengeEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupPayload(
    val appId: String = "com.habitztrackz.app",
    val schemaVersion: Int = 1,
    val exportedAtIso: String = Instant.now().toString(),
    val profile: LocalProfileEntity? = null,
    val habits: List<HabitEntity> = emptyList(),
    val scheduleVersions: List<HabitScheduleVersionEntity> = emptyList(),
    val records: List<HabitRecordEntity> = emptyList(),
    val reminders: List<HabitReminderEntity> = emptyList(),
    val journalEntries: List<JournalEntryEntity> = emptyList(),
    val achievements: List<AchievementEntity> = emptyList(),
    val personalChallenges: List<PersonalChallengeEntity> = emptyList(),
    val embeddedPhotosBase64: Map<String, String> = emptyMap()
)

data class BackupValidationResult(
    val isValid: Boolean,
    val isEncrypted: Boolean,
    val schemaVersion: Int = 0,
    val habitsCount: Int = 0,
    val recordsCount: Int = 0,
    val journalsCount: Int = 0,
    val photosCount: Int = 0,
    val errorMessage: String? = null,
    val parsedPayload: BackupPayload? = null
)

enum class RestoreMode {
    MERGE,
    REPLACE
}

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HabitzDatabase,
    private val preferencesRepository: UserPreferencesRepository,
    private val json: Json,
    private val credentialCipher: CredentialCipher
) {
    companion object {
        private const val MAX_AUTO_BACKUPS = 7

        // Limits that protect restore from malformed or malicious backup files.
        const val MAX_BACKUP_BYTES = 150L * 1024 * 1024
        private const val MAX_PHOTO_BYTES = 20 * 1024 * 1024
        private const val MAX_PHOTOS = 5_000
        private const val MAX_HABITS = 5_000
        private const val MAX_RECORDS = 2_000_000
        private const val MAX_JOURNAL_ENTRIES = 200_000
        private val SAFE_PHOTO_NAME = Regex("^[A-Za-z0-9._-]{1,120}\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE)

        fun isSafePhotoName(name: String): Boolean = SAFE_PHOTO_NAME.matches(name) && !name.startsWith(".")

        /** Accept only real JPEG / PNG / WebP data. */
        fun looksLikeImage(bytes: ByteArray): Boolean {
            if (bytes.size < 12) return false
            val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
            val png = bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte()
            val webp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[8] == 'W'.code.toByte()
            return jpeg || png || webp
        }
    }

    suspend fun buildBackupPayload(includePhotos: Boolean): BackupPayload = withContext(Dispatchers.IO) {
        val photosMap = mutableMapOf<String, String>()
        if (includePhotos) {
            val dirs = listOf(
                ImageAndStorageHelper.journalPhotosDir(context),
                ImageAndStorageHelper.habitImagesDir(context)
            )
            dirs.forEach { dir ->
                dir.listFiles()?.filter { it.isFile }?.forEach { file ->
                    runCatching {
                        photosMap[file.name] = Base64.getEncoder().encodeToString(file.readBytes())
                    }
                }
            }
        }
        BackupPayload(
            profile = db.profileDao().getProfile(),
            habits = db.habitDao().getAllHabits(),
            scheduleVersions = db.habitScheduleDao().getAllVersions(),
            records = db.habitRecordDao().getAllRecords(),
            reminders = db.habitReminderDao().getAllReminders(),
            journalEntries = db.journalDao().getAllEntries(),
            achievements = db.achievementDao().getAll(),
            personalChallenges = db.personalChallengeDao().getAll(),
            embeddedPhotosBase64 = photosMap
        )
    }

    suspend fun serializeBackup(
        includePhotos: Boolean,
        password: String? = null
    ): String = withContext(Dispatchers.IO) {
        val payload = buildBackupPayload(includePhotos)
        val rawJson = json.encodeToString(payload)
        if (!password.isNullOrBlank()) {
            BackupCrypto.encrypt(rawJson, password)
        } else {
            rawJson
        }
    }

    /**
     * Writes an automatic daily local backup and enforces retention of the latest 7 files.
     */
    suspend fun createDailyAutoBackup(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val content = serializeBackup(includePhotos = false, password = null)
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val autoDir = ImageAndStorageHelper.autoBackupsDir(context)
            val file = File(autoDir, "habitztrackz_auto_$stamp.json")
            file.writeText(content)

            // Retain strictly the latest 7 auto-backups
            val existing = autoDir.listFiles()?.filter { it.isFile }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            existing.drop(MAX_AUTO_BACKUPS).forEach { it.delete() }

            // Mirror to the user-selected external folder, ALWAYS password-encrypted: files outside the
            // app sandbox can be read by other apps or copied off the device.
            mirrorEncryptedToExternalFolder(rawJson = content, baseName = "habitztrackz_auto_$stamp")

            file
        }
    }

    suspend fun createManualBackupToFile(
        includePhotos: Boolean,
        password: String?
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val content = serializeBackup(includePhotos, password)
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val ext = if (!password.isNullOrBlank()) "htzenc" else "json"
            val dir = ImageAndStorageHelper.manualBackupsDir(context)
            val file = File(dir, "habitztrackz_backup_$stamp.$ext")
            file.writeText(content)

            if (password.isNullOrBlank()) {
                mirrorEncryptedToExternalFolder(rawJson = content, baseName = "habitztrackz_backup_$stamp")
            } else {
                mirrorToExternalFolder(file.name, content)
            }
            preferencesRepository.markManualBackupCreated()
            file
        }
    }

    suspend fun exportBackupToUri(
        destinationUri: Uri,
        includePhotos: Boolean,
        password: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val content = serializeBackup(includePhotos, password)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: error("Unable to open destination file.")
            preferencesRepository.markManualBackupCreated()
        }
    }

    fun listAutoBackups(): List<File> =
        ImageAndStorageHelper.autoBackupsDir(context)
            .listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    suspend fun validateBackupText(
        rawContent: String,
        password: String? = null
    ): BackupValidationResult = withContext(Dispatchers.IO) {
        if (rawContent.length > MAX_BACKUP_BYTES) {
            return@withContext BackupValidationResult(isValid = false, isEncrypted = false, errorMessage = "Backup file is too large.")
        }
        val trimmed = rawContent.trim()
        val encrypted = BackupCrypto.isEncryptedPayload(trimmed)
        if (encrypted && password.isNullOrBlank()) {
            return@withContext BackupValidationResult(
                isValid = false,
                isEncrypted = true,
                errorMessage = "This backup is password-encrypted. Please enter your password."
            )
        }
        val plainJson = if (encrypted) {
            runCatching { BackupCrypto.decrypt(trimmed, password!!) }.getOrElse {
                return@withContext BackupValidationResult(
                    isValid = false,
                    isEncrypted = true,
                    errorMessage = "Incorrect password or corrupted encrypted backup."
                )
            }
        } else {
            trimmed
        }

        val payload = runCatching { json.decodeFromString<BackupPayload>(plainJson) }.getOrElse { ex ->
            return@withContext BackupValidationResult(
                isValid = false,
                isEncrypted = encrypted,
                errorMessage = "This file is not a valid HabitzTrackz backup."
            )
        }

        if (payload.appId != "com.habitztrackz.app" || payload.schemaVersion > 1) {
            return@withContext BackupValidationResult(
                isValid = false,
                isEncrypted = encrypted,
                errorMessage = "Unsupported backup app ID or newer schema version (${payload.schemaVersion})."
            )
        }

        val structuralProblem = when {
            payload.habits.size > MAX_HABITS || payload.records.size > MAX_RECORDS ||
                payload.journalEntries.size > MAX_JOURNAL_ENTRIES || payload.embeddedPhotosBase64.size > MAX_PHOTOS ->
                "Backup contains more items than HabitzTrackz supports."
            payload.habits.map { it.id }.toSet().size != payload.habits.size -> "Backup contains duplicate habits."
            payload.habits.any { it.name.isBlank() || it.name.length > 200 } -> "Backup contains an invalid habit."
            payload.records.any { runCatching { java.time.LocalDate.parse(it.dateIso) }.isFailure } -> "Backup contains invalid dates."
            payload.journalEntries.any { runCatching { java.time.LocalDate.parse(it.dateIso) }.isFailure } -> "Backup contains invalid journal dates."
            else -> null
        }
        if (structuralProblem != null) {
            return@withContext BackupValidationResult(isValid = false, isEncrypted = encrypted, errorMessage = structuralProblem)
        }

        BackupValidationResult(
            isValid = true,
            isEncrypted = encrypted,
            schemaVersion = payload.schemaVersion,
            habitsCount = payload.habits.size,
            recordsCount = payload.records.size,
            journalsCount = payload.journalEntries.size,
            photosCount = payload.embeddedPhotosBase64.size,
            parsedPayload = payload
        )
    }

    suspend fun restoreBackup(
        payload: BackupPayload,
        mode: RestoreMode
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // Restore embedded photos first
            // Restore embedded photos first. Only safe file names and genuine image data are accepted;
            // anything else is skipped (path traversal, oversized blobs, non-image content).
            val restoredPhotoPaths = mutableMapOf<String, String>()
            if (payload.embeddedPhotosBase64.isNotEmpty()) {
                val targetDir = ImageAndStorageHelper.journalPhotosDir(context)
                val canonicalDir = targetDir.canonicalPath + File.separator
                payload.embeddedPhotosBase64.forEach { (filename, base64) ->
                    if (!isSafePhotoName(filename) || base64.length > MAX_PHOTO_BYTES * 4L / 3 + 4) return@forEach
                    val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: return@forEach
                    if (bytes.size > MAX_PHOTO_BYTES || !looksLikeImage(bytes)) return@forEach
                    val target = File(targetDir, filename)
                    if (!target.canonicalPath.startsWith(canonicalDir)) return@forEach
                    target.writeBytes(bytes)
                    restoredPhotoPaths[filename] = target.absolutePath
                }
            }
            // Photo paths are absolute; point them at this device's restored files.
            fun remapPath(path: String): String = restoredPhotoPaths[File(path).name] ?: path
            fun remapPathsJson(raw: String): String = runCatching {
                json.encodeToString(json.decodeFromString<List<String>>(raw).map(::remapPath))
            }.getOrDefault(raw)

            db.withTransaction {
                if (mode == RestoreMode.REPLACE) {
                    db.habitRecordDao().deleteAllRecords()
                    db.habitScheduleDao().deleteAllVersions()
                    db.habitReminderDao().deleteAllReminders()
                    db.habitDao().deleteAllHabits()
                    db.journalDao().deleteAllEntries()
                    db.personalChallengeDao().deleteAll()
                    db.achievementDao().deleteAll()
                }

                payload.profile?.let {
                    if (mode == RestoreMode.REPLACE || db.profileDao().getProfile() == null) {
                        db.profileDao().upsertProfile(it.copy(photoPath = it.photoPath?.let(::remapPath)))
                    }
                }

                // Remap habit IDs safely during MERGE to avoid collisions
                val habitIdMap = mutableMapOf<Long, Long>()
                val existingHabits = if (mode == RestoreMode.MERGE) db.habitDao().getAllHabits() else emptyList()

                payload.habits.forEach { incoming ->
                    val existingMatch = if (mode == RestoreMode.MERGE) {
                        existingHabits.firstOrNull {
                            it.name.equals(incoming.name, ignoreCase = true) && it.startDateIso == incoming.startDateIso
                        }
                    } else null

                    val targetId = if (existingMatch != null) {
                        existingMatch.id
                    } else if (mode == RestoreMode.REPLACE) {
                        db.habitDao().insertHabit(incoming)
                    } else {
                        db.habitDao().insertHabit(incoming.copy(id = 0))
                    }
                    habitIdMap[incoming.id] = targetId
                }

                payload.scheduleVersions.forEach { ver ->
                    val mappedHabitId = habitIdMap[ver.habitId] ?: return@forEach
                    db.habitScheduleDao().insertVersion(ver.copy(id = 0, habitId = mappedHabitId))
                }

                payload.records.forEach { rec ->
                    val mappedHabitId = habitIdMap[rec.habitId] ?: return@forEach
                    val existingRec = db.habitRecordDao().getRecord(mappedHabitId, rec.dateIso)
                    if (existingRec == null || rec.updatedAtEpochMs >= existingRec.updatedAtEpochMs) {
                        db.habitRecordDao().upsertRecord(
                            rec.copy(id = existingRec?.id ?: 0, habitId = mappedHabitId)
                        )
                    }
                }

                payload.reminders.forEach { rem ->
                    val mappedHabitId = habitIdMap[rem.habitId] ?: return@forEach
                    db.habitReminderDao().insertReminder(rem.copy(id = 0, habitId = mappedHabitId))
                }

                payload.journalEntries.forEach { entry ->
                    val existing = db.journalDao().getEntryByDate(entry.dateIso)
                    if (existing == null || mode == RestoreMode.REPLACE || entry.updatedAtEpochMs >= existing.updatedAtEpochMs) {
                        db.journalDao().upsertEntry(
                            entry.copy(id = existing?.id ?: 0, photoPathsJson = remapPathsJson(entry.photoPathsJson))
                        )
                    }
                }

                payload.personalChallenges.forEach { ch ->
                    val mappedHabitId = ch.linkedHabitId?.let { habitIdMap[it] }
                    db.personalChallengeDao().upsert(ch.copy(id = 0, linkedHabitId = mappedHabitId))
                }

                if (payload.achievements.isNotEmpty()) {
                    db.achievementDao().upsertAll(payload.achievements.map { it.copy(id = 0) })
                }
            }
        }
    }

    /** Returns false when no external folder or no external-backup password is configured. */
    private suspend fun mirrorEncryptedToExternalFolder(rawJson: String, baseName: String): Boolean {
        val prefs = preferencesRepository.getSnapshot()
        if (prefs.externalBackupTreeUri.isNullOrBlank()) return false
        val password = credentialCipher.decrypt(prefs.externalBackupPasswordEnc) ?: return false
        return runCatching {
            writeToSafTree(Uri.parse(prefs.externalBackupTreeUri), "$baseName.htzenc", BackupCrypto.encrypt(rawJson, password))
        }.isSuccess
    }

    private suspend fun mirrorToExternalFolder(displayName: String, alreadyEncrypted: String) {
        val uri = preferencesRepository.getSnapshot().externalBackupTreeUri ?: return
        runCatching { writeToSafTree(Uri.parse(uri), displayName, alreadyEncrypted) }
    }

    suspend fun setExternalBackupPassword(password: String?) {
        if (password == null) {
            preferencesRepository.updateExternalBackupPassword(null)
            return
        }
        require(password.length >= BackupCrypto.MIN_PASSWORD_LENGTH) {
            "Use at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters."
        }
        preferencesRepository.updateExternalBackupPassword(credentialCipher.encrypt(password))
    }

    private fun writeToSafTree(treeUri: Uri, displayName: String, content: String) {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            "application/octet-stream",
            displayName
        ) ?: return
        context.contentResolver.openOutputStream(createdUri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }
}
