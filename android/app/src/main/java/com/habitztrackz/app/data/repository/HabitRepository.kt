package com.habitztrackz.app.data.repository

import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.entity.LocalProfileEntity
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.data.local.mapper.toEntity
import com.habitztrackz.app.domain.engine.AchievementEngine
import com.habitztrackz.app.domain.engine.AchievementSnapshot
import com.habitztrackz.app.domain.engine.ChallengeProgressEngine
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.engine.StreakEngine
import com.habitztrackz.app.domain.model.Achievement
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.JournalEntry
import com.habitztrackz.app.domain.model.LocalProfile
import com.habitztrackz.app.domain.model.PersonalChallenge
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HabitRepository @Inject constructor(
    private val db: HabitzDatabase,
    private val preferencesRepository: UserPreferencesRepository
) {
    fun observeProfile(): Flow<LocalProfile?> =
        db.profileDao().observeProfile().map { it?.toDomain() }

    suspend fun ensureLocalProfile(): LocalProfile {
        val existing = db.profileDao().getProfile()
        if (existing != null) return existing.toDomain()
        val created = LocalProfileEntity(
            id = 1,
            displayName = "",
            anonymousSocialId = UUID.randomUUID().toString(),
            socialDisplayName = "HabitBuilder",
            onboardingCompleted = false
        )
        db.profileDao().upsertProfile(created)
        seedBuiltInAchievements()
        return created.toDomain()
    }

    suspend fun saveProfile(profile: LocalProfile) {
        db.profileDao().upsertProfile(profile.toEntity())
    }

    suspend fun seedBuiltInAchievements() {
        val entities = AchievementEngine.builtInCatalog().map { it.toEntity() }
        db.achievementDao().insertAllIgnore(entities)
    }

    fun observeActiveHabits(): Flow<List<Habit>> =
        db.habitDao().observeActiveHabits().map { list -> list.map { it.toDomain() } }

    fun observeAllHabits(): Flow<List<Habit>> =
        db.habitDao().observeAllHabits().map { list -> list.map { it.toDomain() } }

    fun observeHabitById(id: Long): Flow<Habit?> =
        db.habitDao().observeHabitById(id).map { it?.toDomain() }

    fun observeAllScheduleVersions(): Flow<List<HabitScheduleVersion>> =
        db.habitScheduleDao().observeAllVersions().map { list -> list.map { it.toDomain() } }

    fun observeScheduleVersionsForHabit(habitId: Long): Flow<List<HabitScheduleVersion>> =
        db.habitScheduleDao().observeVersionsForHabit(habitId).map { list -> list.map { it.toDomain() } }

    fun observeAllRecords(): Flow<List<HabitRecord>> =
        db.habitRecordDao().observeAllRecords().map { list -> list.map { it.toDomain() } }

    fun observeRecordsForHabit(habitId: Long): Flow<List<HabitRecord>> =
        db.habitRecordDao().observeRecordsForHabit(habitId).map { list -> list.map { it.toDomain() } }

    fun observeAllReminders(): Flow<List<HabitReminder>> =
        db.habitReminderDao().observeAllReminders().map { list -> list.map { it.toDomain() } }

    fun observeRemindersForHabit(habitId: Long): Flow<List<HabitReminder>> =
        db.habitReminderDao().observeRemindersForHabit(habitId).map { list -> list.map { it.toDomain() } }

    fun observeJournalEntries(): Flow<List<JournalEntry>> =
        db.journalDao().observeAllEntries().map { list -> list.map { it.toDomain() } }

    fun observeJournalForDate(date: LocalDate): Flow<JournalEntry?> =
        db.journalDao().observeEntryByDate(date.toString()).map { it?.toDomain() }

    fun observeAchievements(): Flow<List<Achievement>> =
        db.achievementDao().observeAll().map { list ->
            // Retired achievements (the journal one) stay hidden unless already earned.
            list.map { it.toDomain() }.filter { it.isUnlocked || it.isCustom || it.code in builtInCodes }
        }

    private val builtInCodes: Set<String> by lazy { AchievementEngine.builtInCatalog().map { it.code }.toSet() }

    fun observePersonalChallenges(): Flow<List<PersonalChallenge>> =
        db.personalChallengeDao().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getHabitById(id: Long): Habit? = db.habitDao().getHabitById(id)?.toDomain()

    suspend fun getScheduleVersionsForHabit(habitId: Long): List<HabitScheduleVersion> =
        db.habitScheduleDao().getVersionsForHabit(habitId).map { it.toDomain() }

    suspend fun getRemindersForHabit(habitId: Long): List<HabitReminder> =
        db.habitReminderDao().getRemindersForHabit(habitId).map { it.toDomain() }

    suspend fun getAllReminders(): List<HabitReminder> =
        db.habitReminderDao().getAllReminders().map { it.toDomain() }

    /**
     * Creates or updates a habit while preserving historical schedules.
     * Schedule or target changes take effect from [effectiveFromDate] without modifying earlier records.
     */
    suspend fun saveHabitWithScheduleAndReminders(
        habit: Habit,
        scheduleVersion: HabitScheduleVersion,
        reminders: List<HabitReminder>,
        effectiveFromDate: LocalDate = LocalDate.now()
    ): Long {
        val now = System.currentTimeMillis()
        val habitId = if (habit.id == 0L) {
            db.habitDao().insertHabit(habit.copy(createdAtEpochMs = now, updatedAtEpochMs = now).toEntity())
        } else {
            db.habitDao().updateHabit(habit.copy(updatedAtEpochMs = now).toEntity())
            habit.id
        }

        val versionEffectiveDate = if (habit.id == 0L) habit.startDate else effectiveFromDate
        db.habitScheduleDao().deleteVersionForDate(habitId, versionEffectiveDate.toString())
        db.habitScheduleDao().insertVersion(
            scheduleVersion.copy(
                id = 0,
                habitId = habitId,
                effectiveFromDate = versionEffectiveDate,
                targetValueSnapshot = habit.targetValue
            ).toEntity()
        )

        db.habitReminderDao().deleteRemindersForHabit(habitId)
        reminders.forEach { reminder ->
            db.habitReminderDao().insertReminder(reminder.copy(id = 0, habitId = habitId).toEntity())
        }
        return habitId
    }

    /** Adds reminders to an existing habit, skipping times it already has. Returns the reminders added. */
    suspend fun addReminders(habitId: Long, reminders: List<HabitReminder>): List<HabitReminder> {
        val existing = db.habitReminderDao().getRemindersForHabit(habitId).map { it.hour to it.minute }.toMutableSet()
        val added = reminders.filter { existing.add(it.hour to it.minute) }
        added.forEach { db.habitReminderDao().insertReminder(it.copy(id = 0, habitId = habitId).toEntity()) }
        return added
    }

    /** Marks a habit complete on [date] at its scheduled target. */
    suspend fun completeHabitOn(habitId: Long, date: LocalDate): HabitRecord? {
        val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return null
        val versions = db.habitScheduleDao().getVersionsForHabit(habitId).map { it.toDomain() }
        val target = ScheduleEngine.resolveScheduleForDate(versions, date, habit.startDate, habit.targetValue).targetValueSnapshot
        return updateHabitProgress(habitId, date, target, explicitComplete = true)
    }

    suspend fun deleteHabit(habit: Habit) {
        db.habitDao().deleteHabit(habit.toEntity())
    }

    suspend fun setHabitPaused(habitId: Long, paused: Boolean, fromDate: LocalDate) {
        val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return
        val updated = habit.copy(
            isPaused = paused,
            pausedFromDate = if (paused) fromDate else null,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        db.habitDao().updateHabit(updated.toEntity())
    }

    /**
     * Records or updates progress for a habit on [date].
     * Returns the updated [HabitRecord] (callers cancel remaining reminders if COMPLETED).
     */
    suspend fun updateHabitProgress(
        habitId: Long,
        date: LocalDate,
        newProgressValue: Double,
        explicitComplete: Boolean = false
    ): HabitRecord? {
        val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return null
        val versions = db.habitScheduleDao().getVersionsForHabit(habitId).map { it.toDomain() }
        val activeVersion = ScheduleEngine.resolveScheduleForDate(versions, date, habit.startDate, habit.targetValue)
        val existing = db.habitRecordDao().getRecord(habitId, date.toString())?.toDomain()

        val updated = ScheduleEngine.applyProgressUpdate(
            habit = habit,
            existingRecord = existing,
            date = date,
            newProgressValue = newProgressValue,
            targetValueForDate = activeVersion.targetValueSnapshot,
            explicitComplete = explicitComplete
        )
        db.habitRecordDao().upsertRecord(updated.toEntity())
        return updated
    }

    suspend fun incrementHabitProgress(habitId: Long, date: LocalDate, delta: Double): HabitRecord? {
        val existing = db.habitRecordDao().getRecord(habitId, date.toString())?.toDomain()
        val current = existing?.progressValue ?: 0.0
        return updateHabitProgress(habitId, date, (current + delta).coerceAtLeast(0.0), explicitComplete = false)
    }

    suspend fun markHabitSkipped(habitId: Long, date: LocalDate, note: String = "") {
        val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return
        val versions = db.habitScheduleDao().getVersionsForHabit(habitId).map { it.toDomain() }
        val activeVersion = ScheduleEngine.resolveScheduleForDate(versions, date, habit.startDate, habit.targetValue)
        val existing = db.habitRecordDao().getRecord(habitId, date.toString())?.toDomain()

        val record = HabitRecord(
            id = existing?.id ?: 0,
            habitId = habitId,
            date = date,
            status = HabitStatus.SKIPPED,
            progressValue = existing?.progressValue ?: 0.0,
            targetValueSnapshot = existing?.targetValueSnapshot ?: activeVersion.targetValueSnapshot,
            habitTypeSnapshot = existing?.habitTypeSnapshot ?: habit.type,
            note = note.ifBlank { existing?.note.orEmpty() },
            completedAtEpochMs = null,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        db.habitRecordDao().upsertRecord(record.toEntity())
    }

    suspend fun updateRecordNote(habitId: Long, date: LocalDate, note: String) {
        val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return
        val existing = db.habitRecordDao().getRecord(habitId, date.toString())?.toDomain()
        val record = (existing ?: HabitRecord(
            habitId = habitId,
            date = date,
            status = HabitStatus.PENDING,
            targetValueSnapshot = habit.targetValue,
            habitTypeSnapshot = habit.type
        )).copy(note = note, updatedAtEpochMs = System.currentTimeMillis())
        db.habitRecordDao().upsertRecord(record.toEntity())
    }

    suspend fun resetRecordForDate(habitId: Long, date: LocalDate) {
        db.habitRecordDao().deleteRecord(habitId, date.toString())
    }

    suspend fun saveJournalEntry(entry: JournalEntry): Long {
        val now = System.currentTimeMillis()
        val existing = db.journalDao().getEntryByDate(entry.date.toString())
        val toSave = entry.copy(
            id = existing?.id ?: entry.id,
            createdAtEpochMs = existing?.createdAtEpochMs ?: now,
            updatedAtEpochMs = now
        )
        return db.journalDao().upsertEntry(toSave.toEntity())
    }

    suspend fun deleteJournalEntry(entry: JournalEntry) {
        db.journalDao().deleteEntry(entry.toEntity())
    }

    suspend fun savePersonalChallenge(challenge: PersonalChallenge): Long {
        return db.personalChallengeDao().upsert(challenge.toEntity())
    }

    suspend fun deletePersonalChallenge(challenge: PersonalChallenge) {
        db.personalChallengeDao().delete(challenge.toEntity())
    }

    /**
     * Re-evaluates all active Personal Challenges and Built-in Achievements.
     * Returns newly unlocked achievements so callers can trigger notifications.
     */
    suspend fun evaluateChallengesAndAchievements(today: LocalDate): List<Achievement> {
        seedBuiltInAchievements()
        val habits = db.habitDao().getAllHabits().map { it.toDomain() }
        val versionsByHabit = db.habitScheduleDao().getAllVersions().map { it.toDomain() }.groupBy { it.habitId }
        val allRecords = db.habitRecordDao().getAllRecords().map { it.toDomain() }
        val recordsByHabit = allRecords.groupBy { it.habitId }
        val prefs = preferencesRepository.getSnapshot()

        // 1. Update Personal Challenges
        val challenges = db.personalChallengeDao().getAll().map { it.toDomain() }
        val updatedChallenges = challenges.map { ch ->
            ChallengeProgressEngine.evaluatePersonalChallenge(
                challenge = ch,
                habits = habits,
                versionsByHabit = versionsByHabit,
                recordsByHabit = recordsByHabit,
                today = today
            )
        }
        updatedChallenges.forEach { db.personalChallengeDao().upsert(it.toEntity()) }

        // 2. Evaluate Achievements
        val activeHabits = habits.filter { !it.isArchived }
        val totalCompletions = allRecords.count { it.status == HabitStatus.COMPLETED }
        val bestStreak = activeHabits.maxOfOrNull { h ->
            StreakEngine.calculateStreak(
                habit = h,
                versions = versionsByHabit[h.id].orEmpty(),
                records = recordsByHabit[h.id].orEmpty(),
                today = today,
                firstDayOfWeek = prefs.firstDayOfWeek
            ).longestStreak
        } ?: 0

        // Count perfect days across recorded dates
        val candidateDates = allRecords.map { it.date }.distinct()
        var perfectDays = 0
        for (date in candidateDates) {
            val scheduled = activeHabits.filter { ScheduleEngine.isScheduledOn(it, versionsByHabit[it.id].orEmpty(), date) }
            if (scheduled.isEmpty()) continue
            val allDone = scheduled.all { h ->
                val rec = recordsByHabit[h.id].orEmpty().firstOrNull { it.date == date }
                ScheduleEngine.evaluateStatus(h, versionsByHabit[h.id].orEmpty(), rec, date, today) == HabitStatus.COMPLETED
            }
            if (allDone) perfectDays++
        }

        val journalCount = db.journalDao().getAllEntries().size
        val completedChallengesCount = updatedChallenges.count { it.status == ChallengeStatus.COMPLETED }
        val joinedSocial = db.socialChallengeDao().getAll().isNotEmpty()

        val snapshot = AchievementSnapshot(
            totalCompletions = totalCompletions,
            bestStreak = bestStreak,
            perfectDaysCount = perfectDays,
            activeHabitsCount = activeHabits.size,
            journalEntriesCount = journalCount,
            completedChallengesCount = completedChallengesCount,
            joinedSocialChallenge = joinedSocial,
            createdBackup = prefs.hasCreatedManualBackup
        )

        val currentAchievements = db.achievementDao().getAll().map { it.toDomain() }
        val (updatedAchievements, newlyUnlocked) = AchievementEngine.evaluate(currentAchievements, snapshot)
        db.achievementDao().upsertAll(updatedAchievements.map { it.toEntity() })
        return newlyUnlocked
    }
}
