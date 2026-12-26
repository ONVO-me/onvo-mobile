package me.onvo.feature.player.session

import me.onvo.core.text.Strings
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.voice.VoiceIssue

/** Which text belongs to a state. Only keys, so the choice can be tested without the app. */
object PlayerWords {
    /** Codes with a text of their own in `player.error.*`. */
    val errorCodes: Set<String> =
        setOf(
            "account_required",
            "room_limit",
            "session_limit",
            "queue_active",
            "queue_full",
            "connection_capacity",
            "room_expired",
            "group_changed",
            "game_managed",
            "invalid_channels",
            "unknown_group",
            "declined",
            "request_expired",
            "access_changed",
            "ended",
            "already_joined",
            "connection_lost",
            "unauthorized",
            "conflict",
            "bad_code",
            "full",
            "country_restricted",
            "invalid_countries",
            "host_away",
            "locked",
            "unavailable",
            "invalid_room",
            "try_later",
            "chat_disabled",
            "protected_member",
            "ban_limit",
            "mute_limit",
            "kick_limit",
            "host_only",
            "worker_unavailable",
            "voice_disabled",
            "voice_plus_required",
            "rate_limited",
            "invalid_grant",
            "ineligible",
            "unknown_member",
            "spectator",
            "reservation_lost",
            "timeout",
            "lab_full",
            "suspended",
            "voice_unavailable",
            "validation_failed",
            "service_unavailable",
            "invalid_guest_name",
        )

    private val otherNames =
        mapOf(
            "checkpoint_unavailable" to "worker_unavailable",
            "expired" to "connection_lost",
            "reconnect_failed" to "connection_lost",
            // The device itself has no connection. In a room "offline" means the socket is coming back.
            "offline" to "offline_device",
        )

    /** @param inRoom commands to a room that is reconnecting are refused with `offline` too. */
    fun error(
        code: String,
        inRoom: Boolean = false,
    ): String {
        if (code == "offline" && inRoom) return "player.error.offline"
        otherNames[code]?.let { return "player.error.$it" }
        return "player.error." + if (code in errorCodes) code else "unknown"
    }

    /** Refusals that mean "this account", so signing in is the way on. */
    fun needsSignIn(code: String): Boolean = code == "unauthorized" || code == "account_required"

    fun ending(reason: String): String = "player.closed." +
        if (reason in setOf("host_timeout", "room_expired", "kicked", "banned", "replaced", "reconnect_failed")) reason else "other"

    /** The seat was lost, but the room may still be there. */
    fun canRejoin(reason: String): Boolean = reason in setOf("reconnect_failed", "reservation_lost", "expired", "connection_lost")

    /** The room is gone for everybody, and not only for this player. */
    fun isRoomOver(reason: String): Boolean = !canRejoin(reason) && reason !in setOf("kicked", "banned", "replaced")

    fun failure(failure: PlayFailure): String = "player.load." +
        when (failure) {
            PlayFailure.Offline -> "offlineMissing"
            PlayFailure.Missing -> "missing"
            PlayFailure.Region -> "region"
            PlayFailure.SignIn -> "signIn"
            PlayFailure.StorageFull -> "storageFull"
            PlayFailure.StartFailed -> "failed"
            PlayFailure.Stopped -> "stopped"
            PlayFailure.Service -> "service"
        }

    fun voiceIssue(issue: VoiceIssue): String = "player.voice." +
        when (issue) {
            VoiceIssue.Access -> "failedAccess"
            VoiceIssue.Signal -> "failedSignal"
            VoiceIssue.Media -> "failedMedia"
            VoiceIssue.Ended -> "failedSession"
            VoiceIssue.Offline -> "failedOffline"
            VoiceIssue.MicrophoneDenied -> "blocked"
            VoiceIssue.MicrophoneMissing -> "noMic"
            VoiceIssue.MicrophoneBusy -> "micBusy"
            VoiceIssue.MicrophoneInterrupted -> "micInterrupted"
            VoiceIssue.MicrophoneFailed -> "micFailed"
            VoiceIssue.SendFailed -> "sendFailed"
            VoiceIssue.ListenOnly -> "onlyListen"
        }

    fun errorText(
        error: Throwable,
        inRoom: Boolean = false,
    ): String = Strings.text(error((error as? PlayError)?.code ?: "unknown", inRoom))

    /** "Player 4F2A", for a seat without a public name. */
    fun seatName(
        seat: String,
        isAnonymous: Boolean,
        isGuest: Boolean,
    ): String {
        val kind =
            if (isAnonymous) {
                "anonymous"
            } else if (isGuest) {
                "guest"
            } else {
                "player"
            }
        return Strings.text("player.member.$kind", "code" to seat.takeLast(4).uppercase())
    }

    /** A person at the door has no seat yet, so there is only a nickname or the code to go by. */
    fun name(request: RoomJoinRequest): String =
        request.guestName?.takeIf { it.isNotEmpty() && (request.guest || request.anonymous == true) }
            ?: seatName(request.member, request.anonymous == true, request.guest)
}
