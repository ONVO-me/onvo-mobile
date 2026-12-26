package me.onvo.feature.player.voice

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.voice.VoiceDriver
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine
import me.onvo.play.voice.VoiceTransport

/** What a screen shows about the voice of a room. */
data class VoiceState(
    val link: VoiceMachine.Link = VoiceMachine.Link.Off,
    val mic: VoiceMachine.Mic = VoiceMachine.Mic.Off,
    val speaking: ImmutableSet<String> = persistentSetOf(),
    /** Seats with an open microphone. */
    val openMics: ImmutableSet<String> = persistentSetOf(),
    /** Seats connected to the audio channel, including the own one. */
    val listeners: ImmutableSet<String> = persistentSetOf(),
    /** Seats this player does not want to hear. Local, and forgotten with the room. */
    val silenced: ImmutableSet<String> = persistentSetOf(),
    /** Loudness by seat, 0 to 2. Seats that sound as they were sent are absent. */
    val volumes: ImmutableMap<String, Double> = persistentMapOf(),
    /** Set after a refused or lost microphone, until the next attempt. */
    val micIssue: VoiceIssue? = null,
    /** The room lets this seat speak. */
    val canSpeak: Boolean = false,
    /** Name of the current output, such as the name of a headset. */
    val output: String? = null,
    /** A call, an assistant or an alarm has the audio for now. */
    val isInterrupted: Boolean = false,
    /** Paused from outside the app. [VoiceModel.retry], a tap on the microphone or opening the app ends it. */
    val isPaused: Boolean = false,
) {
    fun volume(seat: String): Double = volumes[seat] ?: 1.0
}

/** Something the player should hear about, also with the room closed. */
sealed interface VoiceNews {
    /** The microphone went off, or the voices did while it was on. */
    data class Failed(
        val issue: VoiceIssue,
    ) : VoiceNews

    /** The pause button outside the app was used, and the room is quiet now. */
    data object Paused : VoiceNews

    companion object {
        fun between(
            old: VoiceState,
            new: VoiceState,
        ): VoiceNews? {
            val issue = new.micIssue
            val link = new.link
            return when {
                issue != null && issue != old.micIssue -> Failed(issue)
                // Somebody who only listens finds the reason in the room.
                link is VoiceMachine.Link.Failed && link != old.link && old.mic != VoiceMachine.Mic.Off -> Failed(link.issue)
                new.isPaused && !old.isPaused -> Paused
                else -> null
            }
        }
    }
}

/**
 * Voice of the current room. Listening starts by itself when the room has voice. Only a tap on the
 * microphone starts capture, and every end of it is immediate.
 *
 * The rules are in [VoiceDriver] and `VoiceMachine`. This is their observable face. It belongs to
 * the main thread.
 *
 * @param access asks the room for a fresh media grant.
 */
