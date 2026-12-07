package com.habitztrackz.app.domain.engine

import com.habitztrackz.app.domain.model.DailyTrendPoint
import com.habitztrackz.app.domain.model.DaySummary
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitAnalytics
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.OverallAnalytics
import com.habitztrackz.app.domain.model.SkipBehavior
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Pure Kotlin analytics engine.
 * Rule: Completion rate = completed eligible scheduled occurrences / total eligible scheduled occurrences.
 * Unscheduled days and paused days never count as failures.
 */
object AnalyticsEngine {

    fun computeOverallAnalytics(
        habits: List<Habit>,
        versionsByHabit: Map<Long, List<HabitScheduleVersion>>,
        recordsByHabit: Map<Long, List<HabitRecord>>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY
    ): OverallAnalytics {
        val activeHabits = habits.filter { !it.isArchived }
        if (activeHabits.isEmpty()) {
            return OverallAnalytics(
                overallCompletionRate = 0f,
                totalCompletedOccurrences = 0,
                totalEligibleOccurrences = 0,
                activeStreaksCount = 0,
                bestCurrentStreak = 0,
                allTimeLongestStreak = 0,
                last30DaysTrend = buildEmptyTrend(today),
                weekdayCompletionRates = DayOfWeek.entries.associateWith { 0f },
                perHabitSummaries = emptyList()
            )
        }

        val perHabit = activeHabits.map { habit ->
            computeHabitAnalytics(
                habit = habit,
                versions = versionsByHabit[habit.id].orEmpty(),
                records = recordsByHabit[habit.id].orEmpty(),
                today = today,
                firstDayOfWeek = firstDayOfWeek
            )
        }

        val totalCompleted = perHabit.sumOf { it.completedCount }
        val totalEligible = perHabit.sumOf { it.eligibleCount }
        val overallRate = if (totalEligible == 0) 0f else (totalCompleted.toFloat() / totalEligible.toFloat())

        // Last 30 days daily trend
        val trend = (29 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            var scheduled = 0
            var completed = 0
            for (habit in activeHabits) {
                val versions = versionsByHabit[habit.id].orEmpty()
                if (!ScheduleEngine.isScheduledOn(habit, versions, day)) continue
                if (ScheduleEngine.isPausedOn(habit, day)) continue
                val record = recordsByHabit[habit.id].orEmpty().firstOrNull { it.date == day }
                val status = ScheduleEngine.evaluateStatus(habit, versions, record, day, today)
                if (status == HabitStatus.PAUSED) continue
                if (status == HabitStatus.SKIPPED && habit.skipBehavior == SkipBehavior.COUNT_AS_NEUTRAL) continue
                scheduled++
                if (status == HabitStatus.COMPLETED) completed++
            }
            DailyTrendPoint(
                date = day,
                completionRate = if (scheduled == 0) 0f else completed.toFloat() / scheduled.toFloat(),
                completedCount = completed,
                scheduledCount = scheduled
            )
        }

        val weekdayMap = DayOfWeek.entries.associateWith { dow ->
            val rates = perHabit.mapNotNull { it.weekdayAdherence[dow] }.filter { it >= 0f }
            if (rates.isEmpty()) 0f else rates.average().toFloat()
        }

        return OverallAnalytics(
            overallCompletionRate = overallRate,
            totalCompletedOccurrences = totalCompleted,
            totalEligibleOccurrences = totalEligible,
            activeStreaksCount = perHabit.count { it.currentStreak > 0 },
            bestCurrentStreak = perHabit.maxOfOrNull { it.currentStreak } ?: 0,
            allTimeLongestStreak = perHabit.maxOfOrNull { it.longestStreak } ?: 0,
            last30DaysTrend = trend,
            weekdayCompletionRates = weekdayMap,
            perHabitSummaries = perHabit.sortedByDescending { it.completionRate }
        )
    }

