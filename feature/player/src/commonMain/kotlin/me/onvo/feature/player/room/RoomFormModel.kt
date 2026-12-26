package me.onvo.feature.player.room

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.core.text.Strings
import me.onvo.design.haptics.Haptics
import me.onvo.domain.games.GameAddress
import me.onvo.domain.play.RoomNickname
import me.onvo.feature.player.session.PlayerWords
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomListing

/** The way into a room: the form for a new one, an invitation, and the public rooms. */
data class RoomFormState(
    val draft: RoomDraft = RoomDraft(RoomDraft.Limits("", capacity = 2, minPlayers = 1, allowsGuests = false)),
    val showsOptions: Boolean = false,
    val invite: Invite? = null,
    val inviteCode: String = "",
    val isAnonymous: Boolean = false,
    /** How a guest or a hidden player wants to be called. Without one the seat gets a number. */
    val nickname: String = "",
    val rooms: Rooms = Rooms.Loading,
    val benefits: RoomBenefits? = null,
    /** A mistake found before anything was sent. */
    val formError: String? = null,
    /** The refusal belongs to a room that is not on screen any more. */
    val hidesRefusal: Boolean = false,
) {
    /** A room that was picked but not entered yet. */
    data class Invite(
        val id: String,
        /** What the list or the room itself last said. */
        val room: RoomListing? = null,
        /** Set when the room did not answer. */
        val failure: String? = null,
    )

    sealed interface Rooms {
        data object Loading : Rooms

        data class Loaded(
            val list: ImmutableList<RoomListing>,
        ) : Rooms

        data object Failed : Rooms
    }

    val loadedRooms: ImmutableList<RoomListing>? get() = (rooms as? Rooms.Loaded)?.list

    private fun refusal(entryError: PlayError?) = entryError.takeUnless { hidesRefusal }

    /** The last refusal, in words. It stays until the next try or another room. */
    fun error(entryError: PlayError?): String? = formError ?: refusal(entryError)?.let { PlayerWords.errorText(it) }

    fun needsSignIn(entryError: PlayError?): Boolean =
        formError == null && refusal(entryError)?.let { PlayerWords.needsSignIn(it.code) } == true

    /**
     * Whether this player enters the invited room without a profile. The seat of a host who was
     * already there keeps its name.
     */
    fun asksForNickname(hasAccount: Boolean): Boolean {
        val room = invite?.room
        if (room?.claimOwner != true) return !hasAccount || isAnonymous
        return room.claimAnonymous == true && room.hostReturnAt == null
    }

    internal val isNicknameValid: Boolean get() = nickname.isBlank() || RoomNickname.cleaned(nickname) != null

    fun gate(
        hasAccount: Boolean,
        nowMillis: Long,
    ): InviteGate = InviteGate.of(invite?.room, hasAccount, nowMillis)
}

/** What a pasted text led to. */
sealed interface Pasted {
    /** An invitation to this game. It is open now. */
    data object ThisGame : Pasted

    data class Elsewhere(
        val address: GameAddress.Room,
    ) : Pasted

    data object Invalid : Pasted
}