class VoiceModel(
    transport: VoiceTransport,
    scope: CoroutineScope,
    private val saved: VoiceVolumes = VoiceVolumes(),
    access: suspend () -> RoomVoiceAccess,
) {
    private val shown = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = shown.asStateFlow()

    private val loudness = MutableStateFlow(0.0)

    /** Loudness of the own microphone, 0 to 1. It moves only while somebody runs [watchLevel]. */
    val level: StateFlow<Double> = loudness.asStateFlow()

    var onNews: (VoiceNews) -> Unit = {}

    /** [keepsAppRunning] or the microphone may have changed. */
    var onActivity: () -> Unit = {}

    private val driver = VoiceDriver(transport, scope, access)
    private var roomID: String? = null

    /** Accounts by seat, for the volumes that outlive the room. */
    private var accounts: Map<String, String> = emptyMap()
    private var blockedSeats: Set<String> = emptySet()
    private var levelViewers = 0
    private var isInBackground = false
    private var didKeepAppRunning = false

    init {
        driver.onChange = ::show
    }

    /** The account that listens, for its volumes. Known before the first room. */
    var owner: String?
        get() = saved.owner
        set(value) {
            saved.owner = value
        }

    /**
     * Voice holds the audio of the device, so the app goes on in the background. During a call the
     * audio is the call's, and the seat goes on without it.
     */
    val keepsAppRunning: Boolean get() = driver.isActive

    /** Follows the room: connects, moves to a new channel, releases the microphone, or stops. */
    fun update(room: RoomSnapshot?) {
        if (roomID != room?.id) {
            roomID = room?.id
            accounts = emptyMap()
        }
        driver.update(room)
    }

    /** The accounts behind the seats, as far as they are public. Their volumes come back. */
    fun recognize(accounts: Map<String, String>) {
        val known = this.accounts
        if (accounts == known) return
        this.accounts = accounts
        for ((seat, account) in accounts) {
            if (known[seat] == account) continue
            // A choice made before the name arrived is the newer one.
            val chosen = driver.volumes[seat]
            if (known[seat] == null && chosen != null) {
                saved[account] = chosen
            } else {
                driver.setVolume(saved[account] ?: 1.0, seat)
            }
        }
    }

    /** Only this player hears the change. */
    fun setVolume(
        volume: Double,
        seat: String,
    ) {
        driver.setVolume(volume, seat)
        accounts[seat]?.let { saved[it] = driver.volumes[seat] }
    }

    fun toggleMic() = driver.toggleMic()

    fun setMicOpen(isOpen: Boolean) = driver.setMicOpen(isOpen)

    fun retry() = driver.retry()

    fun setPaused(isPaused: Boolean) = driver.setPaused(isPaused)

    fun toggleSilence(seat: String) = driver.toggleSilence(seat)

    /** Nobody has to hear an account they blocked. Unblocking brings the voice back. */
    fun setBlocked(seats: Set<String>) {
        val freed = blockedSeats - seats
        blockedSeats = seats
        for (seat in seats) if (seat !in driver.silenced) driver.toggleSilence(seat)
        for (seat in freed) if (seat in driver.silenced) driver.toggleSilence(seat)
    }

    /** Seat positions from the game, for rooms where voice fades with distance. */
    fun move(positions: Map<String, List<Double>>) = driver.move(positions)

    fun setOnline(isOnline: Boolean) = driver.setOnline(isOnline)

    fun stop() = driver.update(null)

    /** Keeps [level] moving while a view shows it. Without a viewer nothing is measured. */
    suspend fun watchLevel(): Nothing {
        levelViewers += 1
        updateMeter()
        try {
            awaitCancellation()
        } finally {
            levelViewers -= 1
            updateMeter()
        }
    }

    fun setInBackground(isInBackground: Boolean) {
        this.isInBackground = isInBackground
        updateMeter()
        // Nobody should come back to a silent room and have to find out why.
        if (!isInBackground && driver.isPaused) driver.setPaused(false)
    }

    private fun updateMeter() = driver.setMeterVisible(levelViewers > 0 && !isInBackground)

    private fun show() {
        loudness.value = driver.level
        val old = shown.value
        val new =
            VoiceState(
                link = driver.link,
                mic = driver.mic,
                speaking = driver.speaking.toImmutableSet(),
                openMics = driver.openMics.toImmutableSet(),
                listeners = driver.listeners.toImmutableSet(),
                silenced = driver.silenced.toImmutableSet(),
                volumes = driver.volumes.toImmutableMap(),
                micIssue = driver.micIssue,
                canSpeak = driver.canSpeak,
                output = driver.output,
                isInterrupted = driver.isInterrupted,
                isPaused = driver.isPaused,
            )
        shown.value = new
        if (keepsAppRunning != didKeepAppRunning || new.mic != old.mic || new.isPaused != old.isPaused) {
            didKeepAppRunning = keepsAppRunning
            onActivity()
        }
        VoiceNews.between(old, new)?.let(onNews)
    }
}

/** What is still true of an issue later. Voices that came back leave only a closed microphone. */
internal fun VoiceIssue.afterReturn(link: VoiceMachine.Link): VoiceIssue = when {
    link is VoiceMachine.Link.Failed -> link.issue
    this in setOf(VoiceIssue.Access, VoiceIssue.Signal, VoiceIssue.Media, VoiceIssue.Ended, VoiceIssue.Offline) ->
        VoiceIssue.MicrophoneInterrupted
    else -> this
}
