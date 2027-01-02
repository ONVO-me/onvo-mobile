package me.onvo.feature.player.ui

import androidx.compose.runtime.Immutable
import me.onvo.design.haptics.Haptic
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameAddress
import me.onvo.domain.play.PlayRequest
import me.onvo.domain.play.PlayStage
import me.onvo.feature.player.chat.RoomChatState
import me.onvo.feature.player.room.ChannelEdit
import me.onvo.feature.player.room.RoomActivity
import me.onvo.feature.player.room.RoomControlState
import me.onvo.feature.player.room.RoomDraft
import me.onvo.feature.player.room.RoomFormState
import me.onvo.feature.player.room.RoomSwitch
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.session.PlaySettings
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.voice.VoiceState
import me.onvo.navigation.ShareRoom
import me.onvo.play.contract.GameViewport
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSnapshot

/** Everything the player's screens draw, at one moment. */
@Immutable
data class PlayerState(
    /** Changes with every opened game. */
    val key: Any = Unit,
    val stage: PlayStage = PlayStage.FullScreen,
    val session: PlaySessionState = PlaySessionState(),
    val chat: RoomChatState = RoomChatState(),
    val voice: VoiceState = VoiceState(),
    val form: RoomFormState = RoomFormState(),
    val control: RoomControlState = RoomControlState(),
    val chrome: ChromeState = ChromeState(),
) {
    val game: Game? get() = session.game
    val room: RoomSnapshot? get() = session.room
    val panel: PlayerPanel? get() = session.panel
    val title: String get() = PlayerText.title(session.game)

    /** Whether this game has rooms at all. */
    val isOnline: Boolean get() = session.isOnline
    val isRunning: Boolean get() = session.phase == PlayPhase.Running

    /** Alone or in a room without voice, the microphone explains what voice needs. */
    val offersPlus: Boolean get() = PlusOffer.applies(room, isOnline, hasInvite = form.invite != null)
    /** A joiner's own plan can explain the difference, but only the room controls voice. */
    val joinerVoiceKey: String
        get() = when {
            !session.hasAccount -> "player.plus.ownerRequired"
            session.me?.membershipBadge == "creator" -> "player.plus.ownerRequiredCreator"
            session.me?.membershipBadge == "plus" || form.benefits?.voiceIncluded == true -> "player.plus.ownerRequiredMember"
            else -> "player.plus.ownerRequired"
        }

    val mic: MicState get() = MicState.of(room, voice.mic, offersPlus)

    /** The second picture shows more of the game than the cover the player just tapped. */
    val backdrop: String? get() = game?.let { it.images.getOrNull(1) ?: it.cover }

    /** Leads into the room this player is in. */
    val inviteLink: String?
        get() {
            val id = game?.id ?: return null
            return room?.let { GameAddress.Room(id, it.id).url() }
        }

    val requests: Int get() = room?.requests?.size ?: 0

    /** The line about public rooms. Null for games without rooms and when nobody knows. */
    val activity: String?
        get() {
            if (!isOnline) return null
            return RoomActivity.of(form.loadedRooms, game?.playersOnline, game?.publicRooms)?.let(PlayerText::activity)
        }

    /** This player blocked the account behind a seat. */
    fun isBlocked(seat: String): Boolean = seat in chat.blockedSeats

    fun person(seat: String): RoomPerson? = session.people[seat]

    fun name(seat: String): String {
        val member = room?.member(seat)
        val person = session.people[seat]
        if (person != null && member != null) return person.name
        return member?.nickname ?: PlayerWords.seatName(seat, isAnonymous = member?.anonymous == true, isGuest = member?.guest == true)
    }
}

/** What a report is about. */
@Immutable
sealed interface PlayerReport {
    data class OfGame(
        val id: String,
    ) : PlayerReport

    data class OfRoom(
        val id: String,
        val game: String,
    ) : PlayerReport

    data class OfPlayer(
        val person: RoomPerson,
    ) : PlayerReport
}

sealed interface PlayerIntent {
    // The stage
    data object Minimize : PlayerIntent

    data object Expand : PlayerIntent

    /** Asks first while the player sits in a room. */
    data object Close : PlayerIntent

    data object LeaveAndClose : PlayerIntent

    data object EndAndClose : PlayerIntent

    data object KeepPlaying : PlayerIntent

    data object Reload : PlayerIntent

    data class AcceptWarning(
        val id: String,
    ) : PlayerIntent

    data class DecideLink(
        val yes: Boolean,
    ) : PlayerIntent

    data object LinkShared : PlayerIntent

    data object DismissLinkOutdated : PlayerIntent

    data object OpenNewPersonalLink : PlayerIntent

    data object ReloadPersonalLink : PlayerIntent

    data object SharePersonalLink : PlayerIntent

    data class Viewport(
        val viewport: GameViewport,
    ) : PlayerIntent

    // The controls
    data object Wake : PlayerIntent

    data class Collapse(
        val isCollapsed: Boolean,
    ) : PlayerIntent

    data class MoveControls(
        val corner: PlayerCorner,
    ) : PlayerIntent

    data class Toggle(
        val panel: PlayerPanel,
    ) : PlayerIntent

    data class Show(
        val panel: PlayerPanel?,
    ) : PlayerIntent

    /** To the page before, or to the game when there was none. */
    data object Back : PlayerIntent

    data object Invite : PlayerIntent

    data object CopyInvite : PlayerIntent

