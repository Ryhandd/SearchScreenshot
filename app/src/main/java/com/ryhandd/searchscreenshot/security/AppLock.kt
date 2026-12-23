package com.ryhandd.searchscreenshot.security

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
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

    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** False when the phone has no screen lock at all, so there is nothing to check against. */
    val available: Boolean
        get() = context.getSystemService(BiometricManager::class.java).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    fun lockNow() {
        if (_enabled.value) _locked.value = true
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

    private companion object {
        const val KEY = "enabled"
        const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }
}
