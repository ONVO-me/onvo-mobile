package me.onvo.feature.player.session

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.onvo.core.text.Strings
import me.onvo.design.icons.OnvoIcon
import me.onvo.platform.system.Haptics
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot

/**
 * The room around the game: its latest state, how the last one ended, and the short messages
 * about both. Wording and moments are those of the browser player.
 */
class RoomStatus(
    private val scope: CoroutineScope,
    private val time: PlayTime = PlayTime(),
    private val haptics: Haptics,
) {
    data class State(
        val room: RoomSnapshot? = null,
        /** How the last room ended without the player's wish, to offer the way back. */
        val ending: RoomEnding? = null,
        val hostReturn: HostReturn? = null,
    )

    private val current = MutableStateFlow(State())
    val state: StateFlow<State> = current.asStateFlow()
    val room: RoomSnapshot? get() = current.value.room

    var notify: (PlayNotice) -> Unit = {}
    var onRequest: (RoomJoinRequest) -> Unit = {}

    /** The people list is on screen, so a new request needs no message. */
    var isRoomVisible: () -> Boolean = { false }

    private var hostTimer: Job? = null
    private var expiryTimer: Job? = null
    private var endingTimer: Job? = null

    fun enter(
        room: RoomSnapshot,
        created: Boolean,
    ) {
        clearEnding()
        change { copy(room = room) }
        showHostAway(room)
        warnBeforeExpiry(room.policy)
        if (!created) tell("player.toast.joined", PlayNotice.Tone.Good, "room" to room.name)
    }

    /** @return false when only the game's own world moved, which happens many times a second. */
    fun update(new: RoomSnapshot): Boolean {
        val old = room ?: return false
        if (new.looksLike(old)) return false
        change { copy(room = new) }
        if (new.hostReturnAt != old.hostReturnAt) {
            if (new.hostReturnAt == null) tell("player.host.back")
            showHostAway(new)
        }
        if (new.policy != old.policy) warnBeforeExpiry(new.policy)
        if (new.status != old.status) {
            if (new.status == RoomSnapshot.Status.Connected) {
                tell("player.presence.connected", PlayNotice.Tone.Good)
            } else {
                tell("player.presence.reconnecting")
            }
        } else if (new.members.size != old.members.size) {
            tell(if (new.members.size > old.members.size) "player.toast.playerJoined" else "player.toast.playerLeft")
        }
        val known = old.requests.map { it.id }.toSet()
        val requests = new.requests.filter { it.id !in known }
        requests.lastOrNull()?.let(onRequest)
        if (requests.isNotEmpty() && !isRoomVisible()) {
            haptics.light()
            notify(PlayNotice(Strings.text("player.room.newRequest"), OnvoIcon.PersonPlus))
        }
        return true
    }

    fun leave(reason: String?) {
        val last = room
        change { copy(room = null) }
        endHostReturn()
        expiryTimer?.cancel()
        if (reason == null || last == null) return
        change { copy(ending = RoomEnding(last.id, last.name, reason)) }
        // Without a way back it is only a message.
        if (!PlayerWords.canRejoin(reason)) endingTimer = after(6.seconds) { change { copy(ending = null) } }
    }

    fun clearEnding() {
        endingTimer?.cancel()
        change { copy(ending = null) }
    }

    /** The player left their own room and still holds the seat for a moment. */
    fun holdOwnRoom(listing: RoomListing) {
        val until = listing.hostReturnAt ?: return
        if (room != null || listing.claimOwner != true) return
        show(HostReturn(listing.id, until.toLong(), isMine = true))
    }

    fun stop() {
        clearEnding()
        endHostReturn()
        expiryTimer?.cancel()
        change { State() }
    }

    // Deadlines

    private fun showHostAway(room: RoomSnapshot) {
        val until = room.hostReturnAt ?: return endHostReturn()
        show(HostReturn(room.id, until.toLong(), isMine = false))
    }

    private fun show(value: HostReturn) {
        hostTimer?.cancel()
        val left = value.deadline - time.now()
        change { copy(hostReturn = value.takeIf { left > 0 }) }
        if (left > 0) hostTimer = after(left.milliseconds) { change { copy(hostReturn = null) } }
    }

    private fun endHostReturn() {
        hostTimer?.cancel()
        change { copy(hostReturn = null) }
    }

    private fun warnBeforeExpiry(policy: RoomPolicy?) {
        expiryTimer?.cancel()
        val end = policy?.expiresAt?.toLong() ?: return
        val left = end - time.now()
        if (left <= 0) return
        val warning = (policy.warningSeconds * 1000).toLong()
        expiryTimer =
            after((left - warning).coerceAtLeast(0).milliseconds) {
                haptics.warning()
                notify(PlayNotice(Strings.text("player.toast.endsSoon", "time" to clock(end)), OnvoIcon.Timer))
            }
    }

    private fun after(
        delay: Duration,
        action: () -> Unit,
    ): Job = scope.launch {
        time.sleep(delay)
        action()
    }

    private fun tell(
        key: String,
        tone: PlayNotice.Tone = PlayNotice.Tone.Info,
        vararg values: Pair<String, Any?>,
    ) = notify(PlayNotice(Strings.text(key, *values), tone = tone))

    private inline fun change(new: State.() -> State) {
        current.value = current.value.new()
    }

    companion object {
        /** Hours and minutes with Latin digits, as everywhere in the player. */
        fun clock(
            milliseconds: Long,
            zone: TimeZone = TimeZone.currentSystemDefault(),
        ): String {
            val time = Instant.fromEpochMilliseconds(milliseconds).toLocalDateTime(zone).time
            return "${time.hour}:${time.minute.toString().padStart(2, '0')}"
        }
    }
}

/** Equal in everything the app shows. The game's world is the page's business. */
internal fun RoomSnapshot.looksLike(other: RoomSnapshot): Boolean = other.copy(state = state, version = version) == this
