package com.habitztrackz.app.domain.engine

import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Pure Kotlin scheduling and occurrence status engine.
 * Independent of Android UI and database frameworks.
 */
object ScheduleEngine {

    /**
     * Finds the schedule version effective on [date].
     * Historical schedule changes never rewrite past occurrences.
     */
    fun resolveScheduleForDate(
        versions: List<HabitScheduleVersion>,
        date: LocalDate,
        fallbackStartDate: LocalDate = date,
        fallbackTarget: Double = 1.0
    ): HabitScheduleVersion {
        if (versions.isEmpty()) {
            return HabitScheduleVersion(
                habitId = 0,
                effectiveFromDate = fallbackStartDate,
                scheduleType = ScheduleType.DAILY,
                targetValueSnapshot = fallbackTarget
            )
        }
        val sorted = versions.sortedBy { it.effectiveFromDate }
        val active = sorted.lastOrNull { !it.effectiveFromDate.isAfter(date) }
        return active ?: sorted.first()
    }

    /**
     * Returns true if the habit is scheduled on [date] under its effective schedule version.
     * Note: For WEEKLY_FREQUENCY, every day of the week is eligible to log progress toward
     * the weekly frequency target.
     */
    fun isScheduledOn(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        date: LocalDate
    ): Boolean {
        if (date.isBefore(habit.startDate)) return false
        val version = resolveScheduleForDate(versions, date, habit.startDate, habit.targetValue)
        return isDateMatchingVersion(version, habit.startDate, date)
    }

    fun isDateMatchingVersion(
        version: HabitScheduleVersion,
        habitStartDate: LocalDate,
        date: LocalDate
    ): Boolean {
        if (date.isBefore(habitStartDate)) return false
        return when (version.scheduleType) {
            ScheduleType.DAILY -> true
            ScheduleType.WEEKDAYS -> version.isWeekdaySelected(date.dayOfWeek)
            ScheduleType.WEEKLY_FREQUENCY -> true
            ScheduleType.REPEAT_INTERVAL -> {
                val interval = version.intervalDays.coerceAtLeast(1).toLong()
                val anchor = if (version.effectiveFromDate.isAfter(habitStartDate)) {
                    version.effectiveFromDate
                } else {
                    habitStartDate
                }
                val diff = ChronoUnit.DAYS.between(anchor, date)
                diff >= 0 && diff % interval == 0L
            }
            ScheduleType.SPECIFIC_DATES -> version.specificDates.contains(date)
        }
    }

    fun isPausedOn(habit: Habit, date: LocalDate): Boolean {
        if (!habit.isPaused) return false
        val pausedFrom = habit.pausedFromDate ?: return true
        return !date.isBefore(pausedFrom)
    }

    /**
     * Evaluates the canonical status of a habit on [date].
     * Only reaching 100% of target counts as COMPLETED.
     */
    fun evaluateStatus(
        habit: Habit,
        versions: List<HabitScheduleVersion>,
        record: HabitRecord?,
        date: LocalDate,
        today: LocalDate
    ): HabitStatus {
        if (record?.status == HabitStatus.PAUSED || isPausedOn(habit, date)) {
            return HabitStatus.PAUSED
        }
        if (record?.status == HabitStatus.SKIPPED) {
            return HabitStatus.SKIPPED
        }

        val scheduled = isScheduledOn(habit, versions, date)

        if (record != null) {
            if (record.status == HabitStatus.COMPLETED) return HabitStatus.COMPLETED
            val target = record.targetValueSnapshot.coerceAtLeast(0.0001)
            when (record.habitTypeSnapshot) {
                HabitType.YES_NO -> {
                    if (record.progressValue >= 1.0) return HabitStatus.COMPLETED
                }
                HabitType.NUMERICAL, HabitType.DURATION -> {
                    if (record.progressValue >= target) return HabitStatus.COMPLETED
                    if (record.progressValue > 0.0) {
                        return if (date.isBefore(today) && scheduled) HabitStatus.MISSED else HabitStatus.PARTIAL
                    }
                }
                HabitType.QUIT_AVOID -> {
                    if (record.status == HabitStatus.MISSED || record.progressValue > 0.0) {
                        return HabitStatus.MISSED
                    }
                }
                HabitType.LIMIT -> {
                    if (record.progressValue > target) return HabitStatus.MISSED
                    if (record.status == HabitStatus.COMPLETED) return HabitStatus.COMPLETED
                    if (record.progressValue > 0.0 && !date.isBefore(today)) return HabitStatus.PARTIAL
                }
            }
        }

        if (!scheduled) return HabitStatus.PENDING

        return if (date.isBefore(today)) {
            HabitStatus.MISSED
        } else {
            HabitStatus.PENDING
        }
    }

    /**
     * Computes updated HabitRecord when user increments, sets, or manually completes progress.
     * Preserves above-target progress when [habit.retainAboveTarget] is enabled.
     */
    fun applyProgressUpdate(
        habit: Habit,
        existingRecord: HabitRecord?,
        date: LocalDate,
        newProgressValue: Double,
        targetValueForDate: Double,
        explicitComplete: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): HabitRecord {
        val clamped = newProgressValue.coerceAtLeast(0.0)
        val finalProgress = if (!habit.retainAboveTarget &&
            (habit.type == HabitType.NUMERICAL || habit.type == HabitType.DURATION)
        ) {
            clamped.coerceAtMost(targetValueForDate)
        } else {
            clamped
        }

        val computedStatus = when (habit.type) {
            HabitType.YES_NO -> {
                if (explicitComplete || finalProgress >= 1.0) HabitStatus.COMPLETED else HabitStatus.PENDING
            }
            HabitType.NUMERICAL, HabitType.DURATION -> {
                when {
                    explicitComplete -> HabitStatus.COMPLETED
                    habit.autoComplete && finalProgress >= targetValueForDate && targetValueForDate > 0.0 -> HabitStatus.COMPLETED
                    finalProgress > 0.0 -> HabitStatus.PARTIAL
                    else -> HabitStatus.PENDING
                }
            }
            HabitType.QUIT_AVOID -> {
                when {
                    finalProgress > 0.0 -> HabitStatus.MISSED // Recorded a slip
                    explicitComplete -> HabitStatus.COMPLETED
                    else -> HabitStatus.PENDING
                }
            }
            HabitType.LIMIT -> {
                when {
                    finalProgress > targetValueForDate -> HabitStatus.MISSED // Exceeded limit
                    explicitComplete -> HabitStatus.COMPLETED
                    finalProgress > 0.0 -> HabitStatus.PARTIAL
                    else -> HabitStatus.PENDING
                }
            }
        }

        val effectiveProgress = if (explicitComplete && habit.type == HabitType.YES_NO) {
            1.0
        } else if (explicitComplete && (habit.type == HabitType.NUMERICAL || habit.type == HabitType.DURATION)) {
            maxOf(finalProgress, targetValueForDate)
        } else {
            finalProgress
        }

        return HabitRecord(
            id = existingRecord?.id ?: 0,
            habitId = habit.id,
            date = date,
            status = computedStatus,
            progressValue = effectiveProgress,
            targetValueSnapshot = existingRecord?.targetValueSnapshot ?: targetValueForDate,
            habitTypeSnapshot = existingRecord?.habitTypeSnapshot ?: habit.type,
            note = existingRecord?.note ?: "",
            completedAtEpochMs = if (computedStatus == HabitStatus.COMPLETED) {
                existingRecord?.completedAtEpochMs ?: nowEpochMs
            } else null,
            updatedAtEpochMs = nowEpochMs
        )
    }
}