    /** To another app. */
    data object ShareInvite : PlayerIntent

    /** To people and groups in ONVO. */
    data object SendInvite : PlayerIntent

    data class QuickReplies(
        val isShown: Boolean,
    ) : PlayerIntent

    // Notices
    data object DismissNotice : PlayerIntent

    data object RunNotice : PlayerIntent

    data object DismissRelease : PlayerIntent

    data object DismissEnding : PlayerIntent

    // Settings
    data class Settings(
        val settings: PlaySettings,
    ) : PlayerIntent

    data class FloatingChat(
        val isOn: Boolean,
    ) : PlayerIntent

    data class PushToTalk(
        val isOn: Boolean,
    ) : PlayerIntent

    data object ResetSave : PlayerIntent

    // Into a room and out of it
    data class EditDraft(
        val draft: RoomDraft,
    ) : PlayerIntent

    data class ShowOptions(
        val isShown: Boolean,
    ) : PlayerIntent

    data class Anonymous(
        val isAnonymous: Boolean,
    ) : PlayerIntent

    /** For a room without the own profile. */
    data class Nickname(
        val name: String,
    ) : PlayerIntent

    data class InviteCode(
        val code: String,
    ) : PlayerIntent

    data object CreateRoom : PlayerIntent

    data class OpenInvite(
        val room: RoomListing,
    ) : PlayerIntent

    data object JoinInvite : PlayerIntent

    data object RefreshInvite : PlayerIntent

    data object ForgetInvite : PlayerIntent

    /** @param isAutomatic nobody asked, so it waits for a connection. */
    data class RefreshRooms(
        val isAutomatic: Boolean = false,
    ) : PlayerIntent

    /** Reads an invitation from the clipboard. */
    data object PasteInvite : PlayerIntent

    data class ReturnTo(
        val room: String,
    ) : PlayerIntent

    data object CancelEntry : PlayerIntent

    data object LeaveRoom : PlayerIntent

    // In a room
    data class Switch(
        val item: RoomSwitch,
        val isOn: Boolean,
    ) : PlayerIntent

    /** @param name a command that is still running is not sent twice. */
    data class Command(
        val name: String,
        val command: RoomCommand,
        val haptic: Haptic? = null,
    ) : PlayerIntent

    data class Channels(
        val edit: ChannelEdit,
    ) : PlayerIntent

    data class SwitchGame(
        val game: Game,
    ) : PlayerIntent

    data object ClearError : PlayerIntent

    // Voice
    data object TapMic : PlayerIntent

    data class Talk(
        val isTalking: Boolean,
    ) : PlayerIntent

    data object Listen : PlayerIntent

    data class Silence(
        val seat: String,
    ) : PlayerIntent

    data class Volume(
        val seat: String,
        val volume: Double,
    ) : PlayerIntent

    data object OpenAppSettings : PlayerIntent

    // Chat
    data class ChatVisible(
        val isVisible: Boolean,
    ) : PlayerIntent

    data class Conversation(
        val target: RoomChatTarget,
    ) : PlayerIntent

    data class Draft(
        val text: String,
    ) : PlayerIntent

    data class Send(
        val text: String,
        /** A quick reply goes to the room and leaves the draft alone. */
        val isQuick: Boolean = false,
    ) : PlayerIntent

    data class CopyText(
        val text: String,
    ) : PlayerIntent

    data class HideMessages(
        val seat: String,
        val isHidden: Boolean,
    ) : PlayerIntent

    data class DropFloating(
        val id: String,
    ) : PlayerIntent

    data class ReplyTo(
        val entry: me.onvo.feature.player.chat.ChatEntry?,
    ) : PlayerIntent

    data class React(
        val messageId: String,
        val emoji: String,
    ) : PlayerIntent

    // To the rest of the app
    data object ShareGame : PlayerIntent

    /** For guests, who cannot send a report. */
    data object WriteToSupport : PlayerIntent

    data object OpenGamePage : PlayerIntent

    data class OpenProfile(
        val person: RoomPerson,
    ) : PlayerIntent

    /** @param room an invitation that waits for the sign-in. */
    data class SignIn(
        val room: String? = null,
    ) : PlayerIntent

    data object OpenPlans : PlayerIntent

    /** @param isRefresh the plan may have changed since the last answer. */
    data class LoadBenefits(
        val isRefresh: Boolean = false,
    ) : PlayerIntent
}

/** What needs the rest of the app or the system. */
sealed interface PlayerEffect {
    data class OpenGame(
        val id: String,
    ) : PlayerEffect

    data class OpenProfile(
        val username: String,
    ) : PlayerEffect

    /** @param room an invitation to it instead of a recommendation. */
    data class ShareGame(
        val id: String,
        val room: ShareRoom? = null,
    ) : PlayerEffect

    /** To another app. */
    data class ShareLink(
        val url: String,
        val title: String? = null,
    ) : PlayerEffect

    /** The game of a guest ends with the guest, so it opens again for the member. */
    data class SignIn(
        val request: PlayRequest,
        val room: String?,
    ) : PlayerEffect

    data object Plans : PlayerEffect

    data class OpenLink(
        val url: String,
    ) : PlayerEffect

    data class Copy(
        val text: String,
        val isLink: Boolean = false,
    ) : PlayerEffect

    /** The room refused a message. The words come back into the field. */
    data class NotSent(
        val text: String,
        val error: String,
    ) : PlayerEffect
}
