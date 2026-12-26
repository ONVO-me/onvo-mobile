package me.onvo.feature.auth.system

import android.app.Activity
import android.credentials.CreateCredentialException
import android.credentials.CreateCredentialRequest
import android.credentials.CreateCredentialResponse
import android.credentials.Credential
import android.credentials.CredentialManager
import android.credentials.CredentialOption
import android.credentials.GetCredentialException
import android.credentials.GetCredentialRequest
import android.credentials.GetCredentialResponse
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import me.onvo.platform.system.AndroidActivityHolder

/**
 * Credential Manager of Android 14 and newer, straight from the system. Our API knows no passkeys,
 * so it is only asked for passwords.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class SystemPasswords(context: Context) : SavedPasswords {
    private val manager: CredentialManager? = context.getSystemService(CredentialManager::class.java)
    override val asksItself: Boolean get() = manager != null

    override suspend fun ask(): SavedLogin? {
        val manager = manager ?: return null
        val activity = AndroidActivityHolder.current() ?: return null
        val option = CredentialOption.Builder(Credential.TYPE_PASSWORD_CREDENTIAL, Bundle(), Bundle()).build()
        val request = GetCredentialRequest.Builder(Bundle()).addCredentialOption(option).build()
        return suspendCancellableCoroutine { waiting ->
            val stop = CancellationSignal()
            waiting.invokeOnCancellation { stop.cancel() }
            manager.getCredential(
                activity,
                request,
                stop,
                activity.mainExecutor,
                object : OutcomeReceiver<GetCredentialResponse, GetCredentialException> {
                    override fun onResult(result: GetCredentialResponse) = waiting.resume(read(result.credential))

                    // Nothing saved, or the person wants to type. Both go on the same way.
                    override fun onError(error: GetCredentialException) = waiting.resume(null)
                },
            )
        }
    }

    private fun read(credential: Credential): SavedLogin? {
        if (credential.type != Credential.TYPE_PASSWORD_CREDENTIAL) return null
        val name = credential.data.getString(NAME) ?: return null
        val password = credential.data.getString(PASSWORD) ?: return null
        return SavedLogin(name, password)
    }

    override fun offer(identifier: String, password: String) {
        val manager = manager ?: return
        // The question belongs to the window, not to the sheet that is about to close.
        val activity: Activity = AndroidActivityHolder.current() ?: return
        val login = Bundle().apply {
            putString(NAME, identifier)
            putString(PASSWORD, password)
            putBundle(DISPLAY, Bundle().apply { putCharSequence(DISPLAY_NAME, identifier) })
        }
        val request = CreateCredentialRequest.Builder(Credential.TYPE_PASSWORD_CREDENTIAL, login, Bundle())
            .setAlwaysSendAppInfoToProvider(true)
            .build()
        manager.createCredential(
            activity,
            request,
            CancellationSignal(),
            activity.mainExecutor,
            object : OutcomeReceiver<CreateCredentialResponse, CreateCredentialException> {
                override fun onResult(result: CreateCredentialResponse) = Unit

                // Saving is an offer. The person is signed in either way.
                override fun onError(error: CreateCredentialException) = Unit
            },
        )
    }

    /** The names that password managers read, the same as in `androidx.credentials`. */
    private companion object {
        const val NAME = "androidx.credentials.BUNDLE_KEY_ID"
        const val PASSWORD = "androidx.credentials.BUNDLE_KEY_PASSWORD"
        const val DISPLAY = "androidx.credentials.BUNDLE_KEY_REQUEST_DISPLAY_INFO"
        const val DISPLAY_NAME = "androidx.credentials.BUNDLE_KEY_USER_ID"
    }
}
