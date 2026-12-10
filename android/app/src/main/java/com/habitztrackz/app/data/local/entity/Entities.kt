package com.habitztrackz.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "local_profile")
data class LocalProfileEntity(
    @PrimaryKey val id: Int = 1,
    val displayName: String = "",
    val photoPath: String? = null,
    val anonymousSocialId: String,
    val socialDisplayName: String = "",
    val onboardingCompleted: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val type: String = "YES_NO",
    val category: String = "Health",
    val groupName: String = "",
    val iconName: String = "check_circle",
    val colorHex: Long = 0xFF0F766E,
    val customImagePath: String? = null,
    val targetValue: Double = 1.0,
    val unit: String = "",
    val priority: String = "MEDIUM",
    val startDateIso: String,
    val isPaused: Boolean = false,
    val pausedFromDateIso: String? = null,
    val isArchived: Boolean = false,
    val skipBehavior: String = "PRESERVE_STREAK",
    val autoComplete: Boolean = true,
    val retainAboveTarget: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "habit_schedule_versions",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("habitId"), Index("effectiveFromDateIso")]
)
data class HabitScheduleVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val effectiveFromDateIso: String,
    val scheduleType: String = "DAILY",
    val weekdaysMask: Int = 0b1111111,
    val weeklyTargetCount: Int = 3,
    val intervalDays: Int = 2,
    val specificDatesJson: String = "[]",
    val targetValueSnapshot: Double = 1.0
)

@Serializable
@Entity(
    tableName = "habit_records",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["habitId", "dateIso"], unique = true), Index("dateIso")]
)
data class HabitRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val dateIso: String,
    val status: String = "PENDING",
    val progressValue: Double = 0.0,
    val targetValueSnapshot: Double = 1.0,
    val habitTypeSnapshot: String = "YES_NO",
    val note: String = "",
    val completedAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "habit_reminders",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("habitId")]
)
data class HabitReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val hour: Int,
    val minute: Int,
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val repeatCount: Int = 1,
    val repeatIntervalMinutes: Int = 5,
    val isAlarmStyle: Boolean = false,
    val overrideQuietHours: Boolean = false,
    val isEnabled: Boolean = true,
    /** Text shown big on the alarm screen; empty shows the habit name. */
    @ColumnInfo(defaultValue = "") val label: String = "",
    /** Alarm screen background: "builtin:<id>", an app-private image path, or null for the default. */
    val wallpaper: String? = null,
    /** Seconds over which the alarm sound fades in; 0 starts at full volume. */
    @ColumnInfo(defaultValue = "20") val fadeInSeconds: Int = 20,
    /** Alarm loudness as a percent of the phone's alarm volume. */
    @ColumnInfo(defaultValue = "100") val alarmVolume: Int = 100
)

@Serializable
@Entity(
    tableName = "journal_entries",
    indices = [Index(value = ["dateIso"], unique = true)]
)
data class JournalEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val content: String = "",
    val mood: String? = null,
    val tagsJson: String = "[]",
    val photoPathsJson: String = "[]",
    val habitNotesJson: String = "{}",
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "achievements",
    indices = [Index(value = ["code"], unique = true)]
)
data class AchievementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val category: String,
    val title: String,
    val description: String,
    val targetValue: Int,
    val currentProgress: Int = 0,
    val isUnlocked: Boolean = false,
    val unlockedAtEpochMs: Long? = null,
    val isCustom: Boolean = false,
    val ruleJson: String? = null
)

@Serializable
@Entity(tableName = "personal_challenges")
data class PersonalChallengeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val templateCode: String? = null,
    val linkedHabitId: Long? = null,
    val goalType: String = "TOTAL_COMPLETIONS",
    val targetValue: Int = 21,
    val currentValue: Int = 0,
    val startDateIso: String,
    val endDateIso: String,
    val status: String = "ACTIVE",
    val completedAtEpochMs: Long? = null
)

@Serializable
@Entity(tableName = "social_challenges_cache")
data class SocialChallengeCacheEntity(
    @PrimaryKey val serverId: String,
    val inviteCode: String,
    val title: String,
    val description: String = "",
    val isCreator: Boolean = false,
    /** Since DB v2: this participant's credential, encrypted with an Android Keystore key ("ks1:…"). */
    val creatorToken: String? = null,
    val linkedHabitId: Long? = null,
    val status: String = "ACTIVE",
    val startDateIso: String,
    val endDateIso: String,
    val myProgressPercent: Double = 0.0,
    val participantsJson: String = "[]",
    val pendingJoinRequestsJson: String = "[]",
    val lastSyncedAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "NULL") val myParticipantId: String? = null,
    @ColumnInfo(defaultValue = "APPROVED") val membershipStatus: String = "APPROVED",
    @ColumnInfo(defaultValue = "NULL") val lastSubmittedDayIso: String? = null
)

/**
 * Forward-compatible dashboard layout configuration (V1.0 templates + V1.1 custom drag-and-drop slots).
 */
@Serializable
@Entity(tableName = "dashboard_layout_config")
data class DashboardLayoutConfigEntity(
    @PrimaryKey val id: Int = 1,
    val activeStyle: String = "DETAILED",
    val activeTemplate: String = "FOCUS_GRID",
    val sectionsOrderJson: String = "[\"HERO_SUMMARY\",\"REMINDERS_STRIP\",\"PENDING_HABITS\",\"COMPLETED_HABITS\",\"QUICK_STATS\"]",
    val hiddenSectionsJson: String = "[]"
)
