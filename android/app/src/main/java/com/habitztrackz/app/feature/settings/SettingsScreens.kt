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
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.core.util.ApkUpdateManager
import com.habitztrackz.app.core.util.ApkVerificationResult
import com.habitztrackz.app.core.util.AppStorageUsage
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.core.util.UpdateCheckResult
import com.habitztrackz.app.data.datastore.UserPreferences
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.remote.AppUpdateReleaseDto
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
    val message: String? = null,
    val updateResult: UpdateCheckResult? = null,
    val isCheckingUpdate: Boolean = false,
    val downloadProgress: Float? = null,
    val verifiedApkFile: File? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val habitRepository: HabitRepository,
    private val backupRepository: BackupRepository,
    private val biometricAuthManager: BiometricAuthManager,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val notificationHelper: NotificationHelper,
    private val apkUpdateManager: ApkUpdateManager
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)
    private val message = MutableStateFlow<String?>(null)
    private val updateState = MutableStateFlow<Triple<Boolean, UpdateCheckResult?, Float?>>(Triple(false, null, null))
    private val verifiedApk = MutableStateFlow<File?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferencesFlow,
        habitRepository.observeProfile(),
        refreshTick,
        combine(message, updateState, verifiedApk) { m, u, apk -> Triple(m, u, apk) }
    ) { prefs, profile, _, (msg, upd, apk) ->
        SettingsUiState(
            prefs = prefs,
            profile = profile,
            storageUsage = ImageAndStorageHelper.calculateStorageUsage(appContext),
            autoBackups = backupRepository.listAutoBackups(),
            message = msg,
            isCheckingUpdate = upd.first,
            updateResult = upd.second,
            downloadProgress = upd.third,
            verifiedApkFile = apk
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
            if (enabled) biometricAuthManager.markUnlocked()
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun setHideLockScreenNames(hide: Boolean) = viewModelScope.launch {
        preferencesRepository.updateHideLockScreenNames(hide)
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

    fun setExternalBackupFolder(treeUri: Uri?) = viewModelScope.launch {
        if (treeUri != null) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        preferencesRepository.updateExternalBackupUri(treeUri?.toString())
        message.value = if (treeUri != null) "External backup folder linked." else "External folder cleared."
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
            appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    suspend fun validateBackup(rawText: String, password: String?): BackupValidationResult =
        backupRepository.validateBackupText(rawText, password)

    fun performRestore(payload: BackupPayload, mode: RestoreMode) = viewModelScope.launch {
        backupRepository.restoreBackup(payload, mode).fold(
            onSuccess = {
                reminderScheduler.rescheduleAllReminders()
                WidgetRefreshHelper.refreshAll(appContext)
                refreshTick.value++
                message.value = "Backup restored (${mode.name.lowercase()} mode)."
            },
            onFailure = { message.value = "Restore failed: ${it.message}" }
        )
    }

    fun resetPreferences() = viewModelScope.launch {
        preferencesRepository.resetAllPreferences()
        message.value = "Preferences reset to defaults. Your habits and history were kept intact."
    }

    fun checkForUpdates() = viewModelScope.launch {
        updateState.value = Triple(true, null, null)
        verifiedApk.value = null
        val result = apkUpdateManager.checkForUpdate()
        updateState.value = Triple(false, result, null)
    }

    fun downloadAndVerifyUpdate(release: AppUpdateReleaseDto) = viewModelScope.launch {
        updateState.value = Triple(false, UpdateCheckResult.UpdateAvailable(release), 0f)
        val res = apkUpdateManager.downloadAndVerifyApk(release) { progress ->
            updateState.value = Triple(false, UpdateCheckResult.UpdateAvailable(release), progress)
        }
        when (res) {
            is ApkVerificationResult.Verified -> {
                verifiedApk.value = res.apkFile
                updateState.value = Triple(false, UpdateCheckResult.UpdateAvailable(release), 1f)
                message.value = "APK checksum & signing certificate verified! Ready to install."
            }
            is ApkVerificationResult.Failed -> {
                updateState.value = Triple(false, UpdateCheckResult.Error(res.reason), null)
                message.value = res.reason
            }
        }
    }

    fun launchInstaller(apkFile: File) {
        runCatching {
            appContext.startActivity(apkUpdateManager.buildInstallIntent(apkFile))
        }.onFailure {
            message.value = "Could not launch Android package installer: ${it.message}"
        }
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
                    SettingsNavRow(Icons.Rounded.Security, "Privacy, Profile & Biometric Lock", "Local profile, app lock, lock-screen hiding", onOpenPrivacy)
                    SettingsNavRow(Icons.Rounded.Notifications, "Notifications & Quiet Hours", "Snooze defaults, quiet hours, alarm permissions", onOpenNotifications)
                    SettingsNavRow(Icons.Rounded.Backup, "Backup, Restore & Storage", "Auto-backup (7 kept), AES-256 JSON, storage usage", onOpenBackup)
                    SettingsNavRow(Icons.Rounded.SystemUpdate, "APK Updates", "Current v${BuildConfig.VERSION_NAME} · Signed APK check", onOpenUpdates)
                }
            }

            item {
                HabitzCard {
                    SettingsNavRow(Icons.Rounded.HelpOutline, "Help & Support", "Offline usage, widgets, backup tips", { onOpenLegal("help") })
                    SettingsNavRow(Icons.Rounded.Info, "Open-Source Licences", "Kotlin, Jetpack Compose, Room, Hilt, Retrofit", { onOpenLegal("licences") })
                    SettingsNavRow(Icons.Rounded.VerifiedUser, "Privacy Policy", "Zero tracking, local-first storage guarantee", { onOpenLegal("privacy") })
                    SettingsNavRow(Icons.Rounded.Info, "Terms of Use", "APK distribution & honour-based social rules", { onOpenLegal("terms") })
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
                            "Require biometrics or device credential every time HabitzTrackz opens. Widgets automatically show a generic locked state while locked.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = state.prefs.biometricLockEnabled, onCheckedChange = viewModel::setBiometricLock)
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hide habit names on lock screen", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Enabled by default. Lock-screen notifications display generic reminder text instead of private habit titles.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = state.prefs.hideHabitNamesOnLockScreen, onCheckedChange = viewModel::setHideLockScreenNames)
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
                    "Note: Android Doze mode and OEM battery savers may delay background alarms on some devices. HabitzTrackz uses AlarmManager with exact alarms when permitted, but cannot guarantee delivery in every system power state.",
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

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setExternalBackupFolder(uri)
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
                    "Important: App-private backups are deleted by Android if you clear app data or uninstall HabitzTrackz. Link an external backup folder below to keep copies outside app storage.",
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
                        label = { Text("Encryption Password (min 4 chars)") },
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
                    "Backups are validated before restoring. Choose Merge (keep existing data) or Replace (overwrite local database).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { restorePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Select Backup File to Validate & Restore")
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
                            viewModel.performRestore(vr.parsedPayload, RestoreMode.REPLACE)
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let { snackbarHostState.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("APK Updates") },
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
                Text("Installed Version: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Check for updates on app start")
                    Switch(checked = state.prefs.checkUpdatesOnStartup, onCheckedChange = viewModel::setCheckUpdatesOnStartup)
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = viewModel::checkForUpdates,
                    enabled = !state.isCheckingUpdate,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.isCheckingUpdate) "Checking..." else "Check for Updates Now")
                }
            }

            when (val res = state.updateResult) {
                is UpdateCheckResult.UpToDate -> {
                    HabitzCard {
                        Text("You're up to date!", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text("HabitzTrackz v${BuildConfig.VERSION_NAME} is the latest release.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    HabitzCard {
                        Text("New Release: v${res.release.versionName}", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(res.release.releaseNotes, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        state.downloadProgress?.let { p ->
                            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                        }
                        if (state.verifiedApkFile != null) {
                            Button(
                                onClick = { viewModel.launchInstaller(state.verifiedApkFile!!) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Install Verified Update (Android PackageInstaller)")
                            }
                        } else {
                            Button(
                                onClick = { viewModel.downloadAndVerifyUpdate(res.release) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Download & Verify APK")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Updates are never installed silently. HabitzTrackz verifies both SHA-256 integrity and the APK signing certificate before handing off to Android.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    HabitzCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(res.message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                null -> Unit
            }
        }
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
            • Offline-First Guarantee: All personal habits, schedules, streaks, analytics, achievements, and journal entries run 100% locally in your device's Room SQLite database.
            • Streaks & Rest Days: Streaks are computed strictly over scheduled occurrences. Unscheduled weekdays and paused periods never break your streak.
            • Backups: Automatic daily snapshots retain the latest 7 files inside app storage (lost on uninstall). Link an external backup folder or export password-encrypted AES-256-GCM backups for permanent safekeeping.
            • Widgets: Add the Compact (2×2) or Daily List (4×3) widget from your launcher. When Biometric Lock is active, widgets show a private locked state until you unlock the app.
            • Support: Contact support@habitztrackz.app or visit habitztrackz.app.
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
            HabitzTrackz is designed around local-first data sovereignty.
            1. Personal Data Stays Local: Habit titles, descriptions, check-in records, journal text, moods, tags, photos, and analytics never leave your device unless you explicitly export a backup file.
            2. No Accounts or Tracking: No email sign-up, no analytics telemetry, no third-party advertising SDKs, and no mandatory cloud sync.
            3. Optional Social Challenges: If you opt into an online Social Challenge, only an anonymous random participant ID, your chosen display name, and numeric progress percentages (0–100%) for your linked habit are sent to the challenge server.
            4. Optional APK Update Checks: Fetches only the public release version manifest.
        """.trimIndent()
        else -> "Terms of Use" to """
            1. Direct APK Distribution: HabitzTrackz is provided as a signed Android APK via habitztrackz.app. Always verify downloads through the built-in update verifier or official website.
            2. User Data Responsibility: Because personal habit data is stored exclusively on your device without cloud sync, you are responsible for keeping external backups if you switch devices or uninstall the app.
            3. Social Challenges: Online challenges are honour-based competitions built on self-reported progress percentages and are not cheat-proof.
            4. Reminders: Delivery of notifications and alarms depends on Android OS power management and user permissions.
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
