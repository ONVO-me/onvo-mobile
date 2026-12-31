package me.onvo.feature.chat

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatSkinList
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author
import me.onvo.feature.chat.messages.ChatRow

/** Which conversation the screen is about. */
sealed interface ChatTarget {
    /** A username, or an account ID from a push. The account behind it is looked up first. */
    data class Person(
        val handle: String,
    ) : ChatTarget

    data class Group(
        val id: String,
    ) : ChatTarget
}

@Immutable
data class ChatState(
    val stage: Stage = Stage.Finding,
    /** Null until the account behind a name is known. */
    val thread: ChatThreadState? = null,
    /** The newest first, because the list grows upwards. */
    val rows: ImmutableList<ChatRow> = persistentListOf(),
    /** The line that has "New messages" above itself. */
    val unread: String? = null,
    val question: ChatQuestion? = null,
    val themes: ChatSkinList = ChatSkinList(),
    val isApplyingLook: Boolean = false,
    val isAcceptingRequest: Boolean = false,
) {
    enum class Stage {
        /** Looks for the account behind a name. */
        Finding,

        /** Nobody has this name. */
        Missing,
        FindingFailed,
        Loading,
        LoadingFailed,

        /** The viewer is not in this group any more. */
        Gone,

        /** Nothing was written yet. */
        Empty,
        Ready,
    }

    val chat: ChatID? get() = thread?.chat
    val group: ChatGroup? get() = thread?.group
    val person: Author? get() = thread?.person

    /** Somebody can write here, or may once the chat is loaded (unless it's a pending request). */
    val hasComposer: Boolean get() = thread != null && thread.lock == null && !thread.isRequest && stage in writable

    /** Only the owner adds people, up to the limit. */
    val canAdd: Boolean get() = thread?.isOwner == true && (group?.members?.size ?: 0) < ChatGroup.MAX_MEMBERS

    val leaving: GroupLeaving
        get() =
            when {
                thread?.isOwner != true -> GroupLeaving.Member
                thread.others.isEmpty() -> GroupLeaving.Last
                else -> GroupLeaving.Owner
            }

    private companion object {
        val writable = setOf(Stage.Loading, Stage.Empty, Stage.Ready)
    }
}

/** What a chat asks before something that can not be taken back. */
sealed interface ChatQuestion {
    data class Unsend(
        val line: ChatLine,
    ) : ChatQuestion

    data object Block : ChatQuestion

    data object Leave : ChatQuestion

    data object DeleteDirect : ChatQuestion
}

sealed interface ChatIntent {
    /** The screen is in front, or not any more. */
    data class Showing(
        val isShowing: Boolean,
    ) : ChatIntent

    /** The newest message is on the screen for sure. The other side will see that. */
    data class Reading(
        val isReading: Boolean,
    ) : ChatIntent

    data object Retry : ChatIntent

    data object LoadOlder : ChatIntent

    data class Appeared(
        val line: ChatLine,
    ) : ChatIntent

    data class ShowQuoted(
        val quote: ChatQuote,
    ) : ChatIntent

    data object ShowMention : ChatIntent

    /** A tapped push is about this message. */
    data class GoTo(
        val messageId: String,
    ) : ChatIntent

    data class Act(
        val line: ChatLine,
        val action: MessageAction,
    ) : ChatIntent

    data class React(
        val line: ChatLine,
        val emoji: String,
    ) : ChatIntent

    /** Sends the message, or saves the edit. */
    data object Submit : ChatIntent

    data class Attach(
        val game: GameRef?,
    ) : ChatIntent

    data class SetMuted(
        val isMuted: Boolean,
    ) : ChatIntent

    data class SetTheme(
        val themeId: String?,
    ) : ChatIntent

    class SetPhotoLook(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
    ) : ChatIntent

    data object AcceptRequest : ChatIntent

    class PickPictures(
        val items: List<Triple<ByteArray, Int, Int>>,
    ) : ChatIntent

    data class RemovePicture(
        val file: String,
    ) : ChatIntent

    data object AskBlock : ChatIntent

    data object AskLeave : ChatIntent

    data object AskDeleteDirect : ChatIntent

    /** The dialog closes before it answers, so the answer says to what. */
    data class Confirm(
        val question: ChatQuestion,
    ) : ChatIntent

    data object Cancel : ChatIntent
}

sealed interface ChatEffect {
    data class Copy(
        val text: String,
    ) : ChatEffect

    data class Say(
        val notice: ChatNotice,
    ) : ChatEffect

    /** Opens a room of this game. Its invitation goes into this chat once it is there. */
    data class OpenRoom(
        val chat: ChatID,
        val name: String,
        val game: GameRef,
    ) : ChatEffect

    data class Report(
        val userId: String,
    ) : ChatEffect

    /** An own message is on its way. */
    data class Sent(
        val hasGame: Boolean,
    ) : ChatEffect

    data class Block(
        val person: Author,
    ) : ChatEffect

    /** The group is gone from this account, so its pages leave the stack. */
    data class Left(
        val groupId: String,
    ) : ChatEffect

    /** The direct conversation was deleted, so it leaves the stack. */
    data object Deleted : ChatEffect

    /** Theme or custom wallpaper applied cleanly. */
    data object LookApplied : ChatEffect
}
