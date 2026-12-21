package com.habitztrackz.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.habitztrackz.app.MainActivity
import com.habitztrackz.app.R
import com.habitztrackz.app.core.apps.AppNotifications
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.domain.model.Achievement
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitReminder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val CHANNEL_REMINDERS = "habitz_reminders"
        const val CHANNEL_ALARMS = "habitz_alarms"
        const val CHANNEL_ACHIEVEMENTS = "habitz_achievements"
        /** Silent channel for the ringing alarm: the alarm service plays the chosen sound itself. */
        const val CHANNEL_ALARM_RINGING = "habitz_alarm_ringing"

        const val EXTRA_HABIT_ID = "extra_habit_id"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
        const val EXTRA_REPEAT_INDEX = "extra_repeat_index"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }

    fun ensureChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.notification_channel_reminders_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_reminders_desc)
            enableVibration(true)
        }

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARMS,
            context.getString(R.string.notification_channel_alarms_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_alarms_desc)
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmAttrs)
        }

        val achievementsChannel = NotificationChannel(
            CHANNEL_ACHIEVEMENTS,
            context.getString(R.string.notification_channel_achievements_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_achievements_desc)
        }

        val ringingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING,
            "Ringing alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Shows the alarm screen while an alarm is ringing."
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        // Group these under "Habit tracker" in Android's notification settings, apart from the other two apps.
        val habitsGroup = AppNotifications.groupId(AppSpace.HABITS)
        manager.createNotificationChannelGroup(android.app.NotificationChannelGroup(habitsGroup, AppSpace.HABITS.title))
        listOf(reminderChannel, alarmChannel, achievementsChannel, ringingChannel).forEach { it.group = habitsGroup }
        manager.createNotificationChannels(listOf(reminderChannel, alarmChannel, achievementsChannel, ringingChannel))
    }

    /**
     * The ongoing notification of a ringing alarm. Its full-screen intent opens the alarm screen
     * (over the lock screen when the phone is locked; as a pop-up when the phone is in use).
     */
    fun buildRingingAlarmNotification(alarm: RingingAlarm?): Notification {
        ensureChannels()
        val screen = PendingIntent.getActivity(
            context,
            AlarmRingingService.NOTIFICATION_ID,
            Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun serviceAction(action: String, code: Int) = PendingIntent.getService(
            context,
            AlarmRingingService.NOTIFICATION_ID + code,
            Intent(context, AlarmRingingService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = alarm?.title ?: context.getString(R.string.app_name)
        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(AppSpace.HABITS.title)
            .setColor(AppSpace.HABITS.accentArgb.toInt())
            .setContentTitle(title)
            .setContentText(if (alarm?.isPreview == true) "Test alarm" else "Alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .setVisibility(
                if (alarm?.hideNamesWhenLocked == true) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_ALARM_RINGING)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setSubText(AppSpace.HABITS.title)
            .setSubText(AppSpace.HABITS.title)
            .setColor(AppSpace.HABITS.accentArgb.toInt())
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText("Alarm")
                    .build()
            )
        if (alarm != null) {
            builder.addAction(0, context.getString(R.string.action_complete), serviceAction(AlarmRingingService.ACTION_DONE, 1))
                .addAction(0, "${context.getString(R.string.action_snooze)} ${alarm.snoozeMinutes}m", serviceAction(AlarmRingingService.ACTION_SNOOZE, 2))
                .addAction(0, "Dismiss", serviceAction(AlarmRingingService.ACTION_DISMISS, 3))
        }
        return builder.build()
    }

    fun showHabitReminder(
        habit: Habit,
        reminder: HabitReminder,
        hidePrivateNamesOnLockScreen: Boolean
    ) {
        ensureChannels()
        val notificationId = (habit.id * 1000L + reminder.id).toInt()
        val channelId = if (reminder.isAlarmStyle) CHANNEL_ALARMS else CHANNEL_REMINDERS

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("habitztrackz://habit/${habit.id}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(AppSpace.HABITS.title)
            .setColor(AppSpace.HABITS.accentArgb.toInt())
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notification_private_placeholder))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val completePending = actionPendingIntent(
            ReminderActionReceiver.ACTION_COMPLETE,
            notificationId,
            habit.id,
            reminder.id,
            reminder.snoozeMinutes,
            1
        )
        val addProgressPending = actionPendingIntent(
            ReminderActionReceiver.ACTION_ADD_PROGRESS,
            notificationId,
            habit.id,
            reminder.id,
            reminder.snoozeMinutes,
            2
        )
        val snoozePending = actionPendingIntent(
            ReminderActionReceiver.ACTION_SNOOZE,
            notificationId,
            habit.id,
            reminder.id,
            reminder.snoozeMinutes,
            3
        )
        val dismissPending = actionPendingIntent(
            ReminderActionReceiver.ACTION_DISMISS,
            notificationId,
            habit.id,
            reminder.id,
            reminder.snoozeMinutes,
            4
        )

        val subtitle = buildString {
            if (habit.description.isNotBlank()) append(habit.description)
            else append("${habit.category} · ${habit.type.shortLabel}")
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(AppSpace.HABITS.title)
            .setColor(AppSpace.HABITS.accentArgb.toInt())
            .setContentTitle(habit.name)
            .setContentText(subtitle)
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(if (reminder.isAlarmStyle) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (reminder.isAlarmStyle) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(
                if (hidePrivateNamesOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setPublicVersion(publicVersion)
            .setDeleteIntent(dismissPending)
            .addAction(0, context.getString(R.string.action_complete), completePending)
            .addAction(0, context.getString(R.string.action_add_progress), addProgressPending)
            .addAction(0, "${context.getString(R.string.action_snooze)} ${reminder.snoozeMinutes}m", snoozePending)

        if (reminder.vibrate) {
            builder.setVibrate(longArrayOf(0, 220, 140, 220))
        }
        if (!reminder.soundUri.isNullOrBlank()) {
            runCatching { builder.setSound(Uri.parse(reminder.soundUri)) }
        }

        // Android 13+: posting requires the runtime POST_NOTIFICATIONS permission. Skip quietly if it was denied
        // (Settings shows "Action needed"); runCatching still guards against it being revoked mid-call.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    fun cancelNotification(habitId: Long, reminderId: Long) {
        val notificationId = (habitId * 1000L + reminderId).toInt()
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    fun showAchievementUnlocked(achievement: Achievement) {
        ensureChannels()
        val notificationId = 50_000 + achievement.code.hashCode()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ACHIEVEMENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(AppSpace.HABITS.title)
            .setColor(AppSpace.HABITS.accentArgb.toInt())
            .setContentTitle("Achievement Unlocked: ${achievement.title}")
            .setContentText(achievement.description)
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            true
        }
    }

    private fun actionPendingIntent(
        action: String,
        notificationId: Int,
        habitId: Long,
        reminderId: Long,
        snoozeMinutes: Int,
        salt: Int
    ): PendingIntent {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_HABIT_ID, habitId)
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId * 10 + salt,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
