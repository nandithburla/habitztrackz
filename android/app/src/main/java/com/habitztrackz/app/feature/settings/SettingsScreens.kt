package com.habitztrackz.app.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.alarm.NotificationHelper
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.security.BackupCrypto
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.core.util.AppStorageUsage
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.data.datastore.UserPreferences
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.BackupPayload
import com.habitztrackz.app.data.repository.BackupRepository
import com.habitztrackz.app.data.repository.BackupValidationResult
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.data.repository.RestoreMode
import com.habitztrackz.app.domain.model.DashboardStyle
import com.habitztrackz.app.domain.model.LocalProfile
import com.habitztrackz.app.domain.model.ThemeMode
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

data class SettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val profile: LocalProfile? = null,
    val storageUsage: AppStorageUsage? = null,
    val autoBackups: List<File> = emptyList(),
    /** Copy of the data saved automatically right before the most recent restore, if any. */
    val latestSafetyBackup: File? = null,
    val restoreInProgress: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val habitRepository: HabitRepository,
    private val backupRepository: BackupRepository,
    private val biometricAuthManager: BiometricAuthManager,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val notificationHelper: NotificationHelper
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)
    private val message = MutableStateFlow<String?>(null)
    private val restoreInProgress = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        habitRepository.observeProfile(),
        refreshTick,
        message,
        restoreInProgress
    ) { prefs, profile, _, msg, restoring ->
        SettingsUiState(
            prefs = prefs,
            profile = profile,
            storageUsage = ImageAndStorageHelper.calculateStorageUsage(appContext),
            autoBackups = backupRepository.listAutoBackups(),
            latestSafetyBackup = backupRepository.latestSafetyBackup(),
            restoreInProgress = restoring,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun clearMessage() { message.value = null }
    fun canUseBiometric(): Boolean = biometricAuthManager.canAuthenticate(appContext)
    fun canScheduleExactAlarms(): Boolean = reminderScheduler.canScheduleExactAlarms()
    fun hasNotificationPermission(): Boolean = notificationHelper.hasNotificationPermission()

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { preferencesRepository.updateTheme(mode) }
    fun setDashboardStyle(style: DashboardStyle) = viewModelScope.launch { preferencesRepository.updateDashboardStyle(style) }
    fun setFirstDayOfWeek(day: DayOfWeek) = viewModelScope.launch { preferencesRepository.updateFirstDayOfWeek(day) }
    fun setUse24Hour(use24: Boolean) = viewModelScope.launch { preferencesRepository.updateUse24Hour(use24) }
    fun setDateFormat(pattern: String) = viewModelScope.launch { preferencesRepository.updateDateFormat(pattern) }
    fun setUnitSystem(unit: String) = viewModelScope.launch { preferencesRepository.updateUnitSystem(unit) }
    fun setDayStartHour(hour: Int) = viewModelScope.launch { preferencesRepository.updateDayStartBoundary(hour, 0) }
    fun setCheckUpdatesOnStartup(enabled: Boolean) = viewModelScope.launch { preferencesRepository.updateCheckUpdatesOnStartup(enabled) }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !biometricAuthManager.canAuthenticate(appContext)) {
                message.value = "Set up a screen lock or biometric in Android Settings first."
                return@launch
            }
            preferencesRepository.updateBiometricLock(enabled)
            // Enabling the lock while using the app keeps this session unlocked; the next open requires auth.
            if (enabled) biometricAuthManager.markUnlocked()
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun setLockGracePeriod(seconds: Int) = viewModelScope.launch { preferencesRepository.updateLockGracePeriod(seconds) }

    fun setHideLockScreenNames(hide: Boolean) = viewModelScope.launch {
        preferencesRepository.updateHideLockScreenNames(hide)
    }

    fun setBlockScreenshots(block: Boolean) = viewModelScope.launch {
        preferencesRepository.updateBlockScreenshots(block)
    }

    fun updateProfileNames(displayName: String, socialDisplayName: String) = viewModelScope.launch {
        val current = habitRepository.ensureLocalProfile()
        habitRepository.saveProfile(
            current.copy(
                displayName = displayName.trim(),
                socialDisplayName = socialDisplayName.trim()
            )
        )
        message.value = "Local profile updated."
    }

    fun updateQuietHours(enabled: Boolean, start: Int, end: Int) = viewModelScope.launch {
        preferencesRepository.updateQuietHours(enabled, start, end)
    }

    fun updateDefaultSnooze(mins: Int) = viewModelScope.launch {
        preferencesRepository.updateDefaultSnooze(mins)
    }

    fun setDailyAutoBackup(enabled: Boolean) = viewModelScope.launch {
        preferencesRepository.updateDailyAutoBackup(enabled)
    }

    fun setExternalBackupFolder(treeUri: Uri?, password: String? = null) = viewModelScope.launch {
        if (treeUri != null) {
            if (password == null || password.length < BackupCrypto.MIN_PASSWORD_LENGTH) {
                message.value = "Choose a backup password of at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters."
                return@launch
            }
            backupRepository.setExternalBackupPassword(password)
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        if (treeUri == null) backupRepository.setExternalBackupPassword(null)
        preferencesRepository.updateExternalBackupUri(treeUri?.toString())
        message.value = if (treeUri != null) "External folder linked. Backups saved there are always password-encrypted." else "External folder cleared."
    }

    fun runAutoBackupNow() = viewModelScope.launch {
        backupRepository.createDailyAutoBackup().fold(
            onSuccess = {
                refreshTick.value++
                message.value = "Local snapshot saved (${it.name})."
            },
            onFailure = { message.value = "Backup failed: ${it.message}" }
        )
    }

    fun exportManualBackup(uri: Uri, includePhotos: Boolean, password: String?) = viewModelScope.launch {
        if (!password.isNullOrEmpty() && password.length < BackupCrypto.MIN_PASSWORD_LENGTH) {
            message.value = "Backup password must be at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters."
            return@launch
        }
        backupRepository.exportBackupToUri(uri, includePhotos, password?.ifBlank { null }).fold(
            onSuccess = {
                habitRepository.evaluateChallengesAndAchievements(LocalDate.now())
                refreshTick.value++
                message.value = if (!password.isNullOrBlank()) "Encrypted backup saved." else "JSON backup saved."
            },
            onFailure = { message.value = "Export failed: ${it.message}" }
        )
    }

    suspend fun readTextFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                    if (total > BackupRepository.MAX_BACKUP_BYTES) {
                        message.value = "That file is too large to be a HabitzTrackz backup."
                        return@runCatching null
                    }
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()
    }

    suspend fun validateBackup(rawText: String, password: String?): BackupValidationResult =
        backupRepository.validateBackupText(rawText, password)

    fun performRestore(payload: BackupPayload, mode: RestoreMode) = viewModelScope.launch {
        if (!restoreInProgress.compareAndSet(expect = false, update = true)) return@launch
        try {
            applyRestore(payload, mode, "Backup restored (${mode.name.lowercase()} mode). A safety copy of your previous data was kept.")
        } finally {
            restoreInProgress.value = false
        }
    }

    /** Puts back the data exactly as it was before the most recent restore. */
    fun undoLastRestore() = viewModelScope.launch {
        if (!restoreInProgress.compareAndSet(expect = false, update = true)) return@launch
        try {
            val file = backupRepository.latestSafetyBackup()
            if (file == null) {
                message.value = "There is no restore to undo."
                return@launch
            }
            val text = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }
            val result = text?.let { backupRepository.validateBackupText(it, null) }
            val payload = result?.parsedPayload
            if (result == null || !result.isValid || payload == null) {
                message.value = "The safety copy could not be read, so nothing was changed."
                return@launch
            }
            applyRestore(payload, RestoreMode.REPLACE, "Your data from before the last restore is back.")
        } finally {
            restoreInProgress.value = false
        }
    }

    private suspend fun applyRestore(payload: BackupPayload, mode: RestoreMode, successMessage: String) {
        backupRepository.restoreBackup(payload, mode).fold(
            onSuccess = {
                reminderScheduler.rescheduleAllReminders()
                WidgetRefreshHelper.refreshAll(appContext)
                message.value = successMessage
            },
            onFailure = { message.value = "Restore failed: ${it.message}" }
        )
        refreshTick.value++
    }

    fun resetPreferences() = viewModelScope.launch {
        preferencesRepository.resetAllPreferences()
        message.value = "Preferences reset to defaults. Your habits and history were kept intact."
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenLegal: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(m)
        viewModel.clearMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HabitzCard {
                    Text("Appearance & Dashboard", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Theme", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { m ->
                            FilterChip(
                                selected = state.prefs.themeMode == m,
                                onClick = { viewModel.setTheme(m) },
                                label = { Text(m.displayName.substringBefore(" ")) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Dashboard Mode", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DashboardStyle.entries.forEach { s ->
                            FilterChip(
                                selected = state.prefs.dashboardStyle == s,
                                onClick = { viewModel.setDashboardStyle(s) },
                                label = { Text(s.displayName) }
                            )
                        }
                    }
                }
            }

            item {
                HabitzCard {
                    Text("Regional, Time & Units", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("24-hour time format")
                        Switch(checked = state.prefs.use24HourFormat, onCheckedChange = viewModel::setUse24Hour)
                    }
                    Text("First day of the week", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY, DayOfWeek.SATURDAY).forEach { d ->
                            FilterChip(
                                selected = state.prefs.firstDayOfWeek == d,
                                onClick = { viewModel.setFirstDayOfWeek(d) },
                                label = { Text(d.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Habit-day starts at", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "12 AM", 3 to "3 AM", 4 to "4 AM", 5 to "5 AM").forEach { (hr, lbl) ->
                            FilterChip(
                                selected = state.prefs.dayStartHour == hr,
                                onClick = { viewModel.setDayStartHour(hr) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Units", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("METRIC" to "Metric (km, L, kg)", "IMPERIAL" to "Imperial (mi, oz, lb)").forEach { (code, lbl) ->
                            FilterChip(
                                selected = state.prefs.unitSystem == code,
                                onClick = { viewModel.setUnitSystem(code) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
            }

            item {
                HabitzCard {
                    SettingsNavRow(Icons.Rounded.Security, "Privacy, Profile & Biometric Lock", "Local profile, app lock, lock-screen hiding, screenshots", onOpenPrivacy)
                    SettingsNavRow(Icons.Rounded.Notifications, "Notifications & Quiet Hours", "Snooze defaults, quiet hours, alarm permissions", onOpenNotifications)
                    SettingsNavRow(Icons.Rounded.Backup, "Backup, Restore & Storage", "Auto-backup (7 kept), AES-256 JSON, storage usage", onOpenBackup)
                    SettingsNavRow(Icons.Rounded.SystemUpdate, "About & updates", "v${BuildConfig.VERSION_NAME} · Check for updates · Release history", onOpenUpdates)
                }
            }

            item {
                HabitzCard {
                    SettingsNavRow(Icons.Rounded.HelpOutline, "Help & Support", "Offline usage, widgets, backup tips", { onOpenLegal("help") })
                    SettingsNavRow(Icons.Rounded.Info, "Open-Source Licences", "Kotlin, Jetpack Compose, Room, Hilt, Retrofit", { onOpenLegal("licences") })
                    SettingsNavRow(Icons.Rounded.VerifiedUser, "Privacy Policy", "What stays on your phone and what is shared", { onOpenLegal("privacy") })
                    SettingsNavRow(Icons.Rounded.Info, "Terms of Use", "Using HabitzTrackz", { onOpenLegal("terms") })
                    SettingsNavRow(Icons.Rounded.RestartAlt, "Reset Preferences", "Restore default UI & reminder preferences", { showResetConfirm = true })
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Preferences?") },
            text = { Text("This resets theme, dashboard, quiet hours, and regional settings to defaults. Your habits, records, and journal entries will NOT be deleted.") },
            confirmButton = {
                Button(onClick = {
                    showResetConfirm = false
                    viewModel.resetPreferences()
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySecurityScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var displayName by remember(state.profile?.displayName) { mutableStateOf(state.profile?.displayName ?: "") }
    var socialName by remember(state.profile?.socialDisplayName) { mutableStateOf(state.profile?.socialDisplayName ?: "") }

    LaunchedEffect(state.message) {
        state.message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy & Security") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HabitzCard {
                Text("Local Profile (One Per Device)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Local Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = socialName, onValueChange = { socialName = it }, label = { Text("Social Challenge Alias") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(onClick = { viewModel.updateProfileNames(displayName, socialName) }) { Text("Save Profile") }
            }

            HabitzCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Biometric & Device PIN Lock", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Ask for your fingerprint, face or PIN each time the app opens. Widgets hide their content while locked.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = state.prefs.biometricLockEnabled, onCheckedChange = viewModel::setBiometricLock)
                }
                if (state.prefs.biometricLockEnabled) {
                    Spacer(Modifier.height(10.dp))
                    Text("Lock again after leaving the app for", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BiometricAuthManager.GRACE_PERIOD_OPTIONS.forEach { secs ->
                            FilterChip(
                                selected = state.prefs.lockGracePeriodSeconds == secs,
                                onClick = { viewModel.setLockGracePeriod(secs) },
                                label = { Text(if (secs == 0) "Immediately" else if (secs < 60) "${secs}s" else "${secs / 60} min") }
                            )
                        }
                    }
                    Text(
                        "The app always asks again after it is closed or the phone restarts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hide habit names on lock screen", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Lock-screen reminders show generic text instead of habit names.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = state.prefs.hideHabitNamesOnLockScreen, onCheckedChange = viewModel::setHideLockScreenNames)
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Block screenshots", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Stops screenshots and screen recording, and hides the app in Recents.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = state.prefs.blockScreenshots, onCheckedChange = viewModel::setBlockScreenshots)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notifications & Reminders") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HabitzCard {
                Text("Android Permission Status", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Notifications: ${if (viewModel.hasNotificationPermission()) "Allowed" else "Action needed"}")
                    if (!viewModel.hasNotificationPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Grant") }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Exact Alarms: ${if (viewModel.canScheduleExactAlarms()) "Allowed" else "Inexact fallback"}")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !viewModel.canScheduleExactAlarms()) {
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                            }
                        }) { Text("Allow") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Battery savers on some phones can delay reminders. For the most reliable timing, allow exact alarms and turn off battery optimization for HabitzTrackz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HabitzCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Quiet Hours", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Silence standard reminders between ${state.prefs.quietHoursStartHour}:00 and ${state.prefs.quietHoursEndHour}:00 (unless a habit overrides quiet hours).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.prefs.quietHoursEnabled,
                        onCheckedChange = { viewModel.updateQuietHours(it, state.prefs.quietHoursStartHour, state.prefs.quietHoursEndHour) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Default Snooze Duration", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { mins ->
                        FilterChip(
                            selected = state.prefs.defaultSnoozeMinutes == mins,
                            onClick = { viewModel.updateDefaultSnooze(mins) },
                            label = { Text("${mins} min") }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var encryptManual by remember { mutableStateOf(true) }
    var manualPassword by remember { mutableStateOf("") }
    var includePhotos by remember { mutableStateOf(false) }

    var pendingRestoreRaw by remember { mutableStateOf<String?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var validationResult by remember { mutableStateOf<BackupValidationResult?>(null) }
    // Second confirmation before Replace deletes the current data.
    var confirmReplace by remember { mutableStateOf<BackupValidationResult?>(null) }
    var confirmUndo by remember { mutableStateOf(false) }

    var pendingFolderUri by remember { mutableStateOf<Uri?>(null) }
    var folderPassword by remember { mutableStateOf("") }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { folderPassword = ""; pendingFolderUri = uri }
    }
    pendingFolderUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingFolderUri = null },
            title = { Text("Protect external backups") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Backups saved outside the app are encrypted with this password. You will need it to restore them on another phone — HabitzTrackz cannot recover it.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = folderPassword,
                        onValueChange = { folderPassword = it },
                        label = { Text("Backup password (min ${BackupCrypto.MIN_PASSWORD_LENGTH} characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = folderPassword.length >= BackupCrypto.MIN_PASSWORD_LENGTH,
                    onClick = {
                        viewModel.setExternalBackupFolder(uri, folderPassword)
                        folderPassword = ""
                        pendingFolderUri = null
                    }
                ) { Text("Link folder") }
            },
            dismissButton = { TextButton(onClick = { pendingFolderUri = null }) { Text("Cancel") } }
        )
    }
    val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            viewModel.exportManualBackup(uri, includePhotos, if (encryptManual) manualPassword else null)
        }
    }
    val openRestoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingRestoreRaw = null
            validationResult = null
            restorePassword = ""
            // Launch coroutine via LaunchedEffect below by storing URI
        }
    }
    var selectedRestoreUri by remember { mutableStateOf<Uri?>(null) }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        selectedRestoreUri = uri
    }

    LaunchedEffect(selectedRestoreUri) {
        val uri = selectedRestoreUri ?: return@LaunchedEffect
        val text = viewModel.readTextFromUri(uri)
        if (text != null) {
            pendingRestoreRaw = text
            validationResult = viewModel.validateBackup(text, null)
        }
        selectedRestoreUri = null
    }

    LaunchedEffect(state.message) {
        state.message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup, Restore & Storage") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Storage Usage Card
            state.storageUsage?.let { usage ->
                HabitzCard {
                    Text("On-Device Storage Usage", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Total: ${ImageAndStorageHelper.formatBytes(usage.totalBytes)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Database: ${ImageAndStorageHelper.formatBytes(usage.databaseBytes)} · Photos (${usage.journalPhotoCount}): ${ImageAndStorageHelper.formatBytes(usage.journalPhotosBytes)} · Auto-Backups (${usage.autoBackupCount}/7): ${ImageAndStorageHelper.formatBytes(usage.autoBackupsBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Daily Automatic Backups + Disclosure
            HabitzCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Local Auto-Backup", style = MaterialTheme.typography.titleMedium)
                        Text("Automatically retains the latest 7 local backups.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = state.prefs.dailyAutoBackupEnabled, onCheckedChange = viewModel::setDailyAutoBackup)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Backups stored in the app are deleted if you clear its data or uninstall it. Link an external folder to keep copies safe.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { folderPicker.launch(null) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.prefs.externalBackupTreeUri != null) "Change Folder" else "External Folder")
                    }
                    OutlinedButton(onClick = viewModel::runAutoBackupNow, modifier = Modifier.weight(1f)) {
                        Text("Snapshot Now")
                    }
                }
            }

            // Manual JSON / Encrypted Backup
            HabitzCard {
                Text("Manual Export", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Password-encrypt backup (AES-256-GCM)")
                    Switch(checked = encryptManual, onCheckedChange = { encryptManual = it })
                }
                if (encryptManual) {
                    OutlinedTextField(
                        value = manualPassword,
                        onValueChange = { manualPassword = it },
                        label = { Text("Encryption password (min ${BackupCrypto.MIN_PASSWORD_LENGTH} characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Include compressed journal & habit photos")
                    Switch(checked = includePhotos, onCheckedChange = { includePhotos = it })
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val ext = if (encryptManual) "htzenc" else "json"
                        createBackupLauncher.launch("habitztrackz_backup_${LocalDate.now()}.$ext")
                    },
                    enabled = !encryptManual || manualPassword.length >= 4,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export Manual Backup")
                }
            }

            // Restore Section
            HabitzCard {
                Text("Restore from Backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Backups are checked before restoring. Merge keeps your current data; Replace deletes it first. A safety copy is always saved before anything changes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { restorePicker.launch(arrayOf("*/*")) },
                    enabled = !state.restoreInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Select Backup File to Validate & Restore")
                }
                state.latestSafetyBackup?.let { safety ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Safety copy saved before the last restore: ${
                            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                .format(java.util.Date(safety.lastModified()))
                        }",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { confirmUndo = true }, enabled = !state.restoreInProgress) {
                        Text("Undo last restore")
                    }
                }
            }
        }
    }

    if (pendingRestoreRaw != null && validationResult != null) {
        val vr = validationResult!!
        var decryptTrigger by remember { mutableStateOf(0) }
        LaunchedEffect(decryptTrigger) {
            if (decryptTrigger > 0 && pendingRestoreRaw != null) {
                validationResult = viewModel.validateBackup(pendingRestoreRaw!!, restorePassword)
            }
        }

        AlertDialog(
            onDismissRequest = { pendingRestoreRaw = null; validationResult = null },
            title = { Text(if (vr.isValid) "Validated Backup Ready" else "Validate Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vr.isValid && vr.parsedPayload != null) {
                        Text("Schema v${vr.schemaVersion} · ${vr.habitsCount} habits · ${vr.recordsCount} records · ${vr.journalsCount} journal entries · ${vr.photosCount} photos")
                        Text("Choose how to restore:", style = MaterialTheme.typography.titleSmall)
                    } else {
                        Text(vr.errorMessage ?: "Validation failed.", color = MaterialTheme.colorScheme.error)
                        if (vr.isEncrypted) {
                            OutlinedTextField(
                                value = restorePassword,
                                onValueChange = { restorePassword = it },
                                label = { Text("Backup Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(onClick = { decryptTrigger++ }) { Text("Decrypt & Validate") }
                        }
                    }
                }
            },
            confirmButton = {
                if (vr.isValid && vr.parsedPayload != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            viewModel.performRestore(vr.parsedPayload, RestoreMode.MERGE)
                            pendingRestoreRaw = null; validationResult = null
                        }) { Text("Merge") }
                        Button(onClick = {
                            confirmReplace = vr
                            pendingRestoreRaw = null; validationResult = null
                        }) { Text("Replace") }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreRaw = null; validationResult = null }) { Text("Cancel") }
            }
        )
    }

    confirmReplace?.let { vr ->
        val payload = vr.parsedPayload
        AlertDialog(
            onDismissRequest = { confirmReplace = null },
            title = { Text("Replace all current data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This deletes every habit, check-in, schedule, reminder, journal entry, personal challenge and achievement now in HabitzTrackz, and your profile is replaced by the one in the backup.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "The backup contains ${vr.habitsCount} habits, ${vr.recordsCount} records and ${vr.journalsCount} journal entries.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "A safety copy of your current data is saved on this device first. If this was the wrong file, tap \"Undo last restore\" on this screen. Settings, photos and social challenges are not deleted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (payload != null) viewModel.performRestore(payload, RestoreMode.REPLACE)
                        confirmReplace = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete & replace") }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = null }) { Text("Cancel") } }
        )
    }

    if (confirmUndo) {
        AlertDialog(
            onDismissRequest = { confirmUndo = false },
            title = { Text("Undo the last restore?") },
            text = {
                Text(
                    "Your habits, records, journal and achievements go back to how they were right before the last restore. Anything you changed since then is replaced, but a new safety copy of it is saved first.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.undoLastRestore(); confirmUndo = false }) { Text("Undo restore") }
            },
            dismissButton = { TextButton(onClick = { confirmUndo = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalInfoScreen(
    docType: String,
    onBack: () -> Unit
) {
    val (title, body) = when (docType) {
        "help" -> "Help & Support" to """
            • Your data: Habits, check-ins, journal entries and photos are stored only on this phone and work offline.
            • Streaks: Only scheduled days count. Rest days and paused periods never break a streak.
            • Assistant: Tap the mic on the home screen to create habits, add reminders or mark habits done by voice or text.
            • Backups: The app keeps the last 7 daily backups. They are deleted if you uninstall, so link an external folder or export an encrypted backup to keep copies.
            • Widgets: Add the Compact or Daily List widget from your home screen. They hide their content while the app is locked.
            • Support: Report problems at github.com/nandithburla/habitztrackz/issues. Website: habitztrackz.vercel.app
        """.trimIndent()
        "licences" -> "Open-Source Licences" to """
            HabitzTrackz is built with open-source libraries including:
            • Kotlin & Kotlin Coroutines & Kotlinx Serialization (Apache 2.0)
            • AndroidX Jetpack Compose, Material 3, Room, DataStore, Navigation, WorkManager, Biometric, Glance (Apache 2.0)
            • Dagger Hilt (Apache 2.0)
            • Square Retrofit & OkHttp (Apache 2.0)
            • Coil Image Loader (Apache 2.0)
        """.trimIndent()
        "privacy" -> "Privacy Policy" to """
            1. Stored on your phone: Habits, check-ins, journal entries, moods, tags, photos and analytics stay on this device unless you export a backup.
            2. No accounts or tracking: No sign-up, no analytics, no advertising.
            3. Assistant (optional): When you use it, your messages, your device's local time and your habit names are sent to the HabitzTrackz server and an AI provider through OpenRouter to understand your request. HabitzTrackz does not store them. History, notes, journal and photos are never sent.
            4. Social challenges (optional): Only a random participant ID, your chosen display name and your progress percentage are sent.
            5. Update checks: The app downloads a public version file from GitHub. No personal data is sent.
        """.trimIndent()
        else -> "Terms of Use" to """
            1. Downloads: HabitzTrackz is distributed as a signed APK from habitztrackz.vercel.app and GitHub Releases. Install updates only through the app or the official website.
            2. Your data: Your data is stored only on your phone, so keep a backup before you switch phones or uninstall.
            3. Assistant: AI replies can be wrong. Check habits and reminders it creates.
            4. Social challenges: Progress is self-reported.
            5. Reminders: Delivery depends on Android's power management and the permissions you allow.
        """.trimIndent()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            HabitzCard {
                Text(body, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
