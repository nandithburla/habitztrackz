package com.habitztrackz.app.domain.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate

@Serializable
enum class HabitType(val displayName: String, val shortLabel: String) {
    YES_NO("Yes / No", "Yes/No"),
    NUMERICAL("Measurable Numerical", "Numerical"),
    DURATION("Duration-Based", "Duration"),
    QUIT_AVOID("Quit / Avoid", "Quit"),
    LIMIT("Limit-Based", "Limit")
}

@Serializable
enum class HabitStatus(val label: String) {
    PENDING("Pending"),
    COMPLETED("Completed"),
    PARTIAL("Partial"),
    SKIPPED("Skipped"),
    MISSED("Missed"),
    PAUSED("Paused")
}

@Serializable
enum class ScheduleType(val displayName: String) {
    DAILY("Every day"),
    WEEKDAYS("Selected weekdays"),
    WEEKLY_FREQUENCY("Weekly target"),
    REPEAT_INTERVAL("Repeat interval"),
    SPECIFIC_DATES("Specific dates")
}

@Serializable
enum class HabitPriority(val label: String, val sortWeight: Int) {
    ESSENTIAL("Essential", 4),
    HIGH("High", 3),
    MEDIUM("Medium", 2),
    LOW("Low", 1)
}

@Serializable
enum class SkipBehavior(val displayName: String, val description: String) {
    PRESERVE_STREAK("Preserve streak", "Skipped occurrences do not break your streak."),
    BREAK_STREAK("Reset streak", "Skipping resets the active streak to zero."),
    COUNT_AS_NEUTRAL("Exclude from rate", "Skipped occurrences are excluded from completion rate and preserve streak.")
}

@Serializable
enum class DashboardStyle(val displayName: String) {
    MINIMAL("Minimal"),
    DETAILED("Detailed"),
    CUSTOM_TEMPLATE("Template")
}

@Serializable
enum class DashboardTemplate(val displayName: String, val description: String) {
    FOCUS_GRID("Focus Grid", "Progress summary with visual habit cards grouped by status."),
    MORNING_EVENING("Priority Flow", "Essential & high-priority habits spotlighted above standard routines."),
    COMPACT_TRACKER("Compact List", "Dense single-line tracker optimized for large habit lists.")
}

