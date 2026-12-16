package com.habitztrackz.app.feature.assistant

import android.content.Context
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.components.HabitVisualCatalog
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.remote.AssistantActionDto
import com.habitztrackz.app.data.remote.AssistantReminderDto
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import javax.inject.Inject
import javax.inject.Singleton

/** What happened on the device after the assistant asked for an action. */
sealed class ActionOutcome {
    data class HabitCreated(val habitId: Long, val name: String, val reminders: List<HabitReminder>) : ActionOutcome()
    data class RemindersAdded(val habitId: Long, val name: String, val reminders: List<HabitReminder>) : ActionOutcome()
    /** [resumed]: the habit was paused, so it was resumed first (asking to finish it means you want it back). */
    data class Completed(val habitId: Long, val name: String, val resumed: Boolean = false) : ActionOutcome()
    data class Failed(val message: String) : ActionOutcome()
}

/**
 * Performs assistant actions with the same repository calls the editor and dashboard use, so a habit made by
 * voice is identical to one made by hand (reminders scheduled, widgets and achievements updated).
 */
@Singleton
class AssistantActionExecutor @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val habitRepository: HabitRepository,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val preferencesRepository: UserPreferencesRepository
) {
    suspend fun execute(action: AssistantActionDto, habits: List<Habit>): ActionOutcome = when (action.type) {
        "create_habit" -> createHabit(action, habits)
        "add_reminder" -> addReminders(action, habits)
        "complete_habit" -> complete(action, habits)
        else -> ActionOutcome.Failed("Sorry, I can't do that yet.")
    }

    private suspend fun createHabit(action: AssistantActionDto, habits: List<Habit>): ActionOutcome {
        val name = action.name?.trim()?.take(80).orEmpty()
        if (name.isBlank()) return ActionOutcome.Failed("I need a name for the habit.")
        if (habits.any { it.name.equals(name, ignoreCase = true) }) {
            return ActionOutcome.Failed("You already have a habit called \"$name\".")
        }
        val prefs = preferencesRepository.getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)

        val type = runCatching { HabitType.valueOf(action.habitType) }.getOrDefault(HabitType.YES_NO)
        val measurable = type == HabitType.NUMERICAL || type == HabitType.DURATION || type == HabitType.LIMIT
        val target = if (measurable) action.target?.takeIf { it > 0 } ?: 1.0 else 1.0
        val unit = when (type) {
            HabitType.DURATION -> "min"
            HabitType.NUMERICAL, HabitType.LIMIT -> action.unit?.trim()?.take(20).orEmpty()
            else -> ""
        }
        val weekdays = action.weekdays.filter { it in 1..7 }.map { DayOfWeek.of(it) }.toSet()
        val scheduleType = if (action.schedule == "WEEKDAYS" && weekdays.isNotEmpty()) ScheduleType.WEEKDAYS else ScheduleType.DAILY

        val habit = Habit(
            name = name,
            description = action.description.trim().take(200),
            type = type,
            iconName = iconFor(name),
            colorHex = HabitVisualCatalog.colors[habits.size % HabitVisualCatalog.colors.size],
            targetValue = target,
            unit = unit,
            startDate = today
        )
        val version = HabitScheduleVersion(
            habitId = 0,
            effectiveFromDate = today,
            scheduleType = scheduleType,
            weekdaysMask = if (scheduleType == ScheduleType.WEEKDAYS) HabitScheduleVersion.maskFromWeekdays(weekdays) else 0b1111111,
            targetValueSnapshot = target
        )
        val reminders = toReminders(action.reminders, prefs.defaultSnoozeMinutes)
        val habitId = habitRepository.saveHabitWithScheduleAndReminders(habit, version, reminders, today)
        reminderScheduler.scheduleRemindersForHabit(habitId)
        habitRepository.evaluateChallengesAndAchievements(today)
        WidgetRefreshHelper.refreshAll(appContext)
        return ActionOutcome.HabitCreated(habitId, name, reminders)
    }

    private suspend fun addReminders(action: AssistantActionDto, habits: List<Habit>): ActionOutcome {
        val habit = habits.firstOrNull { it.id == action.habitId } ?: return ActionOutcome.Failed("I couldn't find that habit.")
        val snooze = preferencesRepository.getSnapshot().defaultSnoozeMinutes
        val added = habitRepository.addReminders(habit.id, toReminders(action.reminders, snooze))
        if (added.isEmpty()) return ActionOutcome.Failed("\"${habit.name}\" already has a reminder at that time.")
        reminderScheduler.scheduleRemindersForHabit(habit.id)
        return ActionOutcome.RemindersAdded(habit.id, habit.name, added)
    }

    private suspend fun complete(action: AssistantActionDto, habits: List<Habit>): ActionOutcome {
        val habit = habits.firstOrNull { it.id == action.habitId } ?: return ActionOutcome.Failed("I couldn't find that habit.")
        val prefs = preferencesRepository.getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        if (habit.isPaused) habitRepository.setHabitPaused(habit.id, false, today)
        val record = habitRepository.completeHabitOn(habit.id, today)
        if (record?.status == HabitStatus.COMPLETED) reminderScheduler.onHabitCompletedToday(habit.id)
        habitRepository.evaluateChallengesAndAchievements(today)
        WidgetRefreshHelper.refreshAll(appContext)
        return ActionOutcome.Completed(habit.id, habit.name, resumed = habit.isPaused)
    }

    private fun toReminders(specs: List<AssistantReminderDto>, snoozeMinutes: Int): List<HabitReminder> =
        specs.take(5)
            .filter { it.hour in 0..23 && it.minute in 0..59 }
            .distinctBy { it.hour to it.minute }
            .map {
                HabitReminder(
                    habitId = 0,
                    hour = it.hour,
                    minute = it.minute,
                    isAlarmStyle = it.alarm,
                    snoozeMinutes = snoozeMinutes
                )
            }

    companion object {
        private val ICON_KEYWORDS = listOf(
            "water" to listOf("water", "drink", "hydrat"),
            "fitness" to listOf("gym", "workout", "exercise", "push", "lift", "protein", "fitness"),
            "run" to listOf("run", "walk", "jog", "step", "cycle", "bike"),
            "meditate" to listOf("meditat", "breath", "yoga", "mindful"),
            "book" to listOf("read", "book", "study"),
            "sleep" to listOf("sleep", "bed", "nap"),
            "food" to listOf("eat", "meal", "fruit", "vegetable", "diet", "breakfast", "lunch", "dinner"),
            "coffee" to listOf("coffee", "tea", "caffeine"),
            "code" to listOf("code", "coding", "program"),
            "savings" to listOf("save", "saving", "money", "budget", "spend"),
            "music" to listOf("music", "guitar", "piano", "sing"),
            "art" to listOf("draw", "paint", "sketch", "write", "journal"),
            "meds" to listOf("medicine", "meds", "pill", "vitamin", "tablet"),
            "block" to listOf("quit", "stop", "avoid", "smok", "sugar", "alcohol")
        )

        /** Picks an icon from the habit name; matches word starts, so "Repeat" never looks like "eat". */
        fun iconFor(name: String): String {
            val words = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
            return ICON_KEYWORDS.firstOrNull { (_, keys) -> keys.any { key -> words.any { it.startsWith(key) } } }?.first
                ?: "check_circle"
        }
    }
}
