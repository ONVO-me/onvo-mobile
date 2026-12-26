package me.onvo.feature.player.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The audio of the phone while a room has voice.
 *
 * Voices play like the sound of the game, in the same volume and through the same output, so the
 * system's own output switcher works for both. The phone goes into its call mode for one reason
 * only: the microphone of Bluetooth headphones does not work without. After that it stays for a
 * moment, because every change interrupts the sound.
 *
 * Everything happens on the main thread.
 */
internal class RoomAudio(
    context: Context,
    private val scope: CoroutineScope,
    private val onEvent: (Event) -> Unit,
) {
    sealed interface Event {
        data object Interrupted : Event

        data class Resumed(
            val after: Duration,
        ) : Event

        data class Output(
            val output: AudioOutput,
        ) : Event
    }

    private val manager = ContextCompat.getSystemService(context, AudioManager::class.java)
    private val calls = CallWatch(SystemClock::elapsedRealtime)
    private val main = Handler(Looper.getMainLooper())
    private var isActive = false
    private var isSpeaking = false

    /** This app has put the phone into its call mode. */
    private var isInCallMode = false
    private var output: AudioOutput? = null
    private var watching: Job? = null
    private var resting: Job? = null
    private var focus: AudioFocusRequest? = null

    val isInterrupted: Boolean get() = calls.isInterrupted

    private val devices =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = devicesChanged()

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devicesChanged()
        }

    fun start() {
        val manager = manager ?: return
        if (isActive) return
        isActive = true
        calls.reset()
        manager.registerAudioDeviceCallback(devices, main)
        watching =
            scope.launch {
                // Listeners for the mode exist since Android 12 only, and the question costs nothing.
                while (true) {
                    checkMode()
                    delay(MODE_INTERVAL)
                }
            }
        devicesChanged()
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        isSpeaking = false
        watching?.cancel()
        resting?.cancel()
        leaveCallMode()
        dropFocus()
        manager?.unregisterAudioDeviceCallback(devices)
        output = null
    }

    /** The microphone opens or has closed. */
    fun setSpeaking(isSpeaking: Boolean) {
        if (!isActive || this.isSpeaking == isSpeaking) return
        this.isSpeaking = isSpeaking
        resting?.cancel()
        if (isSpeaking) {
            takeFocus()
            updateCallMode()
        } else {
            dropFocus()
            // Somebody who talks in turns should not hear the headphones switch every time.
            resting =
                scope.launch {
                    delay(CALL_MODE_REST)
                    leaveCallMode()
                }
        }
    }

    // Interruptions

    private fun checkMode() {
        val mode = manager?.mode ?: return
        val isOurs = isInCallMode && mode == AudioManager.MODE_IN_COMMUNICATION
        val state = if (mode == AudioManager.MODE_NORMAL || isOurs) CallWatch.Mode.Free else CallWatch.Mode.Call
        when (val change = calls.follow(state)) {
            CallWatch.Change.Interrupted -> {
                // The mode belongs to the call now.
                isInCallMode = false
                onEvent(Event.Interrupted)
            }
            is CallWatch.Change.Resumed -> {
                onEvent(Event.Resumed(change.afterMillis.milliseconds))
                if (isSpeaking) updateCallMode()
            }
            null -> Unit
        }
    }

    // Other sounds

    /** Music of another app gets quieter while the player talks. */
    private fun takeFocus() {
        val manager = manager ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            val request =
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(playback)
                    .setOnAudioFocusChangeListener({}, main)
                    .build()
            focus = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(oldFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        }
    }

    private fun dropFocus() {
        val manager = manager ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            focus?.let(manager::abandonAudioFocusRequest)
            focus = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(oldFocusListener)
        }
    }

    private val oldFocusListener = AudioManager.OnAudioFocusChangeListener { }

    // Outputs

    private fun devicesChanged() {
        if (!isActive) return
        val outputs = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val current = outputs.mapNotNull(::describe).current()
        if (current == output) return
        output = current
        onEvent(Event.Output(current))
        if (isSpeaking) updateCallMode()
    }

    /** Null for outputs that voices never use. */
    private fun describe(device: AudioDeviceInfo): AudioOutput? {
        val route =
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID,
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
                -> AudioRoute.Bluetooth
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                -> AudioRoute.Headphones
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRoute.Speaker
                else -> return null
            }
        // The built-in ones are called like the phone, and so are some of the others.
        val name = device.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL && route != AudioRoute.Speaker }
        return AudioOutput(route, name)
    }

    // The microphone of Bluetooth headphones

    private fun updateCallMode() {
        if (isSpeaking && !calls.isInterrupted && output?.route == AudioRoute.Bluetooth) enterCallMode() else leaveCallMode()
    }

    @SuppressLint("InlinedApi")
    private fun enterCallMode() {
        val manager = manager ?: return
        if (isInCallMode) return
        if (Build.VERSION.SDK_INT >= 31) {
            val headset =
                manager.availableCommunicationDevices.firstOrNull {
                    it.type in setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID)
                    // Without a microphone of its own the one of the phone is right, and nothing has to change.
                } ?: return
            isInCallMode = true
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            manager.setCommunicationDevice(headset)
        } else {
            if (!manager.isBluetoothScoAvailableOffCall) return
            isInCallMode = true
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            manager.startBluetoothSco()
            @Suppress("DEPRECATION")
            manager.isBluetoothScoOn = true
        }
    }

    private fun leaveCallMode() {
        val manager = manager ?: return
        if (!isInCallMode) return
        isInCallMode = false
        if (Build.VERSION.SDK_INT >= 31) {
            manager.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            manager.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            manager.stopBluetoothSco()
        }
        manager.mode = AudioManager.MODE_NORMAL
    }

    companion object {
        /** Voices belong to the game, so they have its volume. */
        val playback: AudioAttributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

        private val MODE_INTERVAL = 1.seconds
        private val CALL_MODE_REST = 10.seconds
    }
}
