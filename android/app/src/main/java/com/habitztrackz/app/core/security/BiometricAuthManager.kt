package com.habitztrackz.app.core.security

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.habitztrackz.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the in-memory unlock state. The state starts LOCKED on every process start, so a cold start
 * always requires authentication when the lock is enabled. Returning from the background re-locks
 * once the configured grace period has elapsed.
 */
@Singleton
class BiometricAuthManager @Inject constructor() {

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    /** elapsedRealtime() when the app last went to the background, or null while in the foreground. */
    @Volatile private var backgroundedAtElapsedMs: Long? = null

    @Volatile private var promptShowing = false

    fun markLocked() {
        _isUnlocked.value = false
    }

    fun markUnlocked() {
        hasUnlockedThisProcess = true
        _isUnlocked.value = true
    }

    /** True once the user has authenticated in this process; used to keep navigation state across re-locks. */
    @Volatile var hasUnlockedThisProcess: Boolean = false
        private set

    /** Widgets must never show private content while the app is locked OR in the background. */
    fun widgetContentVisible(lockEnabled: Boolean): Boolean =
        !lockEnabled || (_isUnlocked.value && backgroundedAtElapsedMs == null)

    fun onAppBackgrounded() {
        // The device-credential screen (PIN/pattern) on Android 9–10 is a separate activity; it must not
        // count as leaving the app, or a successful unlock could immediately re-lock.
        if (promptShowing) return
        backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    /** Called when the app returns to the foreground. Re-locks if the grace period has elapsed. */
    fun onAppForegrounded(lockEnabled: Boolean, gracePeriodSeconds: Int) {
        val since = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = null
        if (!lockEnabled || since == null) return
        if (shouldRelock(since, SystemClock.elapsedRealtime(), gracePeriodSeconds)) {
            markLocked()
        }
    }

    fun canAuthenticate(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (promptShowing) return
        if (!canAuthenticate(activity)) {
            onError("No fingerprint, face or screen lock is set up on this device. Set one up in Android Settings to unlock HabitzTrackz.")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptShowing = false
                markUnlocked()
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                promptShowing = false
                onError(errString.toString())
            }

            override fun onAuthenticationFailed() {
                // Called for each rejected attempt while the prompt stays open; not terminal.
                onError("Not recognized. Try again.")
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.biometric_title))
            .setSubtitle(activity.getString(R.string.biometric_subtitle))
            // BIOMETRIC_STRONG | DEVICE_CREDENTIAL is supported on API 30+. On API 28–29 the
            // combination must be BIOMETRIC_WEAK | DEVICE_CREDENTIAL.
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .setConfirmationRequired(false)
            .build()

        promptShowing = true
        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }

    companion object {
        val ALLOWED_AUTHENTICATORS: Int =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }

        /** Lock grace options offered in Settings (seconds). 0 = lock immediately. */
        val GRACE_PERIOD_OPTIONS = listOf(0, 30, 60, 300)
        const val DEFAULT_GRACE_PERIOD_SECONDS = 30

        fun shouldRelock(backgroundedAtMs: Long, nowMs: Long, gracePeriodSeconds: Int): Boolean {
            if (nowMs < backgroundedAtMs) return true // clock anomaly (reboot) → fail closed
            return nowMs - backgroundedAtMs >= gracePeriodSeconds.coerceAtLeast(0) * 1000L
        }
    }
}
