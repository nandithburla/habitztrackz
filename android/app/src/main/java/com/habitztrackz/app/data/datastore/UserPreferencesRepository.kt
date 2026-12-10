package com.habitztrackz.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.habitztrackz.app.domain.model.DashboardStyle
import com.habitztrackz.app.domain.model.DashboardTemplate
import com.habitztrackz.app.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "habitztrackz_prefs"
)

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dashboardStyle: DashboardStyle = DashboardStyle.DETAILED,
    val dashboardTemplate: DashboardTemplate = DashboardTemplate.FOCUS_GRID,
    val showRemindersOnDashboard: Boolean = true,
    val showStatsOnDashboard: Boolean = true,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    val use24HourFormat: Boolean = false,
    val dateFormatPattern: String = "MMM d, yyyy",
    val unitSystem: String = "METRIC",
    val dayStartHour: Int = 0,
    val dayStartMinute: Int = 0,
    val biometricLockEnabled: Boolean = false,
    val lockGracePeriodSeconds: Int = 30,
    val hideHabitNamesOnLockScreen: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val defaultSnoozeMinutes: Int = 10,
    val dailyAutoBackupEnabled: Boolean = true,
    val externalBackupTreeUri: String? = null,
    /** Password for external-folder auto-backups, encrypted with an Android Keystore key (never plaintext). */
    val externalBackupPasswordEnc: String? = null,
    val hasCreatedManualBackup: Boolean = false,
    val checkUpdatesOnStartup: Boolean = true,
    val socialServerBaseUrl: String = "",
    /** The user agreed that assistant messages are sent to the HabitzTrackz server and an AI provider. */
    val assistantConsentGiven: Boolean = false,
    val assistantSpeakReplies: Boolean = true,
    /** Blocks screenshots, screen recording and the Recents preview. Off by default. */
    val blockScreenshots: Boolean = false,
    /** Text-to-speech voice for assistant replies; empty picks the best available voice. */
    val assistantVoiceName: String = ""
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DASHBOARD_STYLE = stringPreferencesKey("dashboard_style")
        val DASHBOARD_TEMPLATE = stringPreferencesKey("dashboard_template")
        val SHOW_REMINDERS = booleanPreferencesKey("show_reminders_dashboard")
        val SHOW_STATS = booleanPreferencesKey("show_stats_dashboard")
        val FIRST_DAY_OF_WEEK = intPreferencesKey("first_day_of_week")
        val USE_24_HOUR = booleanPreferencesKey("use_24_hour")
        val DATE_FORMAT = stringPreferencesKey("date_format_pattern")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val DAY_START_HOUR = intPreferencesKey("day_start_hour")
        val DAY_START_MINUTE = intPreferencesKey("day_start_minute")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val LOCK_GRACE_SECONDS = intPreferencesKey("lock_grace_period_seconds")
        val HIDE_LOCKSCREEN_NAMES = booleanPreferencesKey("hide_lockscreen_names")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START = intPreferencesKey("quiet_hours_start_hour")
        val QUIET_HOURS_END = intPreferencesKey("quiet_hours_end_hour")
        val DEFAULT_SNOOZE = intPreferencesKey("default_snooze_minutes")
        val AUTO_BACKUP = booleanPreferencesKey("daily_auto_backup_enabled")
        val EXTERNAL_BACKUP_URI = stringPreferencesKey("external_backup_tree_uri")
        val EXTERNAL_BACKUP_PASSWORD = stringPreferencesKey("external_backup_password_enc")
        val HAS_MANUAL_BACKUP = booleanPreferencesKey("has_created_manual_backup")
        val CHECK_UPDATES = booleanPreferencesKey("check_updates_on_startup")
        val SOCIAL_BASE_URL = stringPreferencesKey("social_server_base_url")
        val ASSISTANT_CONSENT = booleanPreferencesKey("assistant_consent_given")
        val ASSISTANT_SPEAK = booleanPreferencesKey("assistant_speak_replies")
        val BLOCK_SCREENSHOTS = booleanPreferencesKey("block_screenshots")
        val ASSISTANT_VOICE = stringPreferencesKey("assistant_voice_name")
    }

    val preferencesFlow: Flow<UserPreferences> = context.userPreferencesDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "") }.getOrDefault(ThemeMode.SYSTEM),
            dashboardStyle = runCatching { DashboardStyle.valueOf(prefs[Keys.DASHBOARD_STYLE] ?: "") }.getOrDefault(DashboardStyle.DETAILED),
            dashboardTemplate = runCatching { DashboardTemplate.valueOf(prefs[Keys.DASHBOARD_TEMPLATE] ?: "") }.getOrDefault(DashboardTemplate.FOCUS_GRID),
            showRemindersOnDashboard = prefs[Keys.SHOW_REMINDERS] ?: true,
            showStatsOnDashboard = prefs[Keys.SHOW_STATS] ?: true,
            firstDayOfWeek = DayOfWeek.of((prefs[Keys.FIRST_DAY_OF_WEEK] ?: 1).coerceIn(1, 7)),
            use24HourFormat = prefs[Keys.USE_24_HOUR] ?: false,
            dateFormatPattern = prefs[Keys.DATE_FORMAT] ?: "MMM d, yyyy",
            unitSystem = prefs[Keys.UNIT_SYSTEM] ?: "METRIC",
            dayStartHour = (prefs[Keys.DAY_START_HOUR] ?: 0).coerceIn(0, 23),
            dayStartMinute = (prefs[Keys.DAY_START_MINUTE] ?: 0).coerceIn(0, 59),
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            lockGracePeriodSeconds = (prefs[Keys.LOCK_GRACE_SECONDS] ?: 30).coerceIn(0, 3600),
            hideHabitNamesOnLockScreen = prefs[Keys.HIDE_LOCKSCREEN_NAMES] ?: true,
            quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: false,
            quietHoursStartHour = (prefs[Keys.QUIET_HOURS_START] ?: 22).coerceIn(0, 23),
            quietHoursEndHour = (prefs[Keys.QUIET_HOURS_END] ?: 7).coerceIn(0, 23),
            defaultSnoozeMinutes = prefs[Keys.DEFAULT_SNOOZE] ?: 10,
            dailyAutoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: true,
            externalBackupTreeUri = prefs[Keys.EXTERNAL_BACKUP_URI],
            externalBackupPasswordEnc = prefs[Keys.EXTERNAL_BACKUP_PASSWORD],
            hasCreatedManualBackup = prefs[Keys.HAS_MANUAL_BACKUP] ?: false,
            checkUpdatesOnStartup = prefs[Keys.CHECK_UPDATES] ?: true,
            socialServerBaseUrl = prefs[Keys.SOCIAL_BASE_URL] ?: "",
            assistantConsentGiven = prefs[Keys.ASSISTANT_CONSENT] ?: false,
            assistantSpeakReplies = prefs[Keys.ASSISTANT_SPEAK] ?: true,
            blockScreenshots = prefs[Keys.BLOCK_SCREENSHOTS] ?: false,
            assistantVoiceName = prefs[Keys.ASSISTANT_VOICE] ?: ""
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun updateTheme(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun updateDashboardStyle(style: DashboardStyle) = edit { it[Keys.DASHBOARD_STYLE] = style.name }
    suspend fun updateDashboardTemplate(template: DashboardTemplate) = edit { it[Keys.DASHBOARD_TEMPLATE] = template.name }
    suspend fun updateDashboardSections(showReminders: Boolean, showStats: Boolean) = edit {
        it[Keys.SHOW_REMINDERS] = showReminders
        it[Keys.SHOW_STATS] = showStats
    }
    suspend fun updateFirstDayOfWeek(day: DayOfWeek) = edit { it[Keys.FIRST_DAY_OF_WEEK] = day.value }
    suspend fun updateUse24Hour(use24: Boolean) = edit { it[Keys.USE_24_HOUR] = use24 }
    suspend fun updateDateFormat(pattern: String) = edit { it[Keys.DATE_FORMAT] = pattern }
    suspend fun updateUnitSystem(system: String) = edit { it[Keys.UNIT_SYSTEM] = system }
    suspend fun updateDayStartBoundary(hour: Int, minute: Int) = edit {
        it[Keys.DAY_START_HOUR] = hour.coerceIn(0, 23)
        it[Keys.DAY_START_MINUTE] = minute.coerceIn(0, 59)
    }
    suspend fun updateBiometricLock(enabled: Boolean) = edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    suspend fun updateLockGracePeriod(seconds: Int) = edit { it[Keys.LOCK_GRACE_SECONDS] = seconds.coerceIn(0, 3600) }
    suspend fun updateHideLockScreenNames(hide: Boolean) = edit { it[Keys.HIDE_LOCKSCREEN_NAMES] = hide }
    suspend fun updateQuietHours(enabled: Boolean, startHour: Int, endHour: Int) = edit {
        it[Keys.QUIET_HOURS_ENABLED] = enabled
        it[Keys.QUIET_HOURS_START] = startHour.coerceIn(0, 23)
        it[Keys.QUIET_HOURS_END] = endHour.coerceIn(0, 23)
    }
    suspend fun updateDefaultSnooze(minutes: Int) = edit { it[Keys.DEFAULT_SNOOZE] = minutes }
    suspend fun updateDailyAutoBackup(enabled: Boolean) = edit { it[Keys.AUTO_BACKUP] = enabled }
    suspend fun updateExternalBackupUri(uri: String?) = edit {
        if (uri == null) it.remove(Keys.EXTERNAL_BACKUP_URI) else it[Keys.EXTERNAL_BACKUP_URI] = uri
    }
    suspend fun updateExternalBackupPassword(encrypted: String?) = edit {
        if (encrypted == null) it.remove(Keys.EXTERNAL_BACKUP_PASSWORD) else it[Keys.EXTERNAL_BACKUP_PASSWORD] = encrypted
    }
    suspend fun markManualBackupCreated() = edit { it[Keys.HAS_MANUAL_BACKUP] = true }
    suspend fun updateCheckUpdatesOnStartup(enabled: Boolean) = edit { it[Keys.CHECK_UPDATES] = enabled }
    suspend fun updateSocialServerUrl(url: String) = edit { it[Keys.SOCIAL_BASE_URL] = url.trim() }
    suspend fun updateAssistantConsent(given: Boolean) = edit { it[Keys.ASSISTANT_CONSENT] = given }
    suspend fun updateAssistantSpeakReplies(enabled: Boolean) = edit { it[Keys.ASSISTANT_SPEAK] = enabled }
    suspend fun updateBlockScreenshots(enabled: Boolean) = edit { it[Keys.BLOCK_SCREENSHOTS] = enabled }
    suspend fun updateAssistantVoice(name: String) = edit { it[Keys.ASSISTANT_VOICE] = name }

    suspend fun resetAllPreferences() {
        context.userPreferencesDataStore.edit { it.clear() }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.userPreferencesDataStore.edit(block)
    }
}
