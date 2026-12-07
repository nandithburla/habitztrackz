package com.habitztrackz.app.domain.engine

import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.domain.model.SkipBehavior
import com.habitztrackz.app.domain.model.StreakResult
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Scheduled-occurrence-aware streak calculation engine.
 * - Unscheduled days never break a streak.
 * - Paused occurrences preserve the streak.
 * - Configurable skip behavior (preserve, reset, or neutral).
 * - Supports historical schedule version transitions and weekly-frequency quotas.
 */
object StreakEngine {

    fun calculateStreak(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        records: List<HabitRecord>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY
    ): StreakResult {
        if (today.isBefore(habit.startDate)) {
            return StreakResult(0, 0, false, "Starts on ${habit.startDate}")
        }

        val currentVersion = ScheduleEngine.resolveScheduleForDate(versions, today, habit.startDate, habit.targetValue)
        if (currentVersion.scheduleType == ScheduleType.WEEKLY_FREQUENCY) {
            return calculateWeeklyFrequencyStreak(habit, versions, records, today, firstDayOfWeek)
        }

        val recordMap = records.associateBy { it.date }
        var longest = 0
        var running = 0

        var cursor = habit.startDate
        while (!cursor.isAfter(today)) {
            val scheduled = ScheduleEngine.isScheduledOn(habit, versions, cursor)
            val record = recordMap[cursor]
            val status = ScheduleEngine.evaluateStatus(habit, versions, record, cursor, today)

            if (!scheduled) {
                // Bonus completion on unscheduled day doesn't hurt; unscheduled day never breaks streak.
                cursor = cursor.plusDays(1)
                continue
            }

            when (status) {
                HabitStatus.COMPLETED -> {
                    running++
                    if (running > longest) longest = running
                }
                HabitStatus.PAUSED -> {
                    // Paused periods preserve active streak
                }
                HabitStatus.SKIPPED -> {
                    when (habit.skipBehavior) {
                        SkipBehavior.PRESERVE_STREAK,
                        SkipBehavior.COUNT_AS_NEUTRAL -> { /* Preserve streak */ }
                        SkipBehavior.BREAK_STREAK -> running = 0
                    }
                }
                HabitStatus.PENDING, HabitStatus.PARTIAL -> {
                    if (cursor.isBefore(today)) {
                        running = 0
                    }
                }
                HabitStatus.MISSED -> {
                    running = 0
                }
            }
            cursor = cursor.plusDays(1)
        }

        val todayScheduled = ScheduleEngine.isScheduledOn(habit, versions, today)
        val todayStatus = ScheduleEngine.evaluateStatus(habit, versions, recordMap[today], today, today)
        val isAtRisk = todayScheduled && running > 0 &&
            (todayStatus == HabitStatus.PENDING || todayStatus == HabitStatus.PARTIAL)

        val explanation = when {
            habit.isPaused -> "Paused — your $running-occurrence streak is safely frozen."
            todayStatus == HabitStatus.COMPLETED -> "On track — $running scheduled occurrence${if (running == 1) "" else "s"} in a row."
            isAtRisk -> "Complete today to extend your $running-occurrence streak."
            !todayScheduled && running > 0 -> "Rest day — $running-occurrence streak preserved."
            running == 0 -> "Complete your next scheduled occurrence to start a new streak."
            else -> "$running-occurrence active streak."
        }

        return StreakResult(
            currentStreak = running,
            longestStreak = longest,
            isAtRiskToday = isAtRisk,
            statusExplanation = explanation
        )
    }

    private fun calculateWeeklyFrequencyStreak(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        records: List<HabitRecord>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek
    ): StreakResult {
        val recordMap = records.associateBy { it.date }
        var weekStart = HabitDayClock.startOfWeek(habit.startDate, firstDayOfWeek)
        val currentWeekStart = HabitDayClock.startOfWeek(today, firstDayOfWeek)

        var longestWeeks = 0
        var runningWeeks = 0
        var currentWeekCompletions = 0
        var currentWeekTarget = 1

        while (!weekStart.isAfter(currentWeekStart)) {
            val weekEnd = weekStart.plusDays(6)
            val version = ScheduleEngine.resolveScheduleForDate(
                versions,
                minOf(weekEnd, today),
                habit.startDate,
                habit.targetValue
            )
            val target = version.weeklyTargetCount.coerceIn(1, 7)

            var completions = 0
            var skipped = 0
            var pausedDays = 0
            var day = weekStart
            while (!day.isAfter(weekEnd) && !day.isAfter(today)) {
                if (!day.isBefore(habit.startDate)) {
                    val status = ScheduleEngine.evaluateStatus(habit, versions, recordMap[day], day, today)
                    when (status) {
                        HabitStatus.COMPLETED -> completions++
                        HabitStatus.SKIPPED -> skipped++
                        HabitStatus.PAUSED -> pausedDays++
                        else -> Unit
                    }
                }
                day = day.plusDays(1)
            }

            val isCurrentWeek = weekStart == currentWeekStart
            if (isCurrentWeek) {
                currentWeekCompletions = completions
                currentWeekTarget = target
                if (completions >= target) {
                    runningWeeks++
                    if (runningWeeks > longestWeeks) longestWeeks = runningWeeks
                }
            } else {
                val effectiveTarget = when (habit.skipBehavior) {
                    SkipBehavior.PRESERVE_STREAK, SkipBehavior.COUNT_AS_NEUTRAL ->
                        (target - skipped).coerceAtLeast(0)
                    SkipBehavior.BREAK_STREAK -> target
                }
                if (pausedDays >= 7) {
                    // Entire week paused: preserve streak
                } else if (completions >= effectiveTarget) {
                    runningWeeks++
                    if (runningWeeks > longestWeeks) longestWeeks = runningWeeks
                } else {
                    runningWeeks = 0
                }
            }
            weekStart = weekStart.plusWeeks(1)
        }

        val remainingThisWeek = (currentWeekTarget - currentWeekCompletions).coerceAtLeast(0)
        val isAtRisk = remainingThisWeek > 0 && runningWeeks > 0
        val explanation = when {
            habit.isPaused -> "Paused — weekly streak ($runningWeeks wk) preserved."
            remainingThisWeek == 0 -> "Weekly goal met ($currentWeekCompletions/$currentWeekTarget) — $runningWeeks wk streak!"
            else -> "$currentWeekCompletions/$currentWeekTarget this week ($remainingThisWeek left to keep streak)."
        }

        return StreakResult(
            currentStreak = runningWeeks,
            longestStreak = longestWeeks,
            isAtRiskToday = isAtRisk,
            statusExplanation = explanation
        )
    }
}
