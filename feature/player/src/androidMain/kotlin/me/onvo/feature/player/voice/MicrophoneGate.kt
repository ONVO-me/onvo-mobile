package me.onvo.feature.player.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred

/**
 * Asks for the microphone at the first tap on it. The notification of the room comes with the
 * same question, because it is what shows an open microphone outside the app.
 *
 * It belongs to the main thread. [PlayerWindow][me.onvo.feature.player.host.PlayerWindow] lends it
 * the activity.
 */
class MicrophoneGate(
    private val context: Context,
) : MicrophonePermission {
    private var ask: ((Array<String>) -> Unit)? = null
    private var answer: CompletableDeferred<Unit>? = null

    private val isGranted: Boolean get() = has(Manifest.permission.RECORD_AUDIO)

    private fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    override suspend fun request(): Boolean {
        if (isGranted) return true
        // Outside the app nobody can be asked.
        val ask = ask ?: return false
        val waiting = answer
        if (waiting != null) {
            waiting.await()
            return isGranted
        }
        val answer = CompletableDeferred<Unit>()
        this.answer = answer
        try {
            val notifications = Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)
            ask(
                listOfNotNull(
                    Manifest.permission.RECORD_AUDIO,
                    if (notifications) Manifest.permission.POST_NOTIFICATIONS else null,
                ).toTypedArray(),
            )
            answer.await()
        } finally {
            if (this.answer === answer) this.answer = null
        }
        return isGranted
    }

    internal fun answered() {
        answer?.complete(Unit)
    }

    internal fun open(ask: (Array<String>) -> Unit) {
        this.ask = ask
    }

    internal fun close(ask: (Array<String>) -> Unit) {
        if (this.ask !== ask) return
        this.ask = null
        // The question went away with its activity.
        answer?.complete(Unit)
    }
}
