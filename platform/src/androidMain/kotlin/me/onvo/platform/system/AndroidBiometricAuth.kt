package me.onvo.platform.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.RequiresApi
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.AppContextHolder

/** The screen lock of the phone. Any way that unlocks the phone counts. */
class AndroidBiometricAuth : BiometricAuth {
    private fun keyguard(): KeyguardManager? =
        AppContextHolder.applicationContext?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    override suspend fun canAuthenticate(): Boolean = keyguard()?.isDeviceSecure == true

    override suspend fun authenticate(reason: String): BiometricResult =
        withContext(Dispatchers.Main.immediate) {
            val keyguard = keyguard()?.takeIf { it.isDeviceSecure } ?: return@withContext BiometricResult.NotAvailable
            val activity =
                AndroidActivityHolder.current() as? ComponentActivity ?: return@withContext BiometricResult.Failed("no activity")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) prompt(activity, reason) else confirm(activity, keyguard, reason)
        }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun prompt(
        activity: Activity,
        reason: String,
    ): BiometricResult =
        suspendCancellableCoroutine { waiting ->
            val signal = CancellationSignal()
            waiting.invokeOnCancellation { signal.cancel() }
            BiometricPrompt
                .Builder(activity)
                .setTitle(reason)
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
                .authenticate(
                    signal,
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            if (waiting.isActive) waiting.resume(BiometricResult.Success)
                        }

                        override fun onAuthenticationError(
                            code: Int,
                            message: CharSequence?,
                        ) {
                            if (!waiting.isActive) return
                            waiting.resume(
                                when (code) {
                                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                                    BiometricPrompt.BIOMETRIC_ERROR_CANCELED,
                                    -> BiometricResult.UserCancelled
                                    else -> BiometricResult.Failed(message?.toString().orEmpty())
                                },
                            )
                        }
                    },
                )
        }

    /** Before Android 11 only the page of the lock screen itself takes every kind of lock. */
    @Suppress("DEPRECATION")
    private suspend fun confirm(
        activity: ComponentActivity,
        keyguard: KeyguardManager,
        reason: String,
    ): BiometricResult {
        val question = keyguard.createConfirmDeviceCredentialIntent(reason, null) ?: return BiometricResult.NotAvailable
        return suspendCancellableCoroutine { waiting ->
            lateinit var launcher: ActivityResultLauncher<android.content.Intent>
            launcher =
                activity.activityResultRegistry.register("onvo_owner_${SystemClock.elapsedRealtimeNanos()}", StartActivityForResult()) {
                    launcher.unregister()
                    if (waiting.isActive) {
                        waiting.resume(
                            if (it.resultCode == Activity.RESULT_OK) BiometricResult.Success else BiometricResult.UserCancelled,
                        )
                    }
                }
            waiting.invokeOnCancellation { launcher.unregister() }
            launcher.launch(question)
        }
    }
}
