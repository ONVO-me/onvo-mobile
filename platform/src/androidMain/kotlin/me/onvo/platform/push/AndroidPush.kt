package me.onvo.platform.push

import android.content.Intent
import android.os.BaseBundle
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import me.onvo.platform.AppContextHolder

/** Tokens that Firebase replaced. The messaging service puts them in. */
object PushTokenChanges {
    // Replayed, because the service can run before anybody collects.
    internal val flow = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 4)

    fun changed(token: String) {
        flow.tryEmit(token)
    }
}

/**
 * Firebase starts by itself when the build has its keys, either from `google-services.json` or
 * from the `onvo.firebase.*` Gradle properties. Without them there is no app object, and asking
 * for the messaging service would throw.
 */
private class FirebaseTokens : PushTokenProvider {
    override val isConfigured: Boolean
        get() = AppContextHolder.peek()?.let { FirebaseApp.getApps(it).isNotEmpty() } == true

    override suspend fun currentToken(): String? = asking {
        // Off in the manifest, so that Google hears of this phone only once somebody signs in.
        FirebaseMessaging
            .getInstance()
            .apply { isAutoInitEnabled = true }
            .token
            .await()
    }

    override fun tokenStream(): Flow<String?> = flow {
        emit(currentToken())
        emitAll(PushTokenChanges.flow)
    }

    override suspend fun forget(): Boolean {
        if (!isConfigured) return true
        return asking {
            FirebaseMessaging
                .getInstance()
                .apply { isAutoInitEnabled = false }
                .deleteToken()
                .await()
            true
        } ?: false
    }

    /** Null without keys, without Google Play services and without a network. */
    private suspend fun <T> asking(call: suspend () -> T): T? {
        if (!isConfigured) return null
        return try {
            call()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

actual class PushTokenProviderFactory {
    actual fun create(): PushTokenProvider = FirebaseTokens()
}

/** Marks the start of the app by a tapped notification, and holds the `data` of its push. */
const val PUSH_TAP_ACTION = "me.onvo.action.PUSH_TAP"
const val PUSH_TAP_EXTRA = "onvo.push"

/** Returns true when [intent] is a tap. Call it from `onCreate` without a saved state and from `onNewIntent`. */
fun handleNotificationTap(intent: Intent?): Boolean {
    if (intent?.action != PUSH_TAP_ACTION) return false
    // A shortcut comes back from the system with another kind of bundle than a notification.
    @Suppress("DEPRECATION")
    val fields = intent.extras?.get(PUSH_TAP_EXTRA) as? BaseBundle ?: return false
    PushTaps.tapped(fields.keySet().mapNotNull { key -> fields.getString(key)?.let { key to it } }.toMap())
    // The system keeps the intent of a task and would hand it out again.
    intent.action = Intent.ACTION_MAIN
    intent.removeExtra(PUSH_TAP_EXTRA)
    return true
}
