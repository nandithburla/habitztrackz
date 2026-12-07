package com.habitztrackz.app

import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.security.BackupCrypto
import com.habitztrackz.app.core.util.CsvExporter
import com.habitztrackz.app.domain.engine.AchievementEngine
import com.habitztrackz.app.domain.engine.AchievementSnapshot
import com.habitztrackz.app.domain.engine.AnalyticsEngine
import com.habitztrackz.app.domain.engine.ChallengeProgressEngine
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.engine.StreakEngine
import com.habitztrackz.app.domain.model.ChallengeGoalType
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.PersonalChallenge
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.domain.model.SkipBehavior
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class HabitzCoreEnginesTest {

    @Test
    fun `mwf habit streak ignores unscheduled days`() {
        // 2026-06-01 is Monday
        val start = LocalDate.of(2026, 6, 1)
        val habit = Habit(id = 1, name = "Gym", startDate = start)
        val mwfMask = HabitScheduleVersion.maskFromWeekdays(
            listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        )
        val versions = listOf(
            HabitScheduleVersion(
                habitId = 1,
                effectiveFromDate = start,
                scheduleType = ScheduleType.WEEKDAYS,
                weekdaysMask = mwfMask
            )
        )
        val records = listOf(
            HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 1), status = HabitStatus.COMPLETED, progressValue = 1.0),
            HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 3), status = HabitStatus.COMPLETED, progressValue = 1.0),
            HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 5), status = HabitStatus.COMPLETED, progressValue = 1.0)
        )

        // Evaluated on Saturday 2026-06-06 (unscheduled day)
        val result = StreakEngine.calculateStreak(habit, versions, records, LocalDate.of(2026, 6, 6))
        assertEquals(3, result.currentStreak)
        assertEquals(3, result.longestStreak)
        assertFalse(result.isAtRiskToday)
    }

    @Test
    fun `skip behavior preserves or breaks streak according to configuration`() {
        val start = LocalDate.of(2026, 6, 1)
        val versions = listOf(HabitScheduleVersion(habitId = 1, effectiveFromDate = start, scheduleType = ScheduleType.DAILY))
        val records = listOf(
            HabitRecord(habitId = 1, date = start, status = HabitStatus.COMPLETED, progressValue = 1.0),
            HabitRecord(habitId = 1, date = start.plusDays(1), status = HabitStatus.SKIPPED, progressValue = 0.0),
            HabitRecord(habitId = 1, date = start.plusDays(2), status = HabitStatus.COMPLETED, progressValue = 1.0)
        )

        val preserveHabit = Habit(id = 1, name = "Read", startDate = start, skipBehavior = SkipBehavior.PRESERVE_STREAK)
        val breakHabit = preserveHabit.copy(skipBehavior = SkipBehavior.BREAK_STREAK)

        val preserved = StreakEngine.calculateStreak(preserveHabit, versions, records, start.plusDays(2))
        val broken = StreakEngine.calculateStreak(breakHabit, versions, records, start.plusDays(2))

        assertEquals(2, preserved.currentStreak)
        assertEquals(1, broken.currentStreak)
    }

    @Test
    fun `only 100 percent counts as complete and above-target progress is retained`() {
        val habit = Habit(
            id = 2,
            name = "Water",
            type = HabitType.NUMERICAL,
            targetValue = 8.0,
            unit = "cups",
            autoComplete = true,
            retainAboveTarget = true
        )
        val today = LocalDate.of(2026, 6, 10)

        val partial = ScheduleEngine.applyProgressUpdate(habit, null, today, 6.0, 8.0)
        assertEquals(HabitStatus.PARTIAL, partial.status)
        assertEquals(6.0, partial.progressValue, 0.001)

        val completedOverTarget = ScheduleEngine.applyProgressUpdate(habit, partial, today, 10.0, 8.0)
        assertEquals(HabitStatus.COMPLETED, completedOverTarget.status)
        assertEquals(10.0, completedOverTarget.progressValue, 0.001)
    }

    @Test
    fun `historical schedule changes do not rewrite past schedule resolution`() {
        val v1Date = LocalDate.of(2026, 5, 1)
        val v2Date = LocalDate.of(2026, 6, 1)
        val versions = listOf(
            HabitScheduleVersion(habitId = 1, effectiveFromDate = v1Date, scheduleType = ScheduleType.DAILY, targetValueSnapshot = 10.0),
            HabitScheduleVersion(
                habitId = 1,
                effectiveFromDate = v2Date,
                scheduleType = ScheduleType.WEEKDAYS,
                weekdaysMask = HabitScheduleVersion.maskFromWeekdays(listOf(DayOfWeek.MONDAY)),
                targetValueSnapshot = 20.0
            )
        )
        val habit = Habit(id = 1, name = "Pushups", startDate = v1Date, targetValue = 20.0)

        // May 15 (Friday) used v1 (DAILY, target 10)
        val resolvedMay = ScheduleEngine.resolveScheduleForDate(versions, LocalDate.of(2026, 5, 15))
        assertEquals(10.0, resolvedMay.targetValueSnapshot, 0.001)
        assertTrue(ScheduleEngine.isScheduledOn(habit, versions, LocalDate.of(2026, 5, 15)))

        // June 2 (Tuesday) uses v2 (Monday only, target 20)
        val resolvedJune = ScheduleEngine.resolveScheduleForDate(versions, LocalDate.of(2026, 6, 2))
        assertEquals(20.0, resolvedJune.targetValueSnapshot, 0.001)
        assertFalse(ScheduleEngine.isScheduledOn(habit, versions, LocalDate.of(2026, 6, 2)))
    }

    @Test
    fun `analytics completion rate excludes unscheduled days`() {
        val start = LocalDate.of(2026, 6, 1) // Mon
        val habit = Habit(id = 1, name = "Run", startDate = start)
        val mwf = HabitScheduleVersion(
            habitId = 1,
            effectiveFromDate = start,
            scheduleType = ScheduleType.WEEKDAYS,
            weekdaysMask = HabitScheduleVersion.maskFromWeekdays(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        )
        val records = listOf(
            HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 1), status = HabitStatus.COMPLETED, progressValue = 1.0),
            HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 3), status = HabitStatus.COMPLETED, progressValue = 1.0)
        )
        // Mon..Fri has 3 scheduled occurrences (Mon, Wed, Fri); 2 completed => 66.67%
        val analytics = AnalyticsEngine.computeHabitAnalytics(habit, listOf(mwf), records, LocalDate.of(2026, 6, 5))
        assertEquals(3, analytics.eligibleCount)
        assertEquals(2, analytics.completedCount)
        assertEquals(2f / 3f, analytics.completionRate, 0.01f)
    }

    @Test
    fun `habit day boundary shifts early morning to previous habit date`() {
        val earlyMorning = LocalDateTime.of(2026, 6, 10, 2, 30)
        val afterBoundary = LocalDateTime.of(2026, 6, 10, 4, 5)
        assertEquals(LocalDate.of(2026, 6, 9), HabitDayClock.currentHabitDate(4, 0, earlyMorning))
        assertEquals(LocalDate.of(2026, 6, 10), HabitDayClock.currentHabitDate(4, 0, afterBoundary))
    }

    @Test
    fun `backup crypto round trip succeeds and rejects wrong password`() {
        val secretJson = """{"habits":[{"name":"Meditate"}]}"""
        val encrypted = BackupCrypto.encrypt(secretJson, "StrongPass99!")
        assertTrue(BackupCrypto.isEncryptedPayload(encrypted))
        assertEquals(secretJson, BackupCrypto.decrypt(encrypted, "StrongPass99!"))

        var failed = false
        try {
            BackupCrypto.decrypt(encrypted, "WrongPassword")
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `achievements and personal challenges evaluate accurately`() {
        val catalog = AchievementEngine.builtInCatalog()
        val snapshot = AchievementSnapshot(
            totalCompletions = 25,
            bestStreak = 7,
            perfectDaysCount = 1,
            activeHabitsCount = 5,
            journalEntriesCount = 7,
            completedChallengesCount = 1,
            joinedSocialChallenge = true,
            createdBackup = true
        )
        val (_, unlocked) = AchievementEngine.evaluate(catalog, snapshot)
        val codes = unlocked.map { it.code }.toSet()
        assertTrue("comp_1" in codes)
        assertTrue("comp_25" in codes)
        assertTrue("streak_7" in codes)
        assertTrue("spec_backup" in codes)

        val start = LocalDate.of(2026, 6, 1)
        val habit = Habit(id = 1, name = "Journal", startDate = start)
        val records = (0..4).map {
            HabitRecord(habitId = 1, date = start.plusDays(it.toLong()), status = HabitStatus.COMPLETED, progressValue = 1.0)
        }
        val ch = PersonalChallenge(
            title = "5 Day Sprint",
            goalType = ChallengeGoalType.TOTAL_COMPLETIONS,
            targetValue = 5,
            startDate = start,
            endDate = start.plusDays(6)
        )
        val evaluated = ChallengeProgressEngine.evaluatePersonalChallenge(
            ch,
            listOf(habit),
            mapOf(1L to listOf(HabitScheduleVersion(habitId = 1, effectiveFromDate = start))),
            mapOf(1L to records),
            start.plusDays(4)
        )
        assertEquals(ChallengeStatus.COMPLETED, evaluated.status)
        assertEquals(5, evaluated.currentValue)
    }

    @Test
    fun `csv exporter escapes commas and quotes properly`() {
        val habit = Habit(id = 1, name = "Read, \"Deep Work\"", category = "Learning", unit = "pages")
        val rec = HabitRecord(habitId = 1, date = LocalDate.of(2026, 6, 1), status = HabitStatus.COMPLETED, progressValue = 20.0, targetValueSnapshot = 20.0, note = "Great, focused session")
        val csv = CsvExporter.buildHabitHistoryCsv(listOf(habit), listOf(rec))
        assertTrue(csv.contains("\"Read, \"\"Deep Work\"\"\""))
        assertTrue(csv.contains("\"Great, focused session\""))
    }
}
