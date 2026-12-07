package com.habitztrackz.app.domain.engine

import com.habitztrackz.app.domain.model.ChallengeGoalType
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.PersonalChallenge
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class PersonalChallengeTemplate(
    val code: String,
    val title: String,
    val description: String,
    val goalType: ChallengeGoalType,
    val targetValue: Int,
    val durationDays: Int
)

object ChallengeProgressEngine {

    fun predefinedTemplates(): List<PersonalChallengeTemplate> = listOf(
        PersonalChallengeTemplate(
            code = "tpl_21_day_kickstart",
            title = "21-Day Kickstart",
            description = "Complete 21 habit occurrences within 21 days to lock in a new routine.",
            goalType = ChallengeGoalType.TOTAL_COMPLETIONS,
            targetValue = 21,
            durationDays = 21
        ),
        PersonalChallengeTemplate(
            code = "tpl_7_day_streak",
            title = "7-Day Focus Sprint",
            description = "Build a 7-occurrence unbroken streak in a single week.",
            goalType = ChallengeGoalType.STREAK_DAYS,
            targetValue = 7,
            durationDays = 10
        ),
        PersonalChallengeTemplate(
            code = "tpl_30_day_consistency",
            title = "30-Day 85% Consistency",
            description = "Maintain at least an 85% completion rate over 30 days.",
            goalType = ChallengeGoalType.COMPLETION_RATE,
            targetValue = 85,
            durationDays = 30
        ),
        PersonalChallengeTemplate(
            code = "tpl_50_completions",
            title = "50 Wins Month",
            description = "Record 50 total habit completions across all active habits in 30 days.",
            goalType = ChallengeGoalType.TOTAL_COMPLETIONS,
            targetValue = 50,
            durationDays = 30
        )
    )

    fun evaluatePersonalChallenge(
        challenge: PersonalChallenge,
        habits: List<Habit>,
        versionsByHabit: Map<Long, List<HabitScheduleVersion>>,
        recordsByHabit: Map<Long, List<HabitRecord>>,
        today: LocalDate,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PersonalChallenge {
        if (challenge.status == ChallengeStatus.COMPLETED || challenge.status == ChallengeStatus.TERMINATED) {
            return challenge
        }

        val scopedHabits = if (challenge.linkedHabitId != null) {
            habits.filter { it.id == challenge.linkedHabitId }
        } else {
            habits.filter { !it.isArchived }
        }

        val endBound = minOf(today, challenge.endDate)
        val measuredValue: Int = when (challenge.goalType) {
            ChallengeGoalType.TOTAL_COMPLETIONS -> {
                scopedHabits.sumOf { habit ->
                    recordsByHabit[habit.id].orEmpty().count { rec ->
                        !rec.date.isBefore(challenge.startDate) &&
                            !rec.date.isAfter(endBound) &&
                            rec.status == HabitStatus.COMPLETED
                    }
                }
            }
            ChallengeGoalType.STREAK_DAYS -> {
                scopedHabits.maxOfOrNull { habit ->
                    val filteredRecords = recordsByHabit[habit.id].orEmpty().filter {
                        !it.date.isBefore(challenge.startDate) && !it.date.isAfter(endBound)
                    }
                    val scopedHabit = habit.copy(startDate = maxOf(habit.startDate, challenge.startDate))
                    StreakEngine.calculateStreak(
                        habit = scopedHabit,
                        versions = versionsByHabit[habit.id].orEmpty(),
                        records = filteredRecords,
                        today = endBound
                    ).longestStreak
                } ?: 0
            }
            ChallengeGoalType.COMPLETION_RATE -> {
                var eligible = 0
                var completed = 0
                for (habit in scopedHabits) {
                    val versions = versionsByHabit[habit.id].orEmpty()
                    val recMap = recordsByHabit[habit.id].orEmpty().associateBy { it.date }
                    var cursor = maxOf(habit.startDate, challenge.startDate)
                    while (!cursor.isAfter(endBound)) {
                        if (ScheduleEngine.isScheduledOn(habit, versions, cursor)) {
                            val status = ScheduleEngine.evaluateStatus(habit, versions, recMap[cursor], cursor, today)
                            if (status != HabitStatus.PAUSED) {
                                eligible++
                                if (status == HabitStatus.COMPLETED) completed++
                            }
                        }
                        cursor = cursor.plusDays(1)
                    }
                }
                if (eligible == 0) 0 else ((completed.toDouble() / eligible.toDouble()) * 100.0).toInt()
            }
        }

        val reachedTarget = measuredValue >= challenge.targetValue
        val expired = !reachedTarget && today.isAfter(challenge.endDate)

        val newStatus = when {
            reachedTarget -> ChallengeStatus.COMPLETED
            expired -> ChallengeStatus.EXPIRED
            else -> ChallengeStatus.ACTIVE
        }

        return challenge.copy(
            currentValue = measuredValue,
            status = newStatus,
            completedAtEpochMs = if (newStatus == ChallengeStatus.COMPLETED) {
                challenge.completedAtEpochMs ?: nowEpochMs
            } else null
        )
    }

    /**
     * Computes ONLY the numeric progress percentage (0.0..100.0) of a locally linked habit
     * within a social challenge window. No personal habit name, notes, or private history ever leave the device.
     */
    fun computeSocialProgressPercent(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        records: List<HabitRecord>,
        startDate: LocalDate,
        endDate: LocalDate,
        today: LocalDate
    ): Double {
        val totalWindowDays = ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(0) + 1
        var totalScheduledInWindow = 0
        var completedSoFar = 0
        val recordMap = records.associateBy { it.date }

        for (offset in 0 until totalWindowDays) {
            val day = startDate.plusDays(offset)
            val effectiveHabit = habit.copy(startDate = minOf(habit.startDate, startDate))
            if (ScheduleEngine.isScheduledOn(effectiveHabit, versions, day)) {
                totalScheduledInWindow++
                if (!day.isAfter(today)) {
                    val status = ScheduleEngine.evaluateStatus(effectiveHabit, versions, recordMap[day], day, today)
                    if (status == HabitStatus.COMPLETED) {
                        completedSoFar++
                    }
                }
            }
        }

        if (totalScheduledInWindow == 0) return 0.0
        return ((completedSoFar.toDouble() / totalScheduledInWindow.toDouble()) * 100.0)
            .coerceIn(0.0, 100.0)
    }
}
