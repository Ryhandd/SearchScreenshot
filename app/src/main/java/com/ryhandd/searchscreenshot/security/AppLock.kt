package com.ryhandd.searchscreenshot.security

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.edit
import com.ryhandd.searchscreenshot.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Optional lock with the phone's own fingerprint, face or PIN. Off until the user turns it on. */
class AppLock(private val context: Context) {

    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    // A new process knows nothing of the last one, so it always starts locked.
    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** How long the app may be left without locking, in seconds. */
    private val _delay = MutableStateFlow(prefs.getInt(DELAY, 0))
    val delay: StateFlow<Int> = _delay.asStateFlow()

    /** When the app was left, in milliseconds since the phone was started. The clock of the phone can be changed, this cannot. */
    private var leftAt: Long? = null

    /** False when the phone has no screen lock at all, so there is nothing to check against. */
    val available: Boolean
        get() = context.getSystemService(BiometricManager::class.java).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    /** The app is out of sight now. */
    fun left() {
        leftAt = SystemClock.elapsedRealtime()
        if (_delay.value == 0) lockIfOverdue()
    }

    /** The app is about to be seen again. */
    fun returned() {
        lockIfOverdue()
        leftAt = null
    }

    private fun lockIfOverdue() {
        val since = leftAt ?: return
        if (_enabled.value && SystemClock.elapsedRealtime() - since >= _delay.value * 1000L) _locked.value = true
    }

    fun setDelay(seconds: Int) {
        prefs.edit { putInt(DELAY, seconds) }
        _delay.value = seconds
    }

    /** Asks for the fingerprint, then opens the app. */
    fun unlock(activity: Activity) = ask(activity, R.string.lock_prompt_open) { _locked.value = false }

    /** Turning the lock on or off needs the fingerprint too, otherwise anyone holding the phone could do it. */
    fun setEnabled(activity: Activity, on: Boolean) =
        ask(activity, if (on) R.string.lock_prompt_on else R.string.lock_prompt_off) {
            prefs.edit { putBoolean(KEY, on) }
            _enabled.value = on
            _locked.value = false
        }

    private fun ask(activity: Activity, title: Int, onSuccess: () -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }
        BiometricPrompt.Builder(activity)
            .setTitle(activity.getString(title))
            .setAllowedAuthenticators(ALLOWED)
            .setConfirmationRequired(false)
            .build()
            .authenticate(CancellationSignal(), activity.mainExecutor, callback)
    }

    companion object {
        /** What can be chosen for [delay]. */
        val DELAYS = listOf(0, 60, 5 * 60, 15 * 60)

        private const val KEY = "enabled"
        private const val DELAY = "delay"
        private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }
}
