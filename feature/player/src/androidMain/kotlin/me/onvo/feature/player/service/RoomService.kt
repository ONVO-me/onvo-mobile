package me.onvo.feature.player.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Keeps the process of the app running while a room goes on without it, and says so.
 *
 * It holds nothing of the room. [AndroidPlaySystem] decides whether it runs and what it shows; it
 * ends as soon as there is nothing to show.
 */
class RoomService : Service() {
    private val system: AndroidPlaySystem by inject()
    private val notifications by lazy { RoomNotifications(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var art: Pair<String, Bitmap?>? = null
    private var kind: ServiceKind? = null
    private var lock: PowerManager.WakeLock? = null
    private var limit: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            system.ongoing.collectLatest { plan ->
                if (plan != null) show(plan) else stop()
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        // The system wants to see the notification of every start, also when the reason is gone.
        val plan = system.ongoing.value
        if (plan != null) goForeground(plan) else stop()
        when (intent?.action) {
            MUTE -> system.commands.onMic(false)
            UNMUTE -> system.commands.onMic(true)
            LISTEN -> system.commands.onListen()
            LEAVE -> system.commands.onLeave()
        }
        // After a crash there is no room to go back to without the player.
        return START_NOT_STICKY
    }

    private suspend fun show(plan: AndroidPlaySystem.Ongoing) {
        goForeground(plan)
        val url = plan.room.artUrl ?: return
        if (art?.first == url) return
        art = url to system.loadArt(url)
        goForeground(plan)
    }

    private fun goForeground(plan: AndroidPlaySystem.Ongoing) {
        val picture = art?.takeIf { it.first == plan.room.artUrl }?.second
        val notification = notifications.ongoing(plan.room, picture)
        try {
            ServiceCompat.startForeground(this, RoomNotifications.ROOM_ID, notification, type(plan.kind))
        } catch (error: RuntimeException) {
            // The system does not allow this kind right now, for example a microphone from the background.
            system.refused(plan.kind)
            if (kind == null) stop()
            return
        }
        changeKind(plan.kind)
    }

    private fun changeKind(new: ServiceKind) {
        if (kind == new) return
        kind = new
        limit?.cancel()
        if (new == ServiceKind.Glance) {
            release()
            // Android 14 gives such a service three minutes. Older ones would not stop it at all.
            limit =
                scope.launch {
                    delay(GLANCE)
                    system.timeIsUp()
                }
        } else {
            hold()
        }
    }

    private fun type(kind: ServiceKind): Int = when {
        Build.VERSION.SDK_INT < 29 -> 0
        kind == ServiceKind.Glance ->
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        kind == ServiceKind.Microphone && Build.VERSION.SDK_INT >= 30 ->
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
    }

    /** The socket of the room has to answer in time, also with the screen off. */
    private fun hold() {
        if (lock?.isHeld == true) return
        val lock = ContextCompat.getSystemService(this, PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "onvo:room")
        lock?.setReferenceCounted(false)
        lock?.acquire(LONGEST_ROOM.inWholeMilliseconds)
        this.lock = lock
    }

    private fun release() {
        lock?.takeIf { it.isHeld }?.release()
        lock = null
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 14: the time of a [ServiceKind.Glance] is over. */
    override fun onTimeout(startId: Int) = system.timeIsUp()

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) = system.timeIsUp()

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        system.taskWasRemoved()
    }

    override fun onDestroy() {
        release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val MUTE = "me.onvo.play.MUTE"
        const val UNMUTE = "me.onvo.play.UNMUTE"
        const val LISTEN = "me.onvo.play.LISTEN"
        const val LEAVE = "me.onvo.play.LEAVE"
        private val GLANCE = 2.minutes + 45.seconds

        /** Only a net under the release above. */
        private val LONGEST_ROOM = (12 * 60).minutes

        /** False when the system does not allow it right now. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, RoomService::class.java))
            true
        } catch (_: IllegalStateException) {
            // From the background, on Android 12 and later.
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