    fun computeHabitAnalytics(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        records: List<HabitRecord>,
        today: LocalDate,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY
    ): HabitAnalytics {
        val recordMap = records.associateBy { it.date }
        val streak = StreakEngine.calculateStreak(habit, versions, records, today, firstDayOfWeek)

        var completed = 0
        var partial = 0
        var skipped = 0
        var missed = 0
        var eligible = 0

        val currentMonth = YearMonth.from(today)
        val prevMonth = currentMonth.minusMonths(1)
        var curMonthEligible = 0
        var curMonthCompleted = 0
        var prevMonthEligible = 0
        var prevMonthCompleted = 0

        val dowEligible = mutableMapOf<DayOfWeek, Int>()
        val dowCompleted = mutableMapOf<DayOfWeek, Int>()

        var cursor = habit.startDate
        while (!cursor.isAfter(today)) {
            if (ScheduleEngine.isScheduledOn(habit, versions, cursor)) {
                val status = ScheduleEngine.evaluateStatus(habit, versions, recordMap[cursor], cursor, today)
                val isCountedEligible = when (status) {
                    HabitStatus.PAUSED -> false
                    HabitStatus.SKIPPED -> habit.skipBehavior != SkipBehavior.COUNT_AS_NEUTRAL
                    else -> true
                }

                when (status) {
                    HabitStatus.COMPLETED -> completed++
                    HabitStatus.PARTIAL -> partial++
                    HabitStatus.SKIPPED -> skipped++
                    HabitStatus.MISSED -> missed++
                    else -> Unit
                }

                if (isCountedEligible) {
                    eligible++
                    dowEligible[cursor.dayOfWeek] = (dowEligible[cursor.dayOfWeek] ?: 0) + 1
                    if (status == HabitStatus.COMPLETED) {
                        dowCompleted[cursor.dayOfWeek] = (dowCompleted[cursor.dayOfWeek] ?: 0) + 1
                    }

                    val ym = YearMonth.from(cursor)
                    if (ym == currentMonth) {
                        curMonthEligible++
                        if (status == HabitStatus.COMPLETED) curMonthCompleted++
                    } else if (ym == prevMonth) {
                        prevMonthEligible++
                        if (status == HabitStatus.COMPLETED) prevMonthCompleted++
                    }
                }
            }
            cursor = cursor.plusDays(1)
        }

        val weekdayAdherence = DayOfWeek.entries.associateWith { dow ->
            val e = dowEligible[dow] ?: 0
            if (e == 0) 0f else (dowCompleted[dow] ?: 0).toFloat() / e.toFloat()
        }

        return HabitAnalytics(
            habitId = habit.id,
            habitName = habit.name,
            colorHex = habit.colorHex,
            completionRate = if (eligible == 0) 0f else completed.toFloat() / eligible.toFloat(),
            currentStreak = streak.currentStreak,
            longestStreak = streak.longestStreak,
            completedCount = completed,
            partialCount = partial,
            skippedCount = skipped,
            missedCount = missed,
            eligibleCount = eligible,
            currentMonthRate = if (curMonthEligible == 0) 0f else curMonthCompleted.toFloat() / curMonthEligible.toFloat(),
            previousMonthRate = if (prevMonthEligible == 0) 0f else prevMonthCompleted.toFloat() / prevMonthEligible.toFloat(),
            weekdayAdherence = weekdayAdherence
        )
    }

    fun computeDaySummary(
        date: LocalDate,
        habits: List<Habit>,
        versionsByHabit: Map<Long, List<HabitScheduleVersion>>,
        recordsByHabit: Map<Long, List<HabitRecord>>,
        journalDates: Set<LocalDate>,
        today: LocalDate
    ): DaySummary {
        var scheduled = 0
        var completed = 0
        var partial = 0
        var skipped = 0
        var missed = 0

        for (habit in habits) {
            if (habit.isArchived) continue
            val versions = versionsByHabit[habit.id].orEmpty()
            if (!ScheduleEngine.isScheduledOn(habit, versions, date)) continue
            val record = recordsByHabit[habit.id].orEmpty().firstOrNull { it.date == date }
            val status = ScheduleEngine.evaluateStatus(habit, versions, record, date, today)
            if (status == HabitStatus.PAUSED) continue
            scheduled++
            when (status) {
                HabitStatus.COMPLETED -> completed++
                HabitStatus.PARTIAL -> partial++
                HabitStatus.SKIPPED -> skipped++
                HabitStatus.MISSED -> missed++
                else -> Unit
            }
        }

        return DaySummary(
            date = date,
            scheduledCount = scheduled,
            completedCount = completed,
            partialCount = partial,
            skippedCount = skipped,
            missedCount = missed,
            completionRate = if (scheduled == 0) 0f else completed.toFloat() / scheduled.toFloat(),
            hasJournal = journalDates.contains(date)
        )
    }

    private fun buildEmptyTrend(today: LocalDate): List<DailyTrendPoint> =
        (29 downTo 0).map { DailyTrendPoint(today.minusDays(it.toLong()), 0f, 0, 0) }
}
