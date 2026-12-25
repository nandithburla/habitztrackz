package com.habitztrackz.app.data.coach

import android.content.Context
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.components.HabitVisualCatalog
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.feature.assistant.AssistantActionExecutor
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Links the plan's habits to the Habit tracker: creates them on import and ticks them when the food, weight and
 * workout logs show they are done. It only ever ticks; it never unticks, skips or changes anything else.
 */
@Singleton
class HabitSync @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val db: HabitzDatabase,
    private val habitRepository: HabitRepository,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val preferencesRepository: UserPreferencesRepository
) {
    /** Finds or creates each planned habit and returns the plan's habits with their ids. */
    suspend fun link(planned: List<PlanHabit>): List<PlanHabit> {
        val prefs = preferencesRepository.getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val existing = habitRepository.observeActiveHabits().first().toMutableList()
        return planned.map { p ->
            val found = find(p, existing)
            if (found != null) return@map p.copy(habitId = found.id)
            val type = runCatching { HabitType.valueOf(p.type) }.getOrDefault(HabitType.YES_NO)
            val target = p.target.takeIf { it > 0 } ?: 1.0
            val habit = Habit(
                name = p.name.trim().take(80),
                description = p.description.take(200),
                type = type,
                iconName = AssistantActionExecutor.iconFor(p.name),
                colorHex = HabitVisualCatalog.colors[existing.size % HabitVisualCatalog.colors.size],
                targetValue = target,
                unit = p.unit.take(20),
                startDate = today
            )
            val reminders = p.reminderMinutes?.takeIf { it in 0..1439 }?.let {
                listOf(HabitReminder(habitId = 0, hour = it / 60, minute = it % 60, snoozeMinutes = prefs.defaultSnoozeMinutes))
            }.orEmpty()
            val id = habitRepository.saveHabitWithScheduleAndReminders(habit, schedule(p, today, target), reminders, today)
            if (reminders.isNotEmpty()) reminderScheduler.scheduleRemindersForHabit(id)
            existing += habit.copy(id = id)
            p.copy(habitId = id)
        }.also { WidgetRefreshHelper.refreshAll(appContext) }
    }

    private fun find(p: PlanHabit, habits: List<Habit>): Habit? =
        habits.firstOrNull { it.id == p.habitId } ?: habits.firstOrNull { it.name.trim().equals(p.name.trim(), ignoreCase = true) }

    private fun schedule(p: PlanHabit, today: LocalDate, target: Double): HabitScheduleVersion {
        val weekdays = p.weekdays.filter { it in 1..7 }.map { DayOfWeek.of(it) }
        val base = HabitScheduleVersion(habitId = 0, effectiveFromDate = today, targetValueSnapshot = target)
        return when {
            p.schedule == "WEEKDAYS" && weekdays.isNotEmpty() ->
                base.copy(scheduleType = ScheduleType.WEEKDAYS, weekdaysMask = HabitScheduleVersion.maskFromWeekdays(weekdays))
            p.schedule == "WEEKLY" -> base.copy(scheduleType = ScheduleType.WEEKLY_FREQUENCY, weeklyTargetCount = p.timesPerWeek.coerceIn(1, 7))
            p.schedule == "MONTHLY" -> base.copy(
                scheduleType = ScheduleType.SPECIFIC_DATES,
                specificDates = (0L..24L).map { YearMonth.from(today).plusMonths(it) }
                    .map { it.atDay(p.monthDay.coerceIn(1, it.lengthOfMonth())) }.filter { !it.isBefore(today) }.toSet()
            )
            else -> base
        }
    }

    /** Ticks the linked habits whose rule is met on [date]; [alsoDone] adds keys known from the entry itself. */
    suspend fun sync(plan: CoachPlan?, date: LocalDate, alsoDone: Set<String> = emptySet()) {
        if (plan == null || plan.habits.isEmpty()) return
        val done = alsoDone + metOn(plan, date)
        if (done.isEmpty()) return
        val habits = habitRepository.observeActiveHabits().first()
        val prefs = preferencesRepository.getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        var changed = false
        plan.habits.filter { it.key in done }.forEach { p ->
            val habit = find(p, habits) ?: return@forEach
            val record = db.habitRecordDao().getRecord(habit.id, date.toString())
            if (record?.status == HabitStatus.COMPLETED.name || ScheduleEngine.isPausedOn(habit, date)) return@forEach
            if (!ScheduleEngine.isScheduledOn(habit, habitRepository.getScheduleVersionsForHabit(habit.id), date)) return@forEach
            val result = habitRepository.completeHabitOn(habit.id, date)
            if (date == today && result?.status == HabitStatus.COMPLETED) reminderScheduler.onHabitCompletedToday(habit.id)
            changed = true
        }
        if (changed) {
            habitRepository.evaluateChallengesAndAchievements(today)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    private suspend fun metOn(plan: CoachPlan, date: LocalDate): Set<String> {
        val iso = date.toString()
        val food = db.surplusDao().getFood(iso)
        val total = food.totals()
        val met = mutableSetOf<String>()
        plan.nutrition?.let { n ->
            if (total.calories >= n.calories) met += HabitKeys.CALORIES
            if (total.proteinG >= n.proteinG) met += HabitKeys.PROTEIN
            // Two halves count as the whole shake.
            val shake = food.filter { it.meal == MealType.SHAKE.name }.sumOf { it.calories }
            if (n.shake != null && shake > 0 && shake >= n.shake.calories * 0.9) met += HabitKeys.SHAKE
        }
        if (MealType.MAIN.all { m -> food.any { it.meal == m.name } }) met += HabitKeys.MEALS
        if (db.surplusDao().getAllWeights().any { it.dateIso == iso }) met += HabitKeys.WEIGH_IN
        if (db.workoutDao().getAllSessions().any { it.dateIso == iso && it.finishedAtEpochMs != null }) met += HabitKeys.GYM
        return met
    }
}
