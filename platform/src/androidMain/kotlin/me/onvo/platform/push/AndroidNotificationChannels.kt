package me.onvo.platform.push

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import me.onvo.platform.AppContextHolder

actual fun createNotificationChannels(): NotificationChannels = AndroidNotificationChannels()

private class AndroidNotificationChannels : NotificationChannels {
    private val context: Context? get() = AppContextHolder.applicationContext

    override fun all(): List<NotificationChannels.Channel> {
        if (Build.VERSION.SDK_INT < 26) return emptyList()
        val manager = context?.getSystemService(NotificationManager::class.java) ?: return emptyList()
        return manager.notificationChannels.map {
            val group = if (Build.VERSION.SDK_INT >= 28) it.group?.let(manager::getNotificationChannelGroup) else null
            val isBlocked = Build.VERSION.SDK_INT >= 28 && group?.isBlocked == true
            NotificationChannels.Channel(it.id, it.name.toString(), it.importance != NotificationManager.IMPORTANCE_NONE && !isBlocked)
        }
    }

    override fun open(id: String): Boolean {
        val context = context ?: return false
        if (Build.VERSION.SDK_INT < 26) return false
        val page =
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(page)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
