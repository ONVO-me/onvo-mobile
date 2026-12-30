package me.onvo.feature.notifications.push

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.text.Strings
import me.onvo.domain.chats.ChatID
import org.koin.mp.KoinPlatform

/** The buttons of a chat alert, which work without opening the app. */
class AlertActions : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val chat = intent.getStringExtra(TAG)?.let(AlertTags::chat) ?: return
        val answers = KoinPlatform.getKoinOrNull()?.getOrNull<AlertAnswers>() ?: return
        val account = intent.getStringExtra(ACCOUNT)
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(TEXT)?.toString()
        val pending = goAsync()
        // The chats live on the main thread. Bound execution below Android's 10s goAsync() ANR window.
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeoutOrNull(8_500L) {
                    when (intent.action) {
                        REPLY -> answers.reply(chat, account, text.orEmpty())
                        READ -> answers.markRead(chat, account)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Best-effort notification quick-action; never crash the receiver process.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val REPLY = "me.onvo.action.ALERT_REPLY"
        private const val READ = "me.onvo.action.ALERT_READ"
        private const val TAG = "tag"
        private const val ACCOUNT = "account"
        private const val TEXT = "text"

        internal fun reply(
            context: Context,
            chat: ChatID,
            account: String?,
        ): NotificationCompat.Action {
            // The system writes the answer into this one, so it can not be immutable.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            return NotificationCompat.Action
                .Builder(null, Strings.text("push.chat.reply"), pending(context, REPLY, chat, account, mutable))
                .addRemoteInput(RemoteInput.Builder(TEXT).setLabel(Strings.text("push.chat.replyHint")).build())
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setAllowGeneratedReplies(true)
                .setShowsUserInterface(false)
                .build()
        }

        internal fun markRead(
            context: Context,
            chat: ChatID,
            account: String?,
        ): NotificationCompat.Action = NotificationCompat.Action
            .Builder(null, Strings.text("alerts.markRead"), pending(context, READ, chat, account, PendingIntent.FLAG_IMMUTABLE))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        private fun pending(
            context: Context,
            action: String,
            chat: ChatID,
            account: String?,
            flags: Int,
        ): PendingIntent {
            val tag = AlertTags.of(chat)
            val intent =
                Intent(context, AlertActions::class.java)
                    .setAction(action)
                    .putExtra(TAG, tag)
                    .putExtra(ACCOUNT, account)
            return PendingIntent.getBroadcast(context, tag.hashCode(), intent, flags or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
