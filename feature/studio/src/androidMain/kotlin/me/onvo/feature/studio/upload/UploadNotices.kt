package me.onvo.feature.studio.upload

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import me.onvo.core.text.Strings
import me.onvo.domain.games.GameAddress
import me.onvo.upload.GameUpload
import me.onvo.upload.GameUpload.Phase
import me.onvo.upload.UploadLimits

/** The notifications of an upload. */
internal class UploadNotices(
    private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    val isAppInFront: Boolean
        get() {
            val state = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(state)
            return state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, Strings.text("studio.android.channel"), NotificationManager.IMPORTANCE_LOW)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    fun show(upload: GameUpload) {
        if (mayNotify()) manager.notify(RUNNING, running(upload))
    }

    fun running(upload: GameUpload?): Notification {
        val phase = upload?.phase
        val text =
            when {
                upload?.rest != null -> Strings.text("studio.upload.paused")
                phase is Phase.Sending -> Strings.text("studio.upload.step.send")
                phase == Phase.Verifying -> Strings.text("studio.upload.verifying")
                else -> Strings.text("studio.upload.preparing")
            }
        val isOpenEnded = phase !is Phase.Sending || upload.rest != null
        val stop =
            PendingIntent.getService(
                context,
                0,
                Intent(context, UploadService::class.java).setAction(UploadService.STOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return builder()
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(upload?.let { Strings.text("studio.android.capsule.sending", "title" to it.title) } ?: text)
            .setContentText(text)
            .setProgress(100, ((upload?.progress ?: 0f) * 100).toInt(), isOpenEnded)
            .setContentIntent(open("studio", RUNNING))
            .addAction(
                Notification.Action
                    .Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                        Strings.text("studio.upload.cancel.confirm"),
                        stop,
                    ).build(),
            ).setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    fun ended(upload: GameUpload) {
        if (!mayNotify()) return
        val phase = upload.phase
        val (title, text) =
            when (phase) {
                is Phase.Done -> "studio.android.notice.done" to Strings.text("studio.android.notice.done.body", "version" to phase.version)
                is Phase.Failed -> {
                    val limit = Strings.text("studio.upload.size.mib", "count" to (UploadLimits.BYTES shr 20))
                    "studio.android.notice.failed" to Strings.text(phase.textKey, "size" to limit)
                }
                else -> return
            }
        val notice =
            builder()
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentTitle(Strings.text(title, "title" to upload.title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open(if (phase is Phase.Done) "my-games/${upload.project}" else "studio", ENDED))
                .setAutoCancel(true)
                .build()
        manager.notify(ENDED, notice)
    }

    /** The app reads the address like any other link of ONVO. */
    private fun open(
        path: String,
        code: Int,
    ): PendingIntent {
        val address =
            Uri
                .parse(GameAddress.SITE)
                .buildUpon()
                .appendEncodedPath(path)
                .build()
        val intent =
            (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent())
                .setAction(Intent.ACTION_VIEW)
                .setData(address)
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @Suppress("DEPRECATION")
    private fun builder() = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else Notification.Builder(context)

    private fun mayNotify() = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val RUNNING = 4107
        const val ENDED = 4108
        private const val CHANNEL = "onvo_uploads"
    }
}
