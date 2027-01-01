package me.onvo.feature.player.service

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.feature.player.session.AppState

/** What a running game needs from Android. There is one, and it belongs to the main thread. */
class AndroidPlaySystem(
    context: Context,
) : PlaySystem {
    /** What [RoomService] shows. */
    data class Ongoing(
        val room: OngoingRoom,
        val kind: ServiceKind,
    )

    private val context = context.applicationContext
    private val notifications = RoomNotifications(this.context)
    private val connectivity = ContextCompat.getSystemService(context, ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    override var commands = RoomCommands()

    override val appState = MutableStateFlow(AppState.Background)
    override val isOnline = MutableStateFlow(true)
    override val networkChanges = signal()
    override val memoryPressure = signal()
    override val taskRemoved = signal()

    private val shown = MutableStateFlow<Ongoing?>(null)
    val ongoing: StateFlow<Ongoing?> = shown
    private var room: OngoingRoom? = null

    /** The few minutes without voice are used up. They come back with the player. */
    private var isTimeUp = false
    private var isMicRefused = false

    @Volatile private var isUnmetered = false
    private var isValidated = false
    private var network: Network? = null

    init {
        followApp()
        followNetwork()
        followMemory()
    }

    private fun signal() = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    // App

    private fun followApp() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(
            LifecycleEventObserver { source, _ ->
                val state = source.lifecycle.currentState
                appState.value =
                    when {
                        state.isAtLeast(Lifecycle.State.RESUMED) -> AppState.Active
                        state.isAtLeast(Lifecycle.State.STARTED) -> AppState.Inactive
                        else -> AppState.Background
                    }
                if (appState.value == AppState.Active) {
                    isTimeUp = false
                    isMicRefused = false
                }
                update()
            },
        )
    }

    private fun followMemory() {
        context.registerComponentCallbacks(
            object : ComponentCallbacks2 {
                override fun onConfigurationChanged(newConfig: Configuration) = Unit

                @Deprecated("Android calls it in place of the newer one when memory is very low")
                override fun onLowMemory() {
                    memoryPressure.tryEmit(Unit)
                }

                override fun onTrimMemory(level: Int) {
                    // Leaving the screen alone is no reason. Everything else is.
                    @Suppress("DEPRECATION")
                    val isLow = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
                    if (isLow) memoryPressure.tryEmit(Unit)
                }
            },
        )
    }

    // Network

    private fun followNetwork() {
        val connectivity = connectivity ?: return
        isOnline.value = connectivity.activeNetwork != null
        network = connectivity.activeNetwork
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    main.post { available(network) }
                }

                override fun onLost(network: Network) {
                    main.post { lost(network) }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    isUnmetered = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    main.post { validatedChanged(network, validated) }
                }
            }
        try {
            connectivity.registerDefaultNetworkCallback(callback)
        } catch (_: RuntimeException) {
            // The system allows a hundred of them. Without one, connections find out by themselves.
        }
    }

    private fun available(new: Network) {
        val isNew = network != new || !isOnline.value
        network = new
        isOnline.value = true
        if (isNew) {
            isValidated = false
            networkChanges.tryEmit(Unit)
        }
    }

    private fun validatedChanged(
        changed: Network,
        validated: Boolean,
    ) {
        if (network != changed) return
        val becameValidated = validated && !isValidated
        isValidated = validated
        if (becameValidated) networkChanges.tryEmit(Unit)
    }

    private fun lost(old: Network) {
        if (network != old) return
        network = null
        isValidated = false
        isOnline.value = false
        // Wake any active room connection immediately so a dead socket probes and enters
        // Reconnecting within 2s instead of waiting for the idle TCP keepalive window.
        networkChanges.tryEmit(Unit)
    }

    override val allowsPrefetch: Boolean
        get() {
            val power = ContextCompat.getSystemService(context, PowerManager::class.java)
            return isUnmetered && isOnline.value && power?.isPowerSaveMode != true
        }

    override val isScreenReaderOn: Boolean
        get() = ContextCompat.getSystemService(context, AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    // The room outside the app

    override fun showRoom(room: OngoingRoom?) {
        if (room == this.room) return
        this.room = room
        update()
    }

    private fun update() {
        val room = room
        var kind = serviceKind(room, isInBackground = appState.value == AppState.Background)
        if (kind == ServiceKind.Microphone && isMicRefused) kind = ServiceKind.Voice
        val plan = if (room == null || kind == null || (kind == ServiceKind.Glance && isTimeUp)) null else Ongoing(room, kind)
        val wasRunning = shown.value != null
        shown.value = plan
        if (plan != null && !wasRunning && !RoomService.start(context)) shown.value = null
    }

    /** The service could not take this kind. The microphone goes on only where the system lets it. */
    internal fun refused(kind: ServiceKind) {
        if (kind != ServiceKind.Microphone || isMicRefused) return
        isMicRefused = true
        commands.onMic(false)
        update()
    }

    /** A room without voice may not go on any longer. Its host should know. */
    internal fun timeIsUp() {
        val plan = shown.value ?: return
        if (plan.kind != ServiceKind.Glance || isTimeUp) return
        isTimeUp = true
        val room = plan.room
        val name = room.roomName
        if (room.isHost && name != null) tell(RoomNews.HostAway(name), room.gameId, room.gameTitle, room.roomId)
        update()
    }

    internal fun taskWasRemoved() {
        taskRemoved.tryEmit(Unit)
    }

    override fun tell(
        news: RoomNews,
        gameId: String,
        gameTitle: String,
        roomId: String?,
    ) = notifications.show(news, gameId, gameTitle, roomId)

    override fun clearNews() = notifications.clearNews()

    internal suspend fun loadArt(url: String): Bitmap? {
        val request =
            ImageRequest
                .Builder(context)
                .data(url)
                .size(ART_SIZE)
                .precision(Precision.INEXACT)
                .allowHardware(false)
                .build()
        return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    override fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        /** Pixels. The system shows it at 64 dp at most. */
        const val ART_SIZE = 256
    }
}
