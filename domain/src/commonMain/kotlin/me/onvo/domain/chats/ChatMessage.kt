package me.onvo.domain.chats

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author

/** One message in a direct chat or a group. */
data class ChatMessage(
    val id: String,
    val senderId: String,
    val createdAt: Instant,
    val body: String? = null,
    /** Direct chats only. */
    val recipientId: String? = null,
    /** A shared game, an invitation or a room. */
    val game: GameRef? = null,
    /** Photo attached to this message (CDN or local queued file). */
    val image: ChatImage? = null,
    /** Live preview of the story this message answered, while still active. */
    val story: ChatStoryCard? = null,
    /** An attachment this app must not load: its address is any text the sender chose. */
    val hasOtherAttachment: Boolean = false,
    /** Answers a story in private. */
    val isStoryReply: Boolean = false,
    /**
     * What that story showed: the title of a game, or the word "photo". Null when the viewer can
     * not open the story any more.
     */
    val storyLabel: String? = null,
    val reply: ChatQuote? = null,
    val mentions: ImmutableList<ChatMention> = persistentListOf(),
    val reactions: ImmutableList<ChatReaction> = persistentListOf(),
    val editedAt: Instant? = null,
    /** Unsent. Body, media and reactions are gone. */
    val removed: Boolean = false,
    val isSeen: Boolean = false,
    /** Direct chats only. */
    val readAt: Instant? = null,
    /** Groups only. */
    val author: Author? = null,
) {
    /** The viewer's own reaction. There is one at most. */
    val myReaction: String? get() = reactions.firstOrNull { it.mine }?.emoji

    /** The message with another own reaction. Null or the same emoji takes it away. */
    fun reacting(emoji: String?): ChatMessage {
        val old = myReaction
        val without =
            reactions.mapNotNull {
                if (it.emoji != old) it else it.copy(count = it.count - 1, mine = false).takeIf { left -> left.count > 0 }
            }
        val next =
            when {
                emoji == null || emoji == old -> without
                without.any { it.emoji == emoji } ->
                    without.map { if (it.emoji == emoji) it.copy(count = it.count + 1, mine = true) else it }
                else -> without + ChatReaction(emoji, count = 1, mine = true)
            }
        return copy(reactions = next.toImmutableList())
    }

    /** What is left of an unsent message. */
    fun unsent(): ChatMessage = copy(
        body = "",
        game = null,
        image = null,
        story = null,
        hasOtherAttachment = false,
        isStoryReply = false,
        storyLabel = null,
        reply = null,
        mentions = persistentListOf(),
        reactions = persistentListOf(),
        editedAt = null,
        removed = true,
    )

    /** The words that a reply to this message shows above itself. */
    fun quote(author: Author?): ChatQuote =
        ChatQuote(id = id, senderId = senderId, author = author?.name, body = body, title = game?.title, image = image?.url?.ifEmpty { null })

    companion object {
        /** Longest text, in UTF-16 units as the server counts them. */
        const val MAX_LENGTH = 5000
    }
}
