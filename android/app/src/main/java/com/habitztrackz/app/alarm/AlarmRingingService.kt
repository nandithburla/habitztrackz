package com.habitztrackz.app.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.domain.model.HabitReminder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** What the alarm screen shows. */
data class RingingAlarm(
    val habitId: Long,
    val reminderId: Long,
    val title: String,
    val habitName: String,
    val wallpaper: String?,
    val snoozeMinutes: Int,
    val hideNamesWhenLocked: Boolean,
    val isPreview: Boolean
)

/**
 * Rings an alarm-style reminder: loops the chosen sound on the alarm volume (fading in), vibrates,
 * and shows a full-screen alarm screen over the lock screen. Runs as a foreground service so the
 * sound keeps playing until the user taps Done, Snooze or Dismiss, or it times out.
 */
@AndroidEntryPoint
class AlarmRingingService : Service() {

    @Inject lateinit var db: HabitzDatabase
    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var notificationHelper: NotificationHelper

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var ringJob: Job? = null
    private var screenWake: PowerManager.WakeLock? = null

    companion object {
        private const val TAG = "AlarmRinging"
        private const val SCREEN_ON_MS = 30_000L
        const val NOTIFICATION_ID = 77_001
        private const val ACTION_RING = "com.habitztrackz.app.alarm.RING"
        private const val ACTION_PREVIEW = "com.habitztrackz.app.alarm.PREVIEW"
        const val ACTION_DONE = "com.habitztrackz.app.alarm.DONE"
        const val ACTION_SNOOZE = "com.habitztrackz.app.alarm.SNOOZE"
        const val ACTION_DISMISS = "com.habitztrackz.app.alarm.DISMISS"
        private const val EXTRA_SOUND = "sound"
        private const val EXTRA_WALLPAPER = "wallpaper"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_VIBRATE = "vibrate"
        private const val EXTRA_HABIT_NAME = "habit_name"
        private const val EXTRA_SNOOZE = "snooze"
        private const val EXTRA_FADE = "fade"
        private const val EXTRA_VOLUME = "volume"

        private const val RING_TIMEOUT_MS = 10 * 60_000L
        private const val PREVIEW_TIMEOUT_MS = 60_000L

        private val _current = MutableStateFlow<RingingAlarm?>(null)
        /** The alarm ringing now, or null. The alarm screen closes when this becomes null. */
        val current: StateFlow<RingingAlarm?> = _current

        /** Starts ringing. Returns false if Android refused to start it (the caller then shows a normal reminder). */
        fun ring(context: Context, habitId: Long, reminderId: Long): Boolean = start(
            context,
            Intent(context, AlarmRingingService::class.java).setAction(ACTION_RING)
                .putExtra(NotificationHelper.EXTRA_HABIT_ID, habitId)
                .putExtra(NotificationHelper.EXTRA_REMINDER_ID, reminderId)
        )

        /** Plays the alarm exactly as it will ring, from the habit editor. */
        fun preview(context: Context, reminder: HabitReminder, habitName: String): Boolean = start(
            context,
            Intent(context, AlarmRingingService::class.java).setAction(ACTION_PREVIEW)
                .putExtra(EXTRA_SOUND, reminder.soundUri)
                .putExtra(EXTRA_WALLPAPER, reminder.wallpaper)
                .putExtra(EXTRA_LABEL, reminder.label)
                .putExtra(EXTRA_VIBRATE, reminder.vibrate)
                .putExtra(EXTRA_HABIT_NAME, habitName)
                .putExtra(EXTRA_SNOOZE, reminder.snoozeMinutes)
                .putExtra(EXTRA_FADE, reminder.fadeInSeconds)
                .putExtra(EXTRA_VOLUME, reminder.alarmVolume)
        )

        /** Done, Snooze or Dismiss from the alarm screen. */
        fun act(context: Context, action: String) {
            runCatching { context.startService(Intent(context, AlarmRingingService::class.java).setAction(action)) }
                .onFailure { Log.w(TAG, "Could not deliver $action", it) }
        }

        private fun start(context: Context, intent: Intent): Boolean = runCatching {
            ContextCompat.startForegroundService(context, intent)
            true
        }.getOrElse {
            Log.w(TAG, "Alarm could not start", it)
            false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING -> {
                goForeground(null)
                val habitId = intent.getLongExtra(NotificationHelper.EXTRA_HABIT_ID, -1L)
                val reminderId = intent.getLongExtra(NotificationHelper.EXTRA_REMINDER_ID, -1L)
                scope.launch { startRealAlarm(habitId, reminderId) }
            }
            ACTION_PREVIEW -> {
                val name = intent.getStringExtra(EXTRA_HABIT_NAME).orEmpty().ifBlank { "Your habit" }
                val alarm = RingingAlarm(
                    habitId = -1, reminderId = -1,
                    title = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { name },
                    habitName = name,
                    wallpaper = intent.getStringExtra(EXTRA_WALLPAPER),
                    snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE, 10),
                    hideNamesWhenLocked = false,
                    isPreview = true
                )
                goForeground(alarm)
                startRinging(
                    alarm, intent.getStringExtra(EXTRA_SOUND), intent.getBooleanExtra(EXTRA_VIBRATE, true), PREVIEW_TIMEOUT_MS,
                    fadeInSeconds = intent.getIntExtra(EXTRA_FADE, 20), volumePercent = intent.getIntExtra(EXTRA_VOLUME, 100)
                )
            }
            ACTION_DONE -> finishWith(ReminderActionReceiver.ACTION_COMPLETE)
            ACTION_SNOOZE -> finishWith(ReminderActionReceiver.ACTION_SNOOZE)
            ACTION_DISMISS -> finishWith(ReminderActionReceiver.ACTION_DISMISS)
            else -> if (_current.value == null) stopEverything()
        }
        return START_NOT_STICKY
    }

    private suspend fun startRealAlarm(habitId: Long, reminderId: Long) {
        val loaded = withContext(Dispatchers.IO) {
            val habit = db.habitDao().getHabitById(habitId)?.toDomain()
            val reminder = db.habitReminderDao().getReminderById(reminderId)?.toDomain()
            val prefs = preferencesRepository.getSnapshot()
            if (habit == null || reminder == null) null else Triple(habit, reminder, prefs)
        }
        if (loaded == null) {
            stopEverything()
            return
        }
        val (habit, reminder, prefs) = loaded
        val alarm = RingingAlarm(
            habitId = habit.id,
            reminderId = reminder.id,
            title = reminder.label.ifBlank { habit.name },
            habitName = habit.name,
            wallpaper = reminder.wallpaper,
            snoozeMinutes = reminder.snoozeMinutes,
            hideNamesWhenLocked = prefs.hideHabitNamesOnLockScreen,
            isPreview = false
        )
        goForeground(alarm)
        wakeScreen()
        showAlarmScreen()
        startRinging(alarm, reminder.soundUri, reminder.vibrate, RING_TIMEOUT_MS, reminder.fadeInSeconds, reminder.alarmVolume)
    }

    private fun goForeground(alarm: RingingAlarm?) {
        val notification = notificationHelper.buildRingingAlarmNotification(alarm)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun startRinging(
        alarm: RingingAlarm,
        sound: String?,
        vibrate: Boolean,
        timeoutMs: Long,
        fadeInSeconds: Int,
        volumePercent: Int
    ) {
        val maxVolume = (volumePercent.coerceIn(10, 100)) / 100f
        val fadeMs = fadeInSeconds.coerceIn(0, 120) * 1000L
        stopSound()
        _current.value = alarm
        notificationHelper.cancelNotification(alarm.habitId, alarm.reminderId)
        playSound(sound, if (fadeMs > 0) maxVolume * 0.15f else maxVolume)
        if (vibrate) startVibration()
        ringJob?.cancel()
        ringJob = scope.launch {
            val start = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                if (elapsed >= timeoutMs) break
                if (fadeMs > 0) {
                    val volume = maxVolume * (0.15f + 0.85f * (elapsed.toFloat() / fadeMs)).coerceAtMost(1f)
                    runCatching { player?.setVolume(volume, volume) }
                }
                delay(500)
            }
            // Nobody answered: stop ringing but keep a normal reminder so it isn't lost.
            if (!alarm.isPreview) {
                withContext(Dispatchers.IO) {
                    val habit = db.habitDao().getHabitById(alarm.habitId)?.toDomain()
                    val reminder = db.habitReminderDao().getReminderById(alarm.reminderId)?.toDomain()
                    if (habit != null && reminder != null) {
                        notificationHelper.showHabitReminder(habit, reminder.copy(isAlarmStyle = false), alarm.hideNamesWhenLocked)
                    }
                }
            }
            stopEverything()
        }
    }

    private fun playSound(sound: String?, startVolume: Float) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val candidates = listOfNotNull(AlarmSounds.resolve(this, sound), AlarmSounds.defaultAlarm())
        for (uri in candidates.distinct()) {
            val mp = MediaPlayer()
            val ok = runCatching {
                mp.setAudioAttributes(attrs)
                mp.setDataSource(this, uri)
                mp.isLooping = true
                mp.prepare()
                mp.setVolume(startVolume, startVolume)
                mp.start()
            }.isSuccess
            if (ok) {
                player = mp
                return
            }
            // A deleted or no-longer-readable custom file: fall back to the default alarm.
            mp.release()
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        } ?: return
        if (!v.hasVibrator()) return
        vibrator = v
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0), attrs) }
    }

    private fun finishWith(receiverAction: String) {
        val alarm = _current.value
        if (alarm != null && !alarm.isPreview) {
            sendBroadcast(
                Intent(this, ReminderActionReceiver::class.java).setAction(receiverAction)
                    .putExtra(NotificationHelper.EXTRA_HABIT_ID, alarm.habitId)
                    .putExtra(NotificationHelper.EXTRA_REMINDER_ID, alarm.reminderId)
                    .putExtra(NotificationHelper.EXTRA_SNOOZE_MINUTES, alarm.snoozeMinutes)
            )
        }
        stopEverything()
    }

    private fun stopSound() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    /** Turns the screen on like a clock alarm does, so the alarm is seen even if Android only shows a notification. */
    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java) ?: return
            screenWake?.takeIf { it.isHeld }?.release()
            screenWake = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "HabitzTrackz:alarm-screen"
            ).apply { acquire(SCREEN_ON_MS) }
        }.onFailure { Log.w(TAG, "could not wake the screen", it) }
    }

    /**
     * Opens the full-screen alarm directly. Android allows this when "Display over other apps" (or, on Xiaomi,
     * "Open new windows while running in the background") is on; otherwise it is ignored and the full-screen
     * notification takes over.
     */
    private fun showAlarmScreen() {
        runCatching {
            startActivity(
                Intent(this, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            )
        }.onFailure { Log.w(TAG, "alarm screen could not be opened directly", it) }
    }

    private fun releaseScreen() {
        runCatching { screenWake?.takeIf { it.isHeld }?.release() }
        screenWake = null
    }

    private fun stopEverything() {
        releaseScreen()
        ringJob?.cancel()
        ringJob = null
        stopSound()
        _current.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseScreen()
        stopSound()
        _current.value = null
        scope.cancel()
        super.onDestroy()
    }
}
