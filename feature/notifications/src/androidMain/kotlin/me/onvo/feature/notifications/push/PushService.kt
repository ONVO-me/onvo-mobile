package me.onvo.feature.notifications.push

import android.content.Intent
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.platform.push.PushTokenChanges
import org.koin.mp.KoinPlatform

/** Pushes from Firebase. The system starts it, also when the app does not run. */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = PushTokenChanges.changed(token)

    /**
     * Firebase would show a push with words by itself while the app is in the background: in
     * English, without a face and without an answer field. Taking the words out of its keys makes
     * it hand over every push to [onMessageReceived].
     */
    override fun handleIntent(intent: Intent) {
        intent.extras?.let { fields ->
            fields.getString("gcm.n.title")?.let { intent.putExtra(PushMessage.TITLE, it) }
            fields.getString("gcm.n.body")?.let { intent.putExtra(PushMessage.BODY, it) }
            fields.keySet().filter { it.startsWith("gcm.n.") || it.startsWith("gcm.notification.") }.forEach(intent::removeExtra)
        }
        super.handleIntent(intent)
    }

    /** Runs on a thread of Firebase, which keeps the process awake until this returns. */
    override fun onMessageReceived(message: RemoteMessage) {
        val receiver = KoinPlatform.getKoinOrNull()?.getOrNull<PushReceiver>() ?: return
        try {
            runBlocking { withTimeoutOrNull(LIMIT) { receiver.receive(message.data) } }
        } catch (_: Throwable) {
            // Never crash FirebaseMessagingService on transient push-handling faults.
        }
    }

    private companion object {
        /** The system ends the work after twenty seconds. */
        val LIMIT = 18.seconds
    }
}
