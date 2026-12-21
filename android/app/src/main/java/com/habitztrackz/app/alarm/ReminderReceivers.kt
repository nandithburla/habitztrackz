package com.habitztrackz.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

@AndroidEntryPoint
class ReminderBroadcastReceiver : BroadcastReceiver() {

    @Inject lateinit var db: HabitzDatabase
    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var scheduler: ReminderAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getLongExtra(NotificationHelper.EXTRA_HABIT_ID, -1L)
        val reminderId = intent.getLongExtra(NotificationHelper.EXTRA_REMINDER_ID, -1L)
        val repeatIndex = intent.getIntExtra(NotificationHelper.EXTRA_REPEAT_INDEX, 0)
        if (habitId <= 0L || reminderId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val habit = db.habitDao().getHabitById(habitId)?.toDomain() ?: return@launch
                val reminder = db.habitReminderDao().getReminderById(reminderId)?.toDomain() ?: return@launch
                if (habit.isArchived || habit.isPaused || !reminder.isEnabled) return@launch

                val prefs = preferencesRepository.getSnapshot()
                val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
                val versions = db.habitScheduleDao().getVersionsForHabit(habitId).map { it.toDomain() }
                val record = db.habitRecordDao().getRecord(habitId, today.toString())?.toDomain()
                val status = ScheduleEngine.evaluateStatus(habit, versions, record, today, today)

                // Only fire if scheduled today and not already completed or skipped
                val scheduledToday = ScheduleEngine.isScheduledOn(habit, versions, today)
                val nowHour = LocalTime.now().hour
                val blockedByQuiet = prefs.quietHoursEnabled &&
                    !reminder.overrideQuietHours &&
                    ReminderAlarmScheduler.isWithinQuietHours(nowHour, prefs.quietHoursStartHour, prefs.quietHoursEndHour)

                if (scheduledToday && status != HabitStatus.COMPLETED && status != HabitStatus.SKIPPED && !blockedByQuiet) {
                    // Alarm-style reminders ring with the full-screen alarm; if Android refuses, show the notification.
                    val rang = reminder.isAlarmStyle && AlarmRingingService.ring(context, habitId, reminderId)
                    if (!rang) notificationHelper.showHabitReminder(habit, reminder, prefs.hideHabitNamesOnLockScreen)
                    if (repeatIndex + 1 < reminder.repeatCount) {
                        scheduler.scheduleSnoozeOrRepeat(
                            habitId = habitId,
                            reminderId = reminderId,
                            delayMinutes = reminder.repeatIntervalMinutes,
                            isAlarmStyle = reminder.isAlarmStyle,
                            repeatIndex = repeatIndex + 1
                        )
                    } else {
                        scheduler.scheduleReminder(reminder, repeatIndex = 0)
                    }
                } else {
                    scheduler.scheduleReminder(reminder, repeatIndex = 0)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@AndroidEntryPoint
class ReminderActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_COMPLETE = "com.habitztrackz.app.ACTION_COMPLETE"
        const val ACTION_ADD_PROGRESS = "com.habitztrackz.app.ACTION_ADD_PROGRESS"
        const val ACTION_SNOOZE = "com.habitztrackz.app.ACTION_SNOOZE"
        const val ACTION_DISMISS = "com.habitztrackz.app.ACTION_DISMISS"
    }

    @Inject lateinit var habitRepository: HabitRepository
    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var scheduler: ReminderAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getLongExtra(NotificationHelper.EXTRA_HABIT_ID, -1L)
        val reminderId = intent.getLongExtra(NotificationHelper.EXTRA_REMINDER_ID, -1L)
        val snoozeMins = intent.getIntExtra(NotificationHelper.EXTRA_SNOOZE_MINUTES, 10)
        if (habitId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = preferencesRepository.getSnapshot()
                val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)

                when (intent.action) {
                    ACTION_COMPLETE -> {
                        val habit = habitRepository.getHabitById(habitId) ?: return@launch
                        habitRepository.updateHabitProgress(habitId, today, habit.targetValue, explicitComplete = true)
                        scheduler.onHabitCompletedToday(habitId)
                        val unlocked = habitRepository.evaluateChallengesAndAchievements(today)
                        unlocked.forEach { notificationHelper.showAchievementUnlocked(it) }
                        WidgetRefreshHelper.refreshAll(context)
                    }
                    ACTION_ADD_PROGRESS -> {
                        val updated = habitRepository.incrementHabitProgress(habitId, today, 1.0)
                        notificationHelper.cancelNotification(habitId, reminderId)
                        if (updated?.status == HabitStatus.COMPLETED) {
                            scheduler.onHabitCompletedToday(habitId)
                            val unlocked = habitRepository.evaluateChallengesAndAchievements(today)
                            unlocked.forEach { notificationHelper.showAchievementUnlocked(it) }
                        }
                        WidgetRefreshHelper.refreshAll(context)
                    }
                    ACTION_SNOOZE -> {
                        notificationHelper.cancelNotification(habitId, reminderId)
                        scheduler.scheduleSnoozeOrRepeat(
                            habitId = habitId,
                            reminderId = reminderId,
                            delayMinutes = snoozeMins,
                            isAlarmStyle = false,
                            repeatIndex = 0
                        )
                    }
                    ACTION_DISMISS -> {
                        // Dismissing stops the current repeat sequence while leaving habit pending
                        scheduler.cancelReminder(habitId, reminderId)
                        val reminder = habitRepository.getRemindersForHabit(habitId).firstOrNull { it.id == reminderId }
                        if (reminder != null && reminder.isEnabled) {
                            scheduler.scheduleReminder(reminder, repeatIndex = 0)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: ReminderAlarmScheduler
    @Inject lateinit var toolScheduler: com.habitztrackz.app.core.apps.ToolReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { toolScheduler.rescheduleAll() }
                scheduler.rescheduleAllReminders()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
