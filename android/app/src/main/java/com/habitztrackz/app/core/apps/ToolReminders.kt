package com.habitztrackz.app.core.apps

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.habitztrackz.app.MainActivity
import com.habitztrackz.app.R
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.feature.workout.WorkoutMath
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifications for the three apps. Every notification is in its app's channel group (so Android's settings list
 * them under "Habit tracker", "Surplus calculator" and "Workout tracker"), carries the app's name in its header and
 * colour, and opens that app when tapped.
 */
@Singleton
class AppNotifications @Inject constructor(@ApplicationContext private val context: Context) {

    companion object {
        const val CHANNEL_WORKOUT_REMINDERS = "workout_reminders"
        const val CHANNEL_WORKOUT_REST = "workout_rest_timer"
        const val CHANNEL_SURPLUS_REMINDERS = "surplus_reminders"

        const val ID_WORKOUT_REMINDER = 70_001
        const val ID_REST_DONE = 70_002
        const val ID_WEIGH_IN = 71_001

        fun groupId(app: AppSpace) = "group_${app.id}"
    }

    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannelGroups(AppSpace.entries.map { NotificationChannelGroup(groupId(it), it.title) })
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_WORKOUT_REMINDERS, "Workout reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminds you on your workout days."
                    group = groupId(AppSpace.WORKOUT)
                },
                NotificationChannel(CHANNEL_WORKOUT_REST, "Rest timer", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Tells you when your rest between sets is over."
                    enableVibration(true)
                    group = groupId(AppSpace.WORKOUT)
                },
                NotificationChannel(CHANNEL_SURPLUS_REMINDERS, "Weigh-in reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Reminds you to log your morning weight."
                    group = groupId(AppSpace.SURPLUS)
                }
            )
        )
    }

    /** Shared look: app name in the header, app colour, opens [link] (or the app's home). */
    fun builder(app: AppSpace, channel: String, link: String = app.deepLink): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            context,
            link.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setSubText(app.title)
            .setColor(app.accentArgb.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
    }

    fun notify(id: Int, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannels()
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    fun cancel(id: Int) = NotificationManagerCompat.from(context).cancel(id)

    fun showWorkoutReminder(dayName: String, exerciseCount: Int) = notify(
        ID_WORKOUT_REMINDER,
        builder(AppSpace.WORKOUT, CHANNEL_WORKOUT_REMINDERS)
            .setContentTitle("$dayName day today")
            .setContentText("$exerciseCount exercises planned. Tap to start your workout.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
    )

    fun showRestDone(exercise: String) = notify(
        ID_REST_DONE,
        builder(AppSpace.WORKOUT, CHANNEL_WORKOUT_REST)
            .setContentTitle("Rest is over")
            .setContentText("Time for your next set of $exercise.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 300, 150, 300))
            .setTimeoutAfter(5 * 60_000L)
    )

    fun showWeighInReminder() = notify(
        ID_WEIGH_IN,
        builder(AppSpace.SURPLUS, CHANNEL_SURPLUS_REMINDERS)
            .setContentTitle("Morning weigh-in")
            .setContentText("Log today's weight to keep your surplus on track.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
    )
}

/** The rest timer between sets. Lives as long as the app process; its end is also scheduled as an alarm. */
data class RestTimerState(val endsAtEpochMs: Long, val totalSeconds: Int, val exercise: String)

@Singleton
class RestTimer @Inject constructor(private val scheduler: ToolReminderScheduler, private val notifications: AppNotifications) {
    private val _state = MutableStateFlow<RestTimerState?>(null)
    val state: StateFlow<RestTimerState?> = _state

    fun start(seconds: Int, exercise: String) {
        val end = System.currentTimeMillis() + seconds * 1000L
        _state.value = RestTimerState(end, seconds, exercise)
        notifications.cancel(AppNotifications.ID_REST_DONE)
        scheduler.scheduleRestDone(end, exercise)
    }

    fun add(seconds: Int) {
        val s = _state.value ?: return
        val end = (s.endsAtEpochMs + seconds * 1000L).coerceAtLeast(System.currentTimeMillis() + 1000L)
        _state.value = s.copy(endsAtEpochMs = end, totalSeconds = (s.totalSeconds + seconds).coerceAtLeast(1))
        scheduler.scheduleRestDone(end, s.exercise)
    }

    fun stop() {
        _state.value = null
        scheduler.cancelRestDone()
    }

    /** Called when the countdown reaches zero on screen. */
    fun finished() {
        _state.value = null
    }
}

@Singleton
class ToolReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: ToolSettings
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun rescheduleAll() {
        scheduleWorkoutReminder()
        scheduleWeighIn()
    }

    fun scheduleWorkoutReminder() {
        val pending = pending(ToolReminderReceiver.ACTION_WORKOUT, 1)
        alarmManager.cancel(pending)
        if (settings.workoutReminderOn) setAt(nextTrigger(settings.workoutReminderMinutes), pending)
    }

    fun scheduleWeighIn() {
        val pending = pending(ToolReminderReceiver.ACTION_WEIGH_IN, 2)
        alarmManager.cancel(pending)
        if (settings.weighInOn) setAt(nextTrigger(settings.weighInMinutes), pending)
    }

    fun scheduleRestDone(atEpochMs: Long, exercise: String) {
        if (!settings.restTimerSound) return
        setAt(atEpochMs, pending(ToolReminderReceiver.ACTION_REST_DONE, 3, exercise))
    }

    fun cancelRestDone() = alarmManager.cancel(pending(ToolReminderReceiver.ACTION_REST_DONE, 3))

    private fun setAt(atEpochMs: Long, pending: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        runCatching {
            if (exact) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pending)
            else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pending)
        }
    }

    private fun pending(action: String, requestCode: Int, exercise: String? = null): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            80_000 + requestCode,
            Intent(context, ToolReminderReceiver::class.java).setAction(action).putExtra(ToolReminderReceiver.EXTRA_EXERCISE, exercise),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun nextTrigger(minutesOfDay: Int): Long {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(minutesOfDay / 60, minutesOfDay % 60)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}

@AndroidEntryPoint
class ToolReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_WORKOUT = "com.habitztrackz.app.WORKOUT_REMINDER"
        const val ACTION_WEIGH_IN = "com.habitztrackz.app.WEIGH_IN_REMINDER"
        const val ACTION_REST_DONE = "com.habitztrackz.app.REST_DONE"
        const val EXTRA_EXERCISE = "exercise"
    }

    @Inject lateinit var db: HabitzDatabase
    @Inject lateinit var notifications: AppNotifications
    @Inject lateinit var scheduler: ToolReminderScheduler
    @Inject lateinit var restTimer: RestTimer

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_WORKOUT -> {
                        val weekday = LocalDate.now().dayOfWeek.value
                        val day = db.workoutDao().getDays().firstOrNull { weekday in WorkoutMath.weekdaysOf(it.weekdays) }
                        if (day != null) notifications.showWorkoutReminder(day.name, db.workoutDao().getExercises(day.id).size)
                        scheduler.scheduleWorkoutReminder()
                    }
                    ACTION_WEIGH_IN -> {
                        val today = LocalDate.now().toString()
                        if (db.surplusDao().getAllWeights().none { it.dateIso == today }) notifications.showWeighInReminder()
                        scheduler.scheduleWeighIn()
                    }
                    ACTION_REST_DONE -> {
                        restTimer.finished()
                        notifications.showRestDone(intent.getStringExtra(EXTRA_EXERCISE).orEmpty().ifBlank { "your exercise" })
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
