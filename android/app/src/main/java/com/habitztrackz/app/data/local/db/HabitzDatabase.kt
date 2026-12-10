package com.habitztrackz.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 4,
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
        /**
         * V1 → V2: social challenges now use per-challenge participant credentials.
         * Adds columns for the participant ID, membership status and last submitted day.
         * Cached rows from the V1 social API carry no usable credential (that API was never deployed
         * publicly), so only that disposable server-mirror cache is cleared. Personal data — habits,
         * records, schedules, reminders, journal, achievements, personal challenges — is untouched.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE social_challenges_cache ADD COLUMN myParticipantId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE social_challenges_cache ADD COLUMN membershipStatus TEXT NOT NULL DEFAULT 'APPROVED'")
                db.execSQL("ALTER TABLE social_challenges_cache ADD COLUMN lastSubmittedDayIso TEXT DEFAULT NULL")
                db.execSQL("DELETE FROM social_challenges_cache")
            }
        }

        /** V2 → V3: alarm label and alarm-screen wallpaper per reminder. Existing reminders keep working unchanged. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habit_reminders ADD COLUMN label TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE habit_reminders ADD COLUMN wallpaper TEXT")
            }
        }

        /** V3 → V4: per-alarm gentle wake-up (fade-in seconds) and volume. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habit_reminders ADD COLUMN fadeInSeconds INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE habit_reminders ADD COLUMN alarmVolume INTEGER NOT NULL DEFAULT 100")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
