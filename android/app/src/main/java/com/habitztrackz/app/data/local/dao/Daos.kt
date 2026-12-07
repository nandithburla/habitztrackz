package com.habitztrackz.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.habitztrackz.app.data.local.entity.AchievementEntity
import com.habitztrackz.app.data.local.entity.DashboardLayoutConfigEntity
import com.habitztrackz.app.data.local.entity.HabitEntity
import com.habitztrackz.app.data.local.entity.HabitRecordEntity
import com.habitztrackz.app.data.local.entity.HabitReminderEntity
import com.habitztrackz.app.data.local.entity.HabitScheduleVersionEntity
import com.habitztrackz.app.data.local.entity.JournalEntryEntity
import com.habitztrackz.app.data.local.entity.LocalProfileEntity
import com.habitztrackz.app.data.local.entity.PersonalChallengeEntity
import com.habitztrackz.app.data.local.entity.SocialChallengeCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM local_profile WHERE id = 1")
    fun observeProfile(): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profile WHERE id = 1")
    suspend fun getProfile(): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE isArchived = 0 ORDER BY priority DESC, createdAtEpochMs ASC")
    fun observeActiveHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY createdAtEpochMs ASC")
    fun observeAllHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY createdAtEpochMs ASC")
    suspend fun getAllHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id")
    fun observeHabitById(id: Long): Flow<HabitEntity?>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun getHabitById(id: Long): HabitEntity?

    @Query("SELECT * FROM habits WHERE name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' OR groupName LIKE '%' || :query || '%'")
    suspend fun searchHabits(query: String): List<HabitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Delete
    suspend fun deleteHabit(habit: HabitEntity)

    @Query("DELETE FROM habits")
    suspend fun deleteAllHabits()
}

@Dao
interface HabitScheduleDao {
    @Query("SELECT * FROM habit_schedule_versions ORDER BY effectiveFromDateIso ASC")
    fun observeAllVersions(): Flow<List<HabitScheduleVersionEntity>>

    @Query("SELECT * FROM habit_schedule_versions ORDER BY effectiveFromDateIso ASC")
    suspend fun getAllVersions(): List<HabitScheduleVersionEntity>

    @Query("SELECT * FROM habit_schedule_versions WHERE habitId = :habitId ORDER BY effectiveFromDateIso ASC")
    fun observeVersionsForHabit(habitId: Long): Flow<List<HabitScheduleVersionEntity>>

    @Query("SELECT * FROM habit_schedule_versions WHERE habitId = :habitId ORDER BY effectiveFromDateIso ASC")
    suspend fun getVersionsForHabit(habitId: Long): List<HabitScheduleVersionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersion(version: HabitScheduleVersionEntity): Long

    @Query("DELETE FROM habit_schedule_versions WHERE habitId = :habitId AND effectiveFromDateIso = :dateIso")
    suspend fun deleteVersionForDate(habitId: Long, dateIso: String)

    @Query("DELETE FROM habit_schedule_versions")
    suspend fun deleteAllVersions()
}

@Dao
interface HabitRecordDao {
    @Query("SELECT * FROM habit_records ORDER BY dateIso DESC")
    fun observeAllRecords(): Flow<List<HabitRecordEntity>>

    @Query("SELECT * FROM habit_records ORDER BY dateIso DESC")
    suspend fun getAllRecords(): List<HabitRecordEntity>

    @Query("SELECT * FROM habit_records WHERE habitId = :habitId ORDER BY dateIso DESC")
    fun observeRecordsForHabit(habitId: Long): Flow<List<HabitRecordEntity>>

    @Query("SELECT * FROM habit_records WHERE habitId = :habitId ORDER BY dateIso DESC")
    suspend fun getRecordsForHabit(habitId: Long): List<HabitRecordEntity>

    @Query("SELECT * FROM habit_records WHERE dateIso = :dateIso")
    fun observeRecordsForDate(dateIso: String): Flow<List<HabitRecordEntity>>

    @Query("SELECT * FROM habit_records WHERE habitId = :habitId AND dateIso = :dateIso LIMIT 1")
    suspend fun getRecord(habitId: Long, dateIso: String): HabitRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecord(record: HabitRecordEntity): Long

