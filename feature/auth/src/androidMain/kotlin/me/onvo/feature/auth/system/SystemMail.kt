package me.onvo.feature.auth.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** The mail app the person chose for the phone. */
internal class SystemMail(private val context: Context) : MailApp {
    private val inbox = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    override val canOpen: Boolean
        get() = context.packageManager.queryIntentActivities(checkNotNull(inbox.selector), 0).isNotEmpty()

    override fun open() {
        try {
            context.startActivity(inbox)
        } catch (_: ActivityNotFoundException) {
            // It was removed a moment ago.
        }
    }
}
