package me.onvo.platform.system

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import kotlin.time.Duration
import me.onvo.platform.AppContextHolder

class AndroidClipboard : Clipboard {
    private val handler = Handler(Looper.getMainLooper())

    private fun manager(): ClipboardManager? =
        AppContextHolder.applicationContext?.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    override fun copy(text: String) {
        handler.removeCallbacksAndMessages(null)
        manager()?.setPrimaryClip(ClipData.newPlainText("ONVO", text))
    }

    override fun copySecret(
        text: String,
        lifetime: Duration,
    ) {
        val manager = manager() ?: return
        val clip = ClipData.newPlainText(SECRET_LABEL, text)
        clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        manager.setPrimaryClip(clip)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ forget(manager) }, lifetime.inWholeMilliseconds.coerceAtLeast(0))
    }

    private fun forget(manager: ClipboardManager) {
        // In the background the system does not say what is on the clipboard. Then it stays, because
        // it may be something else by now, and the secret has stopped working anyway.
        if (manager.primaryClipDescription?.label != SECRET_LABEL) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.clearPrimaryClip()
        } else {
            manager.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }

    override fun paste(): String? =
        manager()
            ?.primaryClip
            ?.getItemAt(0)
            ?.text
            ?.toString()

    private companion object {
        const val SECRET_LABEL = "ONVO link"

        /** The constant of Android 13. Older versions ignore it. */
        val SENSITIVE =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
    }
}