/** Keeps [RoomFormState]. It belongs to the main thread. */
class RoomFormModel(
    private val desk: RoomDesk,
    private val haptics: Haptics,
    private val suffix: () -> String = { RoomDraft.randomSuffix() },
) {
    private val current = MutableStateFlow(RoomFormState())
    val state: StateFlow<RoomFormState> = current.asStateFlow()

    /** The card of the game is there, or a newer one took its place. */
    fun setLimits(limits: RoomDraft.Limits) {
        val draft = current.value.draft
        if (draft.limits == limits) return
        val isUntouched = draft.seats == draft.limits.seats.last
        val seats = if (isUntouched) limits.seats.last else draft.seats.coerceIn(limits.seats)
        change { copy(draft = draft.copy(limits = limits, seats = seats)) }
    }

    fun edit(draft: RoomDraft) = change { copy(draft = draft, formError = null) }

    fun setAnonymous(isAnonymous: Boolean) = change { copy(isAnonymous = isAnonymous) }

    fun setNickname(name: String) = change { copy(nickname = name, formError = null) }

    fun setInviteCode(code: String) = change { copy(inviteCode = code, formError = null) }

    fun setShowsOptions(isShown: Boolean) = change { copy(showsOptions = isShown) }

    // Creating

    fun create() {
        val state = current.value
        if (!state.draft.isCodeValid) return complain("player.entry.codeInvalid")
        if (state.isAnonymous && !state.isNicknameValid) return complain("player.error.invalid_guest_name")
        clearErrors()
        val draft = state.draft.copy(isAnonymous = state.isAnonymous, nickname = RoomNickname.cleaned(state.nickname))
        desk.create(draft.options(state.benefits?.voiceIncluded, suffix()))
    }

    /**
     * The plan only explains the options. Creating works without it.
     * @param isRefresh the plan may have changed since the last answer.
     */
    suspend fun loadBenefits(isRefresh: Boolean = false) {
        if (current.value.benefits != null && !isRefresh) return
        val loaded = attempt { desk.benefits() } ?: return
        change { copy(benefits = loaded) }
    }

    // Invitation

    fun open(room: RoomListing) = show(RoomFormState.Invite(room.id, room))

    fun open(roomId: String) = show(RoomFormState.Invite(roomId))

    fun forgetInvite() = show(null)

    private fun show(next: RoomFormState.Invite?) = change { copy(invite = next, inviteCode = "", formError = null, hidesRefusal = true) }

    /** Before a new try. */
    private fun clearErrors() = change { copy(formError = null, hidesRefusal = false) }

    suspend fun refreshInvite() {
        val id = current.value.invite?.id ?: return
        var failure: String? = null
        val room =
            try {
                desk.info(id)
            } catch (error: PlayError) {
                failure = PlayerWords.errorText(error)
                null
            }
        change {
            val shown = invite
            if (shown?.id != id) return@change this
            // The name this seat was reserved with, for its owner to keep or change.
            val reserved = room?.guestName?.takeIf { shown.room?.claimAnonymous != true && nickname.isEmpty() }
            copy(invite = shown.copy(room = room ?: shown.room, failure = failure), nickname = reserved ?: nickname)
        }
    }

    fun join() {
        val state = current.value
        val invite = state.invite ?: return
        val isOwner = invite.room?.claimOwner == true
        val code = state.inviteCode.trim()
        if (invite.room?.requiresCode == true && !isOwner && !RoomCode.isValid(code)) return complain("player.entry.codeInvalid")
        val hasNickname = state.asksForNickname(desk.hasAccount)
        if (hasNickname && !state.isNicknameValid) return complain("player.error.invalid_guest_name")
        clearErrors()
        val name = if (hasNickname) RoomNickname.cleaned(state.nickname) else null
        // The owner takes back their own seat as they left it.
        val options =
            if (isOwner) {
                RoomJoinOptions(guestName = name)
            } else {
                RoomJoinOptions(
                    anonymous = if (state.isAnonymous && desk.hasAccount) true else null,
                    guestName = name,
                    code = code.ifEmpty { null },
                )
            }
        desk.join(invite.id, options)
    }

    // Public rooms

    /** Rows that are already there stay until the new ones arrive. */
    suspend fun refreshRooms() {
        val list = attempt { desk.rooms() }
        change {
            when {
                list != null -> copy(rooms = RoomFormState.Rooms.Loaded(list.toImmutableList()))
                rooms is RoomFormState.Rooms.Loaded -> this
                else -> copy(rooms = RoomFormState.Rooms.Failed)
            }
        }
    }

    /** Reads an invitation from the clipboard. Only addresses of ONVO count. */
    fun paste(
        text: String,
        gameId: String,
    ): Pasted {
        val link = GameAddress.parse(text.trim()) as? GameAddress.Room
        if (link == null) {
            complain("player.entry.pasteInvalid")
            return Pasted.Invalid
        }
        if (link.game != gameId) return Pasted.Elsewhere(link)
        open(link.room)
        haptics.select()
        return Pasted.ThisGame
    }

    private fun complain(key: String) {
        change { copy(formError = Strings.text(key)) }
        haptics.failure()
    }

    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        call()
    } catch (_: PlayError) {
        null
    }

    private fun change(edit: RoomFormState.() -> RoomFormState) {
        current.value = current.value.edit()
    }
}
