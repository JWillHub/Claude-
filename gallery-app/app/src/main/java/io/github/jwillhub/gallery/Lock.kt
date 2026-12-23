package io.github.jwillhub.gallery

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Fingerprint (or the phone's PIN/pattern as a backup) before Hidden opens. */
object Lock {
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun ask(activity: FragmentActivity, title: String, onOk: () -> Unit) {
        val can = BiometricManager.from(activity).canAuthenticate(AUTH)
        if (can == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            // No screen lock on the phone at all, so there's nothing to check against
            onOk()
            return
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Use your fingerprint")
            .setAllowedAuthenticators(AUTH)
            .build()
        try { prompt.authenticate(info) } catch (_: Exception) {}
    }
}
