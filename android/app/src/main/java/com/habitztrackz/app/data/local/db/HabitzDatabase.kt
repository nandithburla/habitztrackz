package com.habitztrackz.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.habitztrackz.app.data.local.dao.AchievementDao
import com.habitztrackz.app.data.local.dao.DashboardLayoutDao
import com.habitztrackz.app.data.local.dao.HabitDao
import com.habitztrackz.app.data.local.dao.HabitRecordDao
import com.habitztrackz.app.data.local.dao.HabitReminderDao
import com.habitztrackz.app.data.local.dao.HabitScheduleDao
import com.habitztrackz.app.data.local.dao.JournalDao
import com.habitztrackz.app.data.local.dao.PersonalChallengeDao
import com.habitztrackz.app.data.local.dao.ProfileDao
import com.habitztrackz.app.data.local.dao.SocialChallengeDao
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

@Database(
    entities = [
        LocalProfileEntity::class,
        HabitEntity::class,
        HabitScheduleVersionEntity::class,
        HabitRecordEntity::class,
        HabitReminderEntity::class,
        JournalEntryEntity::class,
        AchievementEntity::class,
        PersonalChallengeEntity::class,
        SocialChallengeCacheEntity::class,
        DashboardLayoutConfigEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class HabitzDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun habitDao(): HabitDao
    abstract fun habitScheduleDao(): HabitScheduleDao
    abstract fun habitRecordDao(): HabitRecordDao
    abstract fun habitReminderDao(): HabitReminderDao
    abstract fun journalDao(): JournalDao
    abstract fun achievementDao(): AchievementDao
    abstract fun personalChallengeDao(): PersonalChallengeDao
    abstract fun socialChallengeDao(): SocialChallengeDao
    abstract fun dashboardLayoutDao(): DashboardLayoutDao

    companion object {
        const val DATABASE_NAME = "habitztrackz_v1.db"

        /**
         * All future schema upgrades (e.g. V1.0 -> V1.1) MUST add explicit Migrations here.
         * Never use fallbackToDestructiveMigration() in production so user data is always preserved.
         */
        val ALL_MIGRATIONS: Array<Migration> = emptyArray()
    }
}
