package com.habitztrackz.app.core.apps

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The three apps inside HabitzTrackz. Each has its own tabs, its own notifications (named after it) and its own
 * deep link (habitztrackz://app/<id>).
 */
enum class AppSpace(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    /** ARGB, used for the switcher and the notification colour. */
    val accentArgb: Long
) {
    HABITS("habits", "Habit tracker", "Habits, streaks, reminders and alarms", Icons.Rounded.CheckCircle, 0xFF6366F1),
    SURPLUS("surplus", "Nutrition", "Meals, calories, protein and weight", Icons.Rounded.LocalDining, 0xFFF59E0B),
    WORKOUT("workout", "Workout tracker", "Your split, sets, reps and records", Icons.Rounded.FitnessCenter, 0xFF10B981);

    val accent: Color get() = Color(accentArgb)
    val deepLink: String get() = "habitztrackz://app/$id"

    companion object {
        fun fromId(id: String?): AppSpace? = entries.firstOrNull { it.id == id }
    }
}

/** Small settings for Nutrition and Workout tracker, plus which app was open last. */
@Singleton
class ToolSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("tool_settings", Context.MODE_PRIVATE)

    var lastApp: AppSpace
        get() = AppSpace.fromId(prefs.getString(KEY_LAST_APP, null)) ?: AppSpace.HABITS
        set(value) { prefs.edit().putString(KEY_LAST_APP, value.id).apply() }

    var workoutReminderOn: Boolean
        get() = prefs.getBoolean(KEY_WORKOUT_ON, false)
        set(value) { prefs.edit().putBoolean(KEY_WORKOUT_ON, value).apply() }

    /** Minutes after midnight. */
    var workoutReminderMinutes: Int
        get() = prefs.getInt(KEY_WORKOUT_MIN, 18 * 60)
        set(value) { prefs.edit().putInt(KEY_WORKOUT_MIN, value.coerceIn(0, 1439)).apply() }

    var weighInOn: Boolean
        get() = prefs.getBoolean(KEY_WEIGH_ON, false)
        set(value) { prefs.edit().putBoolean(KEY_WEIGH_ON, value).apply() }

    var weighInMinutes: Int
        get() = prefs.getInt(KEY_WEIGH_MIN, 7 * 60 + 30)
        set(value) { prefs.edit().putInt(KEY_WEIGH_MIN, value.coerceIn(0, 1439)).apply() }

    /** Evening reminders: short on food (8 PM) and a meal that isn't logged (10 PM). */
    var foodRemindersOn: Boolean
        get() = prefs.getBoolean(KEY_FOOD_ON, false)
        set(value) { prefs.edit().putBoolean(KEY_FOOD_ON, value).apply() }

    /** Whether the user agreed that this app's assistant sends messages to the AI service. */
    fun aiConsent(app: AppSpace): Boolean = prefs.getBoolean(KEY_AI_CONSENT + app.id, false)
    fun setAiConsent(app: AppSpace) = prefs.edit().putBoolean(KEY_AI_CONSENT + app.id, true).apply()

    var restTimerSound: Boolean
        get() = prefs.getBoolean(KEY_REST_NOTIFY, true)
        set(value) { prefs.edit().putBoolean(KEY_REST_NOTIFY, value).apply() }

    /** True once the PPLUL split was added, so deleting every day never brings it back by itself. */
    var splitSeeded: Boolean
        get() = prefs.getBoolean(KEY_SPLIT_SEEDED, false)
        set(value) { prefs.edit().putBoolean(KEY_SPLIT_SEEDED, value).apply() }

    /** Emits whenever any of these settings changes. */
    fun changes(): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private companion object {
        const val KEY_LAST_APP = "last_app"
        const val KEY_WORKOUT_ON = "workout_reminder_on"
        const val KEY_WORKOUT_MIN = "workout_reminder_minutes"
        const val KEY_WEIGH_ON = "weigh_in_on"
        const val KEY_WEIGH_MIN = "weigh_in_minutes"
        const val KEY_FOOD_ON = "food_reminders_on"
        const val KEY_AI_CONSENT = "ai_consent_"
        const val KEY_REST_NOTIFY = "rest_timer_notify"
        const val KEY_SPLIT_SEEDED = "split_seeded"
    }
}
