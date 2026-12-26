package me.onvo.platform.music

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import me.onvo.platform.R

/**
 * Holds the player, so that music survives the screen. Media3 shows the notification and keeps the
 * service in the foreground only while something plays.
 */
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_music_note) },
        )
        val player =
            ExoPlayer
                .Builder(this)
                // The player asks for the audio focus, and pauses for calls, videos and other apps.
                .setAudioAttributes(attributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
        val builder = MediaSession.Builder(this, player).setCallback(Requests())
        openApp()?.let(builder::setSessionActivity)
        session = builder.build()
    }

    /** Only this app and the system may control the music. */
    @OptIn(UnstableApi::class)
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf { controllerInfo.packageName == packageName || controllerInfo.isTrusted }

    /** Whoever swipes the app away is done with it. */
    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) = pauseAllPlayersAndStopSelf()

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun openApp(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let {
        PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private class Requests : MediaSession.Callback {
        /** Addresses do not travel with the items, only in the metadata of the request. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems
                .mapNotNull { item ->
                    item.requestMetadata.mediaUri
                        ?.takeIf(::isSafe)
                        ?.let { item.buildUpon().setUri(it).build() }
                }.toMutableList(),
        )

        private fun isSafe(uri: Uri) = uri.scheme == "https"
    }

    private companion object {
        val attributes: AudioAttributes =
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
    }
}
