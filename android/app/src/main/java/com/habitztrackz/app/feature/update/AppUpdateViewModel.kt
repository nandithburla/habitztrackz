package com.habitztrackz.app.feature.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.core.update.ApkUpdateManager
import com.habitztrackz.app.core.update.DownloadState
import com.habitztrackz.app.core.update.InstallState
import com.habitztrackz.app.core.update.ReleaseInfo
import com.habitztrackz.app.core.update.UpdateCheckResult
import com.habitztrackz.app.core.update.UpdatePolicy
import com.habitztrackz.app.core.update.UpdateStateStore
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UpdatePrompt(val release: ReleaseInfo, val mandatory: Boolean)

data class AppUpdateUiState(
    val installedVersionName: String = BuildConfig.VERSION_NAME,
    val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    val isConfigured: Boolean = true,
    val isChecking: Boolean = false,
    val result: UpdateCheckResult? = null,
    val lastCheckedAtEpochMs: Long = 0L,
    val lastOutcome: String = "",
    val latestKnown: ReleaseInfo? = null,
    val history: List<ReleaseInfo> = emptyList(),
    val download: DownloadState = DownloadState.Idle,
    val install: InstallState = InstallState.Idle,
    val prompt: UpdatePrompt? = null,
    val checkOnStartup: Boolean = true,
    val trustedCertFingerprint: String = ""
)

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val manager: ApkUpdateManager,
    private val stateStore: UpdateStateStore,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val prompt = MutableStateFlow<UpdatePrompt?>(null)
    private var downloadJob: Job? = null
    private var started = false

    val uiState: StateFlow<AppUpdateUiState> = combine(
        combine(manager.isChecking, manager.lastResult, stateStore.state) { a, b, c -> Triple(a, b, c) },
        combine(manager.downloadState, manager.installState) { d, i -> d to i },
        prompt,
        preferencesRepository.preferencesFlow
    ) { (checking, result, stored), (download, install), currentPrompt, prefs ->
        val cached = manager.parseCachedManifest(stored.cachedManifestJson)
        val latest = (result as? UpdateCheckResult.Available)?.release ?: cached?.latest
        AppUpdateUiState(
            isConfigured = manager.trustConfig().isConfigured,
            isChecking = checking,
            result = result,
            lastCheckedAtEpochMs = stored.lastCheckedAtEpochMs,
            lastOutcome = stored.lastCheckOutcome,
            latestKnown = latest,
            history = cached?.let { UpdatePolicy.history(it) }.orEmpty(),
            download = download,
            install = install,
            prompt = currentPrompt,
            checkOnStartup = prefs.checkUpdatesOnStartup,
            trustedCertFingerprint = manager.trustConfig().trustedCertSha256
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppUpdateUiState())

    /** Called once from the activity root on launch. Quiet: never surfaces network errors. */
    fun onAppStarted() {
        if (started) return
        started = true
        viewModelScope.launch {
            manager.reconcileAfterLaunch()
            if (!preferencesRepository.getSnapshot().checkUpdatesOnStartup) return@launch
            val result = manager.checkForUpdate()
            if (result is UpdateCheckResult.Available && result.shouldPrompt && !manager.promptShownThisSession) {
                manager.promptShownThisSession = true
                prompt.value = UpdatePrompt(result.release, result.mandatory)
            }
        }
    }

    fun checkNow() {
        viewModelScope.launch { manager.checkForUpdate() }
    }

    fun showPromptFor(result: UpdateCheckResult.Available) {
        prompt.value = UpdatePrompt(result.release, result.mandatory)
    }

    /** "Later": hides this optional update for a day, then it is offered again when the app opens. */
    fun later(release: ReleaseInfo) {
        prompt.value = null
        viewModelScope.launch { manager.dismiss(release) }
    }

    /** Closes the dialog for this session only (used for mandatory updates, which are never dismissed permanently). */
    fun closePrompt() {
        prompt.value = null
    }

    fun update(release: ReleaseInfo) {
        val current = manager.downloadState.value
        if (current is DownloadState.Verified && current.release.versionCode == release.versionCode && current.apkFile.exists()) {
            viewModelScope.launch { manager.install(current) }
            return
        }
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            val state = manager.downloadAndVerify(release)
            if (state is DownloadState.Verified) manager.install(state)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        manager.resetDownload()
    }

    fun canRequestInstalls(): Boolean = manager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        runCatching { appContext.startActivity(manager.unknownSourcesSettingsIntent()) }
    }

    /** After returning from the "install unknown apps" settings page, continue automatically if allowed. */
    fun onResume() {
        if (manager.installState.value is InstallState.NeedsInstallPermission && manager.canRequestPackageInstalls()) {
            manager.clearInstallMessage()
            (manager.downloadState.value as? DownloadState.Verified)?.let { v ->
                viewModelScope.launch { manager.install(v) }
            }
        }
    }

    fun clearInstallMessage() = manager.clearInstallMessage()

    fun setCheckOnStartup(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.updateCheckUpdatesOnStartup(enabled) }
    }
}
