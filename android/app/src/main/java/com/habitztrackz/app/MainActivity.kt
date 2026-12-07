package com.habitztrackz.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.habitztrackz.app.core.navigation.HabitzRootScaffold
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.core.theme.HabitzTrackzTheme
import com.habitztrackz.app.data.datastore.UserPreferences
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.feature.lock.BiometricLockScreen
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var habitRepository: HabitRepository
    @Inject lateinit var biometricAuthManager: BiometricAuthManager

    private var deepLinkUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        deepLinkUri = intent?.dataString
        lifecycleScope.launch {
            habitRepository.ensureLocalProfile()
        }

        setContent {
            val prefs by preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val profile by habitRepository.observeProfile()
                .collectAsStateWithLifecycle(initialValue = null)
            val isUnlocked by biometricAuthManager.isUnlocked.collectAsStateWithLifecycle()

            LaunchedEffect(prefs.biometricLockEnabled) {
                if (!prefs.biometricLockEnabled) {
                    biometricAuthManager.markUnlocked()
                }
            }

            HabitzTrackzTheme(themeMode = prefs.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (prefs.biometricLockEnabled && !isUnlocked) {
                        BiometricLockScreen(
                            onTriggerAuth = { onError ->
                                biometricAuthManager.authenticate(
                                    activity = this@MainActivity,
                                    onSuccess = {
                                        WidgetRefreshHelper.refreshAll(this@MainActivity)
                                    },
                                    onError = onError
                                )
                            }
                        )
                    } else if (profile != null) {
                        HabitzRootScaffold(
                            onboardingCompleted = profile!!.onboardingCompleted,
                            initialDeepLink = deepLinkUri,
                            onDeepLinkConsumed = { deepLinkUri = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkUri = intent.dataString
    }

    override fun onStop() {
        super.onStop()
        // Re-lock app whenever backgrounded if Biometric Lock is enabled
        lifecycleScope.launch {
            val prefs = preferencesRepository.getSnapshot()
            if (prefs.biometricLockEnabled) {
                biometricAuthManager.markLocked()
                WidgetRefreshHelper.refreshAll(this@MainActivity)
            }
        }
    }
}
