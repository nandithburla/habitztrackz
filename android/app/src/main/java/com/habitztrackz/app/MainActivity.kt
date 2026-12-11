package com.habitztrackz.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.habitztrackz.app.core.navigation.HabitzRootScaffold
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.core.theme.HabitzTrackzTheme
import com.habitztrackz.app.data.datastore.UserPreferences
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.AssistantRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.feature.lock.BiometricLockScreen
import com.habitztrackz.app.feature.update.AppUpdateViewModel
import com.habitztrackz.app.feature.update.UpdatePromptHost
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var habitRepository: HabitRepository
    @Inject lateinit var biometricAuthManager: BiometricAuthManager
    @Inject lateinit var assistantRepository: AssistantRepository

    private var deepLinkUri by mutableStateOf<String?>(null)

    /** Latest preferences, kept synchronously so lock decisions never wait on disk I/O. */
    @Volatile private var latestPrefs: UserPreferences? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep the splash screen until preferences are loaded, so private content can never
        // flash on screen before we know whether the biometric lock is enabled.
        splash.setKeepOnScreenCondition { latestPrefs == null }

        lifecycleScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                latestPrefs = prefs
                applySecureWindow(prefs.blockScreenshots)
            }
        }

        deepLinkUri = intent?.dataString
        lifecycleScope.launch { habitRepository.ensureLocalProfile() }
        // Wake the assistant's server in the background while the user looks at the app, so it is ready
        // by the time they speak. Only for people who already turned the assistant on.
        if (savedInstanceState == null) lifecycleScope.launch {
            if (preferencesRepository.getSnapshot().assistantConsentGiven) assistantRepository.isAvailable()
        }

        setContent {
            val prefs = preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = null).value
            val profile by habitRepository.observeProfile()
                .collectAsStateWithLifecycle(initialValue = null)
            val isUnlocked by biometricAuthManager.isUnlocked.collectAsStateWithLifecycle()
            val updateViewModel: AppUpdateViewModel = hiltViewModel()

            LaunchedEffect(Unit) { updateViewModel.onAppStarted() }

            if (prefs == null) return@setContent // splash screen is still showing

            HabitzTrackzTheme(themeMode = prefs.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val locked = prefs.biometricLockEnabled && !isUnlocked
                    Box(Modifier.fillMaxSize()) {
                        // The app content is composed only after the first successful unlock of this
                        // process. On later re-locks it stays composed underneath an opaque lock screen
                        // (hidden from accessibility services) so the user returns to where they were.
                        val showContent = !locked || biometricAuthManager.hasUnlockedThisProcess
                        if (showContent && profile != null) {
                            Box(if (locked) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
                                HabitzRootScaffold(
                                    onboardingCompleted = profile!!.onboardingCompleted,
                                    initialDeepLink = deepLinkUri,
                                    onDeepLinkConsumed = { deepLinkUri = null }
                                )
                            }
                        }
                        if (locked) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                BiometricLockScreen(
                                    onTriggerAuth = { onError ->
                                        biometricAuthManager.authenticate(
                                            activity = this@MainActivity,
                                            onSuccess = { WidgetRefreshHelper.refreshAll(this@MainActivity) },
                                            onError = onError
                                        )
                                    }
                                )
                            }
                        }
                    }
                    // Update prompts never appear over the lock screen and never block habit tracking.
                    if (!locked && profile?.onboardingCompleted == true) {
                        UpdatePromptHost(updateViewModel)
                    }
                }
            }
        }
    }

    override fun onStart() {
        // Synchronous check before the first frame after returning from the background.
        latestPrefs?.let { biometricAuthManager.onAppForegrounded(it.biometricLockEnabled, it.lockGracePeriodSeconds) }
        super.onStart()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkUri = intent.dataString
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            biometricAuthManager.onAppBackgrounded()
            if (latestPrefs?.biometricLockEnabled == true) {
                WidgetRefreshHelper.refreshAll(this) // widgets switch to the generic locked card
            }
        }
    }

    /** Only when the user turns on "Block screenshots": keeps app content out of screenshots and Recents. */
    private fun applySecureWindow(enabled: Boolean) {
        if (enabled) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
