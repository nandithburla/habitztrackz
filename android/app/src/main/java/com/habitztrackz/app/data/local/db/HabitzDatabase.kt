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
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.CoachPlanEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
import com.habitztrackz.app.data.local.tools.SavedFoodEntity
import com.habitztrackz.app.data.local.tools.SurplusDao
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.data.local.tools.WorkoutDao
import com.habitztrackz.app.data.local.tools.WorkoutDayEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.data.local.tools.WorkoutSessionEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity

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
        DashboardLayoutConfigEntity::class,
        SurplusProfileEntity::class,
        BodyWeightEntity::class,
        FoodLogEntity::class,
        WorkoutDayEntity::class,
        WorkoutExerciseEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        SavedFoodEntity::class,
        CoachPlanEntity::class
    ],
    version = 6,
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
    abstract fun surplusDao(): SurplusDao
    abstract fun workoutDao(): WorkoutDao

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

        /** V4 → V5: the Surplus calculator and Workout tracker get their own tables. Habit data is untouched. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_4_5_SQL.forEach(db::execSQL)
            }
        }

        /** V5 → V6: meals, macros, weights as written, session notes and the user's own plan. Only adds. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_5_6_SQL.forEach(db::execSQL)
            }
        }

        val ALL_MIGRATIONS: Array<Migration> =
            arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
    }
}

/** Filled from the exported schema (schemas/5.json) so it matches what Room expects exactly. */
private val MIGRATION_4_5_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `surplus_profile` (`id` INTEGER NOT NULL, `sex` TEXT NOT NULL, `age` INTEGER NOT NULL, `heightCm` REAL NOT NULL, `weightKg` REAL NOT NULL, `activity` TEXT NOT NULL, `goal` TEXT NOT NULL, `customSurplus` INTEGER NOT NULL, `proteinPerKg` REAL NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `body_weights` (`dateIso` TEXT NOT NULL, `weightKg` REAL NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`dateIso`))",
    "CREATE TABLE IF NOT EXISTS `food_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateIso` TEXT NOT NULL, `name` TEXT NOT NULL, `calories` INTEGER NOT NULL, `proteinG` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS `index_food_logs_dateIso` ON `food_logs` (`dateIso`)",
    "CREATE TABLE IF NOT EXISTS `workout_days` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `weekdays` TEXT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `workout_exercises` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayId` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetSets` INTEGER NOT NULL, `targetReps` TEXT NOT NULL, `restSeconds` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, FOREIGN KEY(`dayId`) REFERENCES `workout_days`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_workout_exercises_dayId` ON `workout_exercises` (`dayId`)",
    "CREATE TABLE IF NOT EXISTS `workout_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayId` INTEGER, `dayName` TEXT NOT NULL, `dateIso` TEXT NOT NULL, `startedAtEpochMs` INTEGER NOT NULL, `finishedAtEpochMs` INTEGER)",
    "CREATE INDEX IF NOT EXISTS `index_workout_sessions_dateIso` ON `workout_sessions` (`dateIso`)",
    "CREATE TABLE IF NOT EXISTS `workout_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `exerciseName` TEXT NOT NULL, `setNumber` INTEGER NOT NULL, `weightKg` REAL NOT NULL, `reps` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_workout_sets_sessionId` ON `workout_sets` (`sessionId`)",
    "CREATE INDEX IF NOT EXISTS `index_workout_sets_exerciseName` ON `workout_sets` (`exerciseName`)"
)

private val MIGRATION_5_6_SQL: List<String> = listOf(
    "ALTER TABLE `food_logs` ADD COLUMN `meal` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `food_logs` ADD COLUMN `amount` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `food_logs` ADD COLUMN `carbsG` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `food_logs` ADD COLUMN `fatG` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `food_logs` ADD COLUMN `estimated` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `workout_exercises` ADD COLUMN `muscles` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `workout_exercises` ADD COLUMN `startWeight` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `workout_sessions` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `workout_sets` ADD COLUMN `weightText` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `workout_sets` ADD COLUMN `side` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `workout_sets` ADD COLUMN `isDrop` INTEGER NOT NULL DEFAULT 0",
    "CREATE TABLE IF NOT EXISTS `saved_foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `amount` TEXT NOT NULL, `calories` INTEGER NOT NULL, `proteinG` INTEGER NOT NULL, `carbsG` INTEGER NOT NULL, `fatG` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `coach_plan` (`id` INTEGER NOT NULL, `json` TEXT NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
)
