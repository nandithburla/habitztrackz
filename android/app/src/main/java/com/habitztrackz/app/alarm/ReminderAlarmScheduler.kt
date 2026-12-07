package com.habitztrackz.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.HabitReminder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val habitRepository: HabitRepository,
    private val notificationHelper: NotificationHelper
) {
    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleReminder(reminder: HabitReminder, repeatIndex: Int = 0) {
        if (!reminder.isEnabled) {
            cancelReminder(reminder.habitId, reminder.id)
            return
        }
        val now = LocalDateTime.now(ZoneId.systemDefault())
        var triggerTime = now.withHour(reminder.hour.coerceIn(0, 23))
            .withMinute(reminder.minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)

        if (!triggerTime.isAfter(now)) {
            triggerTime = triggerTime.plusDays(1)
        }
        val triggerEpochMs = triggerTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        scheduleTriggerAt(reminder.habitId, reminder.id, triggerEpochMs, reminder.isAlarmStyle, repeatIndex)
    }

    fun scheduleSnoozeOrRepeat(
        habitId: Long,
        reminderId: Long,
        delayMinutes: Int,
        isAlarmStyle: Boolean,
        repeatIndex: Int
    ) {
        val triggerMs = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L
        scheduleTriggerAt(habitId, reminderId, triggerMs, isAlarmStyle, repeatIndex)
    }

    fun cancelReminder(habitId: Long, reminderId: Long) {
        val pending = buildAlarmPendingIntent(habitId, reminderId, 0)
        alarmManager.cancel(pending)
        notificationHelper.cancelNotification(habitId, reminderId)
    }

    /**
     * When a habit reaches 100% completion, cancel all remaining notifications/repeats
     * for today and reschedule each reminder cleanly for tomorrow.
     */
    suspend fun onHabitCompletedToday(habitId: Long) {
        val reminders = habitRepository.getRemindersForHabit(habitId)
        val tomorrowStart = LocalDateTime.now(ZoneId.systemDefault()).toLocalDate().plusDays(1)
        reminders.forEach { reminder ->
            cancelReminder(habitId, reminder.id)
            if (reminder.isEnabled) {
                val nextTrigger = tomorrowStart
                    .atTime(reminder.hour.coerceIn(0, 23), reminder.minute.coerceIn(0, 59))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                scheduleTriggerAt(habitId, reminder.id, nextTrigger, reminder.isAlarmStyle, 0)
            }
        }
    }

    suspend fun rescheduleAllReminders() {
        val allReminders = habitRepository.getAllReminders()
        allReminders.forEach { reminder ->
            if (reminder.isEnabled) {
                scheduleReminder(reminder, repeatIndex = 0)
            } else {
                cancelReminder(reminder.habitId, reminder.id)
            }
        }
    }

    suspend fun scheduleRemindersForHabit(habitId: Long) {
        habitRepository.getRemindersForHabit(habitId).forEach { scheduleReminder(it) }
    }

    private fun scheduleTriggerAt(
        habitId: Long,
        reminderId: Long,
        triggerEpochMs: Long,
        isAlarmStyle: Boolean,
        repeatIndex: Int
    ) {
        val pending = buildAlarmPendingIntent(habitId, reminderId, repeatIndex)
        if (canScheduleExactAlarms()) {
            if (isAlarmStyle) {
                val info = AlarmManager.AlarmClockInfo(triggerEpochMs, pending)
                alarmManager.setAlarmClock(info, pending)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerEpochMs, pending)
            }
        } else {
            // Honest fallback when exact alarm permission is denied by user
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerEpochMs, pending)
        }
    }

    private fun buildAlarmPendingIntent(habitId: Long, reminderId: Long, repeatIndex: Int): PendingIntent {
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            putExtra(NotificationHelper.EXTRA_HABIT_ID, habitId)
            putExtra(NotificationHelper.EXTRA_REMINDER_ID, reminderId)
            putExtra(NotificationHelper.EXTRA_REPEAT_INDEX, repeatIndex)
        }
        val requestCode = (habitId * 1000L + reminderId).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        fun isWithinQuietHours(hour: Int, startHour: Int, endHour: Int): Boolean {
            return if (startHour <= endHour) {
                hour in startHour until endHour
            } else {
                hour >= startHour || hour < endHour
            }
        }
    }
}
