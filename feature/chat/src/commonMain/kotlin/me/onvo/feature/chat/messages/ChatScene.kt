package me.onvo.feature.chat.messages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import me.onvo.design.text.tr
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatThreadState

/** What a row needs to know about its chat. */
@Immutable
data class ChatScene(
    val viewer: String? = null,
    val isGroup: Boolean = false,
    /** Replies and reactions are possible. */
    val isOpen: Boolean = false,
    /** Direct message request from a stranger (photos are blurred until tapped). */
    val isRequest: Boolean = false,
    /** Whose names are links. */
    val present: ImmutableSet<String> = persistentSetOf(),
    /** The web address of ONVO. */
    val site: String = "",
) {
    companion object {
        fun of(
            thread: ChatThreadState,
            site: String,
        ) = ChatScene(thread.viewer, thread.chat.isGroup, thread.isOpen, thread.isRequest, thread.present.toImmutableSet(), site)
    }
}

/** Who wrote the quoted message, in the eyes of the viewer. */
@Composable
internal fun ChatQuote.authorName(viewer: String?): String =
    if (senderId == viewer) tr("inbox.message.you") else author ?: tr("inbox.message.member")