@Serializable
enum class ThemeMode(val displayName: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
enum class AchievementCategory(val displayName: String) {
    CONSISTENCY("Consistency"),
    COMPLETION_MILESTONES("Completion Milestones"),
    STREAK_MILESTONES("Streak Milestones"),
    PERSONAL_RECORDS("Personal Records"),
    CHALLENGE_MILESTONES("Challenge Milestones"),
    SPECIAL("Special")
}

@Serializable
enum class ChallengeGoalType(val displayName: String) {
    TOTAL_COMPLETIONS("Total habit completions"),
    STREAK_DAYS("Consecutive streak days"),
    COMPLETION_RATE("Completion rate target (%)")
}

@Serializable
enum class ChallengeStatus(val label: String) {
    ACTIVE("Active"),
    COMPLETED("Completed"),
    TERMINATED("Ended Early"),
    EXPIRED("Ended")
}

@Serializable
enum class JournalMood(val label: String, val score: Int, val emoji: String) {
    AWFUL("Low", 1, "😞"),
    MEH("Flat", 2, "😐"),
    OKAY("Steady", 3, "🙂"),
    GOOD("Good", 4, "😊"),
    GREAT("Energized", 5, "✨")
}

data class LocalProfile(
    val id: Int = 1,
    val displayName: String = "",
    val photoPath: String? = null,
    val anonymousSocialId: String,
    val socialDisplayName: String = "",
    val onboardingCompleted: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

data class HabitScheduleVersion(
    val id: Long = 0,
    val habitId: Long,
    val effectiveFromDate: LocalDate,
    val scheduleType: ScheduleType = ScheduleType.DAILY,
    val weekdaysMask: Int = 0b1111111, // Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64
    val weeklyTargetCount: Int = 3,
    val intervalDays: Int = 2,
    val specificDates: Set<LocalDate> = emptySet(),
    val targetValueSnapshot: Double = 1.0
) {
    fun isWeekdaySelected(dayOfWeek: DayOfWeek): Boolean {
        val bit = 1 shl (dayOfWeek.value - 1)
        return (weekdaysMask and bit) != 0
    }

    fun selectedWeekdays(): Set<DayOfWeek> = DayOfWeek.entries.filter { isWeekdaySelected(it) }.toSet()

    companion object {
        fun maskFromWeekdays(days: Collection<DayOfWeek>): Int {
            var mask = 0
            for (d in days) {
                mask = mask or (1 shl (d.value - 1))
            }
            return mask
        }
    }
}

data class HabitReminder(
    val id: Long = 0,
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
    /** Text shown on the alarm screen; empty shows the habit name. */
    val label: String = "",
    /** Alarm screen background: "builtin:<id>", an app-private image path, or null for the default. */
    val wallpaper: String? = null,
    /** Seconds over which the alarm sound fades in; 0 starts at full volume. */
    val fadeInSeconds: Int = 20,
    /** Alarm loudness as a percent of the phone's alarm volume. */
    val alarmVolume: Int = 100
)

data class Habit(
    val id: Long = 0,
    val name: String,
    val description: String = "",
    val type: HabitType = HabitType.YES_NO,
    val category: String = "Health",
    val groupName: String = "",
    val iconName: String = "check_circle",
    val colorHex: Long = 0xFF0F766E,
    val customImagePath: String? = null,
    val targetValue: Double = 1.0,
    val unit: String = "",
    val priority: HabitPriority = HabitPriority.MEDIUM,
    val startDate: LocalDate = LocalDate.now(),
    val isPaused: Boolean = false,
    val pausedFromDate: LocalDate? = null,
    val isArchived: Boolean = false,
    val skipBehavior: SkipBehavior = SkipBehavior.PRESERVE_STREAK,
    val autoComplete: Boolean = true,
    val retainAboveTarget: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

data class HabitRecord(
    val id: Long = 0,
    val habitId: Long,
    val date: LocalDate,
    val status: HabitStatus = HabitStatus.PENDING,
    val progressValue: Double = 0.0,
    val targetValueSnapshot: Double = 1.0,
    val habitTypeSnapshot: HabitType = HabitType.YES_NO,
    val note: String = "",
    val completedAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
) {
    val completionRatio: Float
        get() {
            if (targetValueSnapshot <= 0.0) return if (status == HabitStatus.COMPLETED) 1f else 0f
            return when (habitTypeSnapshot) {
                HabitType.YES_NO -> if (status == HabitStatus.COMPLETED || progressValue >= 1.0) 1f else 0f
                HabitType.QUIT_AVOID -> if (status == HabitStatus.COMPLETED) 1f else 0f
                HabitType.LIMIT -> {
                    if (status == HabitStatus.COMPLETED) 1f
                    else if (progressValue > targetValueSnapshot) 0f
                    else (progressValue / targetValueSnapshot).toFloat().coerceIn(0f, 1f)
                }
                HabitType.NUMERICAL, HabitType.DURATION -> (progressValue / targetValueSnapshot).toFloat().coerceIn(0f, 1f)
            }
        }
}

data class StreakResult(
    val currentStreak: Int,
    val longestStreak: Int,
    val isAtRiskToday: Boolean,
    val statusExplanation: String
)

data class HabitWithTodayState(
    val habit: Habit,
    val activeSchedule: HabitScheduleVersion,
    val todayRecord: HabitRecord?,
    val effectiveStatus: HabitStatus,
    val isScheduledToday: Boolean,
    val streak: StreakResult,
    val reminders: List<HabitReminder>
)

data class JournalEntry(
    val id: Long = 0,
    val date: LocalDate,
    val content: String = "",
    val mood: JournalMood? = null,
    val tags: List<String> = emptyList(),
    val photoPaths: List<String> = emptyList(),
    val habitNotes: Map<Long, String> = emptyMap(),
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

data class Achievement(
    val id: Long = 0,
    val code: String,
    val category: AchievementCategory,
    val title: String,
    val description: String,
    val targetValue: Int,
    val currentProgress: Int = 0,
    val isUnlocked: Boolean = false,
    val unlockedAtEpochMs: Long? = null,
    val isCustom: Boolean = false, // V1.1 forward-compatibility hook
    val ruleJson: String? = null   // V1.1 forward-compatibility hook
)

data class PersonalChallenge(
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val templateCode: String? = null,
    val linkedHabitId: Long? = null,
    val goalType: ChallengeGoalType = ChallengeGoalType.TOTAL_COMPLETIONS,
    val targetValue: Int = 21,
    val currentValue: Int = 0,
    val startDate: LocalDate = LocalDate.now(),
    val endDate: LocalDate = LocalDate.now().plusDays(20),
    val status: ChallengeStatus = ChallengeStatus.ACTIVE,
    val completedAtEpochMs: Long? = null
) {
    val progressPercent: Float
        get() = if (targetValue <= 0) 0f else (currentValue.toFloat() / targetValue.toFloat()).coerceIn(0f, 1f)
}

@Serializable
data class SocialParticipant(
    val participantId: String,
    val displayName: String,
    val progressPercent: Double,
    val isCreator: Boolean = false,
    val updatedAtIso: String = "",
    val rank: Int = 0
)

@Serializable
data class SocialJoinRequest(
    val requestId: String,
    val participantId: String,
    val displayName: String,
    val requestedAtIso: String = ""
)

enum class SocialMembership(val label: String) {
    PENDING("Waiting for approval"),
    APPROVED("Participant"),
    REJECTED("Request declined"),
    REMOVED("No longer a participant")
}

data class SocialChallenge(
    val serverId: String,
    val inviteCode: String,
    val title: String,
    val description: String,
    val isCreator: Boolean,
    /** Keystore-encrypted participant credential; decrypted only inside SocialChallengeRepository. */
    val encryptedCredential: String? = null,
    val myParticipantId: String? = null,
    val membership: SocialMembership = SocialMembership.APPROVED,
    val lastSubmittedDayIso: String? = null,
    val linkedHabitId: Long? = null,
    val status: ChallengeStatus = ChallengeStatus.ACTIVE,
    val startDateIso: String,
    val endDateIso: String,
    val myProgressPercent: Double = 0.0,
    val participants: List<SocialParticipant> = emptyList(),
    val pendingJoinRequests: List<SocialJoinRequest> = emptyList(),
    val lastSyncedAtEpochMs: Long = System.currentTimeMillis()
)

data class DaySummary(
    val date: LocalDate,
    val scheduledCount: Int,
    val completedCount: Int,
    val partialCount: Int,
    val skippedCount: Int,
    val missedCount: Int,
    val completionRate: Float,
    val hasJournal: Boolean
)

data class DailyTrendPoint(
    val date: LocalDate,
    val completionRate: Float,
    val completedCount: Int,
    val scheduledCount: Int
)

data class OverallAnalytics(
    val overallCompletionRate: Float,
    val totalCompletedOccurrences: Int,
    val totalEligibleOccurrences: Int,
    val activeStreaksCount: Int,
    val bestCurrentStreak: Int,
    val allTimeLongestStreak: Int,
    val last30DaysTrend: List<DailyTrendPoint>,
    val weekdayCompletionRates: Map<DayOfWeek, Float>,
    val perHabitSummaries: List<HabitAnalytics>
)

data class HabitAnalytics(
    val habitId: Long,
    val habitName: String,
    val colorHex: Long,
    val completionRate: Float,
    val currentStreak: Int,
    val longestStreak: Int,
    val completedCount: Int,
    val partialCount: Int,
    val skippedCount: Int,
    val missedCount: Int,
    val eligibleCount: Int,
    val currentMonthRate: Float,
    val previousMonthRate: Float,
    val weekdayAdherence: Map<DayOfWeek, Float>
)
