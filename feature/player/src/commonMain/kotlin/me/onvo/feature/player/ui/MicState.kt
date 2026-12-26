package me.onvo.feature.player.ui

import kotlin.math.roundToInt
import me.onvo.feature.player.voice.VoiceState
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine

/** What the microphone button over the game shows and does. */
enum class MicState {
    /** The room has no voice for this seat. */
    Hidden,

    /** Voice needs a room hosted with ONVO Plus. */
    Plus,
    ListenOnly,
    Off,

    /** Asked for, not sending yet. A tap takes it back. */
    Opening,
    Live,
    ;

    companion object {
        fun of(
            room: RoomSnapshot?,
            mic: VoiceMachine.Mic,
            offersPlus: Boolean,
        ): MicState = when {
            room == null || !room.isAudible -> if (offersPlus) Plus else Hidden
            !room.audience.canSpeak -> ListenOnly
            else ->
                when (mic) {
                    VoiceMachine.Mic.Off -> Off
                    VoiceMachine.Mic.Opening -> Opening
                    VoiceMachine.Mic.Live -> Live
                }
        }
    }
}

/** One line about voice, in the room tab. */
sealed interface VoiceStatus {
    data object Off : VoiceStatus

    data object Reconnecting : VoiceStatus

    data class Failed(
        val issue: VoiceIssue,
    ) : VoiceStatus

    data object Connecting : VoiceStatus

    data object ListenOnly : VoiceStatus

    data object Live : VoiceStatus

    data object Starting : VoiceStatus

    data object MicOff : VoiceStatus

    /** A call has the audio. */
    data object Interrupted : VoiceStatus

    /** Paused from outside the app. */
    data object Paused : VoiceStatus

    companion object {
        fun of(
            room: RoomSnapshot,
            voice: VoiceState,
        ): VoiceStatus {
            if (!room.isAudible) return Off
            if (room.status == RoomSnapshot.Status.Reconnecting) return Reconnecting
            if (voice.isInterrupted) return Interrupted
            if (voice.isPaused) return Paused
            return when (val link = voice.link) {
                VoiceMachine.Link.Reconnecting -> Reconnecting
                is VoiceMachine.Link.Failed -> Failed(link.issue)
                VoiceMachine.Link.Off, VoiceMachine.Link.Connecting -> Connecting
                // The room replaces its audio channel all the time. That is not worth a word.
                VoiceMachine.Link.Connected, VoiceMachine.Link.Rotating ->
                    when {
                        !room.audience.canSpeak -> ListenOnly
                        voice.mic == VoiceMachine.Mic.Live -> Live
                        voice.mic == VoiceMachine.Mic.Opening -> Starting
                        else -> MicOff
                    }
            }
        }
    }
}

/** Loudness in the five steps of the browser player, for the ring around the microphone. */
fun micLevelStep(level: Double): Int = (level * 4).roundToInt().coerceIn(0, 4)

object PlusOffer {
    /**
     * Alone, the microphone explains what voice needs. In a room the room's own plan decides, and
     * everyone in it sees the same.
     */
    fun applies(
        room: RoomSnapshot?,
        isOnline: Boolean,
        hasInvite: Boolean,
    ): Boolean {
        if (room == null) return isOnline && !hasInvite
        val policy = room.policy ?: return false
        return policy.tier == "free" && !policy.voiceIncluded && !room.voice && !room.voiceAvailable
    }
}
