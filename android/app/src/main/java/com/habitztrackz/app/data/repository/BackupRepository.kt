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
import com.habitztrackz.app.data.coach.CoachPlan
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.CoachPlanEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
import com.habitztrackz.app.data.local.tools.SavedFoodEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.data.local.tools.WorkoutDayEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.data.local.tools.WorkoutSessionEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity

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
    // Nutrition and Workout tracker (absent in backups from before v1.4.0, so they default to empty).
    val surplusProfile: SurplusProfileEntity? = null,
    val bodyWeights: List<BodyWeightEntity> = emptyList(),
    val foodLogs: List<FoodLogEntity> = emptyList(),
    val workoutDays: List<WorkoutDayEntity> = emptyList(),
    val workoutExercises: List<WorkoutExerciseEntity> = emptyList(),
    val workoutSessions: List<WorkoutSessionEntity> = emptyList(),
    val workoutSets: List<WorkoutSetEntity> = emptyList(),
    val savedFoods: List<SavedFoodEntity> = emptyList(),
    val coachPlan: CoachPlanEntity? = null,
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
        private const val MAX_SAFETY_BACKUPS = 3
        private const val SAFETY_BACKUP_PREFIX = "habitztrackz_before_restore_"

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
            surplusProfile = db.surplusDao().getProfile(),
            bodyWeights = db.surplusDao().getAllWeights(),
            foodLogs = db.surplusDao().getAllFood(),
            workoutDays = db.workoutDao().getDays(),
            workoutExercises = db.workoutDao().getAllExercises(),
            workoutSessions = db.workoutDao().getAllSessions(),
            workoutSets = db.workoutDao().getAllSets(),
            savedFoods = db.surplusDao().getSavedFoods(),
            coachPlan = db.surplusDao().getCoachPlan(),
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

    private fun safetyBackupsDir(): File = File(context.filesDir, "backups/before_restore").apply { mkdirs() }

    /** The newest copy of the data as it was right before a restore, or null if no restore was made yet. */
    fun latestSafetyBackup(): File? =
        safetyBackupsDir().listFiles()
            ?.filter { it.isFile && it.name.startsWith(SAFETY_BACKUP_PREFIX) && it.name.endsWith(".json") }
            ?.maxByOrNull { it.lastModified() }

    /**
     * Saves the current database to app-private storage before a restore changes anything, so a restore of
     * the wrong file can be undone. Photos are not embedded: restore never deletes or overwrites existing
     * photo files. The file is written under a temporary name and renamed, so a half-written copy is never kept.
     */
    suspend fun createPreRestoreSafetyBackup(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val content = serializeBackup(includePhotos = false, password = null)
            val dir = safetyBackupsDir()
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))
            val target = File(dir, "$SAFETY_BACKUP_PREFIX$stamp.json")
            val temp = File(dir, "${target.name}.tmp")
            temp.writeText(content)
            if (!temp.renameTo(target)) {
                temp.delete()
                error("Could not save the safety copy.")
            }
            dir.listFiles()
                ?.filter { it.isFile && it.name.startsWith(SAFETY_BACKUP_PREFIX) && it.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
                .drop(MAX_SAFETY_BACKUPS)
                .forEach { it.delete() }
            dir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
            target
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
            // Nothing is changed until a copy of the current data has been saved. If that fails (for
            // example the storage is full), the restore is cancelled and the user's data stays untouched.
            createPreRestoreSafetyBackup().getOrElse { cause ->
                throw IllegalStateException(
                    "Could not save a safety copy of your current data, so nothing was changed. Free up some storage and try again.",
                    cause
                )
            }

            // Restore embedded photos. Only safe file names and genuine image data are accepted; anything
            // else is skipped (path traversal, oversized blobs, non-image content). An existing photo is
            // never overwritten: a different photo with the same name is saved under a new name.
            val restoredPhotoPaths = mutableMapOf<String, String>()
            if (payload.embeddedPhotosBase64.isNotEmpty()) {
                val targetDir = ImageAndStorageHelper.journalPhotosDir(context)
                val canonicalDir = targetDir.canonicalPath + File.separator
                payload.embeddedPhotosBase64.forEach { (filename, base64) ->
                    if (!isSafePhotoName(filename) || base64.length > MAX_PHOTO_BYTES * 4L / 3 + 4) return@forEach
                    val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: return@forEach
                    if (bytes.size > MAX_PHOTO_BYTES || !looksLikeImage(bytes)) return@forEach
                    val target = freePhotoTarget(targetDir, filename, bytes) ?: return@forEach
                    if (!target.canonicalPath.startsWith(canonicalDir)) return@forEach
                    if (!target.exists()) target.writeBytes(bytes)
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

                restoreTools(payload, mode)
            }
        }
    }

    /**
     * Nutrition and Workout tracker data. REPLACE swaps it for the backup's; MERGE keeps what is on the
     * phone and adds what is missing (a weigh-in per day, food and workouts not already here, the split only if
     * the phone has none). Must run inside the restore transaction.
     */
    private suspend fun restoreTools(payload: BackupPayload, mode: RestoreMode) {
        val surplus = db.surplusDao()
        val workout = db.workoutDao()
        if (mode == RestoreMode.REPLACE) {
            surplus.deleteProfile(); surplus.deleteAllWeights(); surplus.deleteAllFood()
            surplus.deleteAllSavedFoods(); surplus.deleteCoachPlan()
            workout.deleteAllSessions(); workout.deleteAllDays()
        }
        payload.surplusProfile?.let { if (mode == RestoreMode.REPLACE || surplus.getProfile() == null) surplus.upsertProfile(it.copy(id = 1)) }

        val localWeights = surplus.getAllWeights().associateBy { it.dateIso }
        payload.bodyWeights.forEach { w ->
            val existing = localWeights[w.dateIso]
            if (existing == null || w.updatedAtEpochMs > existing.updatedAtEpochMs) surplus.upsertWeight(w)
        }
        val localFood = surplus.getAllFood().map { it.dateIso to it.createdAtEpochMs }.toSet()
        payload.foodLogs.filter { (it.dateIso to it.createdAtEpochMs) !in localFood }.forEach { surplus.insertFood(it.copy(id = 0)) }

        val localSaved = surplus.getSavedFoods().map { it.name.lowercase() }.toSet()
        payload.savedFoods.filter { it.name.lowercase() !in localSaved }.forEach { surplus.insertSavedFood(it.copy(id = 0)) }
        payload.coachPlan?.let { plan ->
            // Restored habits get new ids, so the plan finds its habits by name again.
            if (surplus.getCoachPlan() == null) surplus.upsertCoachPlan(plan.copy(id = 1, json = CoachPlan.withoutHabitIds(json, plan.json)))
        }

        val dayIds = mutableMapOf<Long, Long>()
        if (workout.getDays().isEmpty()) {
            payload.workoutDays.sortedBy { it.sortOrder }.forEach { d -> dayIds[d.id] = workout.insertDay(d.copy(id = 0)) }
            payload.workoutExercises.forEach { e ->
                val dayId = dayIds[e.dayId] ?: return@forEach
                workout.insertExercise(e.copy(id = 0, dayId = dayId))
            }
        }
        val localSessions = workout.getAllSessions().map { it.startedAtEpochMs }.toSet()
        val setsBySession = payload.workoutSets.groupBy { it.sessionId }
        payload.workoutSessions.filter { it.startedAtEpochMs !in localSessions }.forEach { session ->
            val newId = workout.insertSession(session.copy(id = 0, dayId = session.dayId?.let { dayIds[it] }))
            setsBySession[session.id].orEmpty().forEach { workout.insertSet(it.copy(id = 0, sessionId = newId)) }
        }
    }

    /**
     * Where to put a restored photo: the original name if it is free or already holds the same image,
     * otherwise the first free "name_restoredN.ext". Returns null if no free name is found.
     */
    private fun freePhotoTarget(dir: File, filename: String, bytes: ByteArray): File? {
        val original = File(dir, filename)
        if (!original.exists() || original.readBytes().contentEquals(bytes)) return original
        val base = filename.substringBeforeLast('.')
        val ext = filename.substringAfterLast('.')
        for (n in 1..999) {
            val candidate = File(dir, "${base}_restored$n.$ext")
            if (!candidate.exists() || candidate.readBytes().contentEquals(bytes)) return candidate
        }
        return null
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
