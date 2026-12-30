package me.onvo.feature.player.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import me.onvo.core.text.Strings
import me.onvo.feature.player.R

/** The notifications of the running game: the room that goes on, and news about it. */
internal class RoomNotifications(
    private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)

    /** The names follow the language of the app, so this is done again each time. */
    private fun makeChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat
                    .Builder(ROOM_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(Strings.text("android.room.channel"))
                    .setDescription(Strings.text("android.room.channelInfo"))
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat
                    .Builder(NEWS_CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(Strings.text("android.room.newsChannel"))
                    .setDescription(Strings.text("android.room.newsChannelInfo"))
                    .build(),
            ),
        )
    }

    // The room

    fun ongoing(
        room: OngoingRoom,
        art: Bitmap?,
    ): Notification {
        makeChannels()
        val people = room.people.takeIf { it > 0 }?.let { Strings.text("player.dock.people", "count" to it) }
        val detail =
            when {
                room.roomId == null -> Strings.text("android.room.waiting")
                room.isReconnecting -> Strings.text("android.room.reconnecting")
                room.isPaused -> Strings.text("android.room.paused")
                else -> people
            }
        val builder =
            NotificationCompat
                .Builder(context, ROOM_CHANNEL)
                .setSmallIcon(R.drawable.ic_play_room)
                .setContentTitle(room.roomName ?: room.gameTitle)
                .setContentText(listOfNotNull(room.gameTitle.takeIf { room.roomName != null }, detail).joinToString(" · "))
                .setLargeIcon(art)
                .setContentIntent(openPlayer())
                .setCategory(if (room.hasVoice) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
        if (room.isPaused) {
            builder.addAction(0, Strings.text("android.room.resume"), command(RoomService.LISTEN))
        } else if (room.isMicOn != null) {
            val title = if (room.isMicOn) "android.room.mute" else "android.room.unmute"
            builder.addAction(0, Strings.text(title), command(if (room.isMicOn) RoomService.MUTE else RoomService.UNMUTE))
        }
        builder.addAction(0, Strings.text("android.room.leave"), command(RoomService.LEAVE))
        return builder.build()
    }

    private fun command(action: String): PendingIntent {
        val intent = Intent(context, RoomService::class.java).setAction(action)
        return PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Brings the app to the front with the game open. */
    private fun openPlayer(): PendingIntent = activity(requestCode = 1) { putExtra(EXTRA_EXPAND, true) }

    // News

    fun show(
        news: RoomNews,
        gameId: String,
        gameTitle: String,
        roomId: String?,
    ) {
        if (!mayNotify()) return
        makeChannels()
        val (title, text) =
            when (news) {
                is RoomNews.Request -> gameTitle to Strings.text("player.notify.request", "name" to news.name, "room" to news.room)
                is RoomNews.Admitted -> gameTitle to Strings.text("player.notify.admitted", "room" to news.room)
                is RoomNews.Ended -> gameTitle to Strings.text("player.notify.ended", "room" to news.room)
                is RoomNews.HostAway ->
                    Strings.text("player.notify.hostTitle") to Strings.text("player.notify.hostBody", "room" to news.room)
            }
        val notification =
            NotificationCompat
                .Builder(context, NEWS_CHANNEL)
                .setSmallIcon(R.drawable.ic_play_room)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setAutoCancel(true)
                .setContentIntent(openRoom(gameId, roomId))
                .build()
        try {
            manager.notify(NEWS_ID, notification)
        } catch (_: SecurityException) {
            // The permission was taken away a moment ago.
        }
    }

    fun clearNews() = manager.cancel(NEWS_ID)

    private fun mayNotify(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** The words of a push about a room, so a tap leads to it also after a new start. */
    private fun openRoom(
        gameId: String,
        roomId: String?,
    ): PendingIntent = activity(requestCode = 2) {
        // Different rooms are different intents, although the system does not compare extras.
        data = "onvo-room:$gameId/${roomId.orEmpty()}".toUri()
        putExtra("type", "system")
        putExtra("kind", if (roomId == null) "game" else "room_ready")
        putExtra("game", gameId)
        roomId?.let { putExtra("room_id", it) }
        putExtra(EXTRA_EXPAND, true)
    }

    private fun activity(
        requestCode: Int,
        edit: Intent.() -> Unit,
    ): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        // With a package, the system would start a second task next to one started from the launcher.
        launch.setPackage(null)
        launch.edit()
        return PendingIntent.getActivity(
            context,
            requestCode,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ROOM_ID = 0x0A01
        private const val NEWS_ID = 0x0A02
        private const val ROOM_CHANNEL = "play.room"
        private const val NEWS_CHANNEL = "play.news"

        /** The activity opens the running game when it finds this in its intent. */
        const val EXTRA_EXPAND = "me.onvo.play.expand"
    }
}
