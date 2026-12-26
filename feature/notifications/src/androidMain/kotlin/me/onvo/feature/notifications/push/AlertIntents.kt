package me.onvo.feature.notifications.push

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.os.bundleOf
import me.onvo.platform.push.PUSH_TAP_ACTION
import me.onvo.platform.push.PUSH_TAP_EXTRA

/** Ways from an alert into the app. */
internal class AlertIntents(
    private val context: Context,
) {
    /** Opens what the push is about. The app checks the payload again when it arrives. */
    fun open(payload: Map<String, String>): Intent? = launcher()
        ?.setAction(PUSH_TAP_ACTION)
        ?.putExtra(PUSH_TAP_EXTRA, bundleOf(*payload.toList().toTypedArray()))

    fun tap(plan: AlertPlan): PendingIntent? = open(plan.payload)?.let { pending(plan.tag, it) }

    /** Shows the room. Joining it stays a tap of the person. */
    fun join(
        tag: String,
        url: String,
    ): PendingIntent? = launcher()?.setAction(Intent.ACTION_VIEW)?.setData(Uri.parse(url))?.let { pending("$tag:join", it) }

    private fun launcher(): Intent? = context.packageManager
        .getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun pending(
        name: String,
        intent: Intent,
    ): PendingIntent =
        PendingIntent.getActivity(context, name.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