    @Query("DELETE FROM habit_records WHERE habitId = :habitId AND dateIso = :dateIso")
    suspend fun deleteRecord(habitId: Long, dateIso: String)

    @Query("DELETE FROM habit_records")
    suspend fun deleteAllRecords()
}

@Dao
interface HabitReminderDao {
    @Query("SELECT * FROM habit_reminders")
    fun observeAllReminders(): Flow<List<HabitReminderEntity>>

    @Query("SELECT * FROM habit_reminders")
    suspend fun getAllReminders(): List<HabitReminderEntity>

    @Query("SELECT * FROM habit_reminders WHERE habitId = :habitId ORDER BY hour ASC, minute ASC")
    fun observeRemindersForHabit(habitId: Long): Flow<List<HabitReminderEntity>>

    @Query("SELECT * FROM habit_reminders WHERE habitId = :habitId ORDER BY hour ASC, minute ASC")
    suspend fun getRemindersForHabit(habitId: Long): List<HabitReminderEntity>

    @Query("SELECT * FROM habit_reminders WHERE id = :id")
    suspend fun getReminderById(id: Long): HabitReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: HabitReminderEntity): Long

    @Query("DELETE FROM habit_reminders WHERE habitId = :habitId")
    suspend fun deleteRemindersForHabit(habitId: Long)

    @Query("DELETE FROM habit_reminders")
    suspend fun deleteAllReminders()
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY dateIso DESC")
    fun observeAllEntries(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries ORDER BY dateIso DESC")
    suspend fun getAllEntries(): List<JournalEntryEntity>

    @Query("SELECT * FROM journal_entries WHERE dateIso = :dateIso LIMIT 1")
    fun observeEntryByDate(dateIso: String): Flow<JournalEntryEntity?>

    @Query("SELECT * FROM journal_entries WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getEntryByDate(dateIso: String): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries WHERE content LIKE '%' || :query || '%' OR tagsJson LIKE '%' || :query || '%' ORDER BY dateIso DESC")
    suspend fun searchEntries(query: String): List<JournalEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entry: JournalEntryEntity): Long

    @Delete
    suspend fun deleteEntry(entry: JournalEntryEntity)

    @Query("DELETE FROM journal_entries")
    suspend fun deleteAllEntries()
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievements ORDER BY isUnlocked DESC, category ASC, targetValue ASC")
    fun observeAll(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements")
    suspend fun getAll(): List<AchievementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<AchievementEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AchievementEntity>)

    @Query("DELETE FROM achievements")
    suspend fun deleteAll()
}

@Dao
interface PersonalChallengeDao {
    @Query("SELECT * FROM personal_challenges ORDER BY status ASC, endDateIso ASC")
    fun observeAll(): Flow<List<PersonalChallengeEntity>>

    @Query("SELECT * FROM personal_challenges")
    suspend fun getAll(): List<PersonalChallengeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(challenge: PersonalChallengeEntity): Long

    @Delete
    suspend fun delete(challenge: PersonalChallengeEntity)

    @Query("DELETE FROM personal_challenges")
    suspend fun deleteAll()
}

@Dao
interface SocialChallengeDao {
    @Query("SELECT * FROM social_challenges_cache ORDER BY lastSyncedAtEpochMs DESC")
    fun observeAll(): Flow<List<SocialChallengeCacheEntity>>

    @Query("SELECT * FROM social_challenges_cache")
    suspend fun getAll(): List<SocialChallengeCacheEntity>

    @Query("SELECT * FROM social_challenges_cache WHERE serverId = :serverId")
    suspend fun getById(serverId: String): SocialChallengeCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SocialChallengeCacheEntity)

    @Query("DELETE FROM social_challenges_cache WHERE serverId = :serverId")
    suspend fun deleteById(serverId: String)

    @Query("DELETE FROM social_challenges_cache")
    suspend fun deleteAll()
}

@Dao
interface DashboardLayoutDao {
    @Query("SELECT * FROM dashboard_layout_config WHERE id = 1")
    fun observeConfig(): Flow<DashboardLayoutConfigEntity?>

    @Query("SELECT * FROM dashboard_layout_config WHERE id = 1")
    suspend fun getConfig(): DashboardLayoutConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: DashboardLayoutConfigEntity)
}
