package me.onvo.domain.chats

/**
 * The reactions the server accepts. The heart includes its variation selector (U+FE0F):
 * without it the server refuses the reaction.
 */
enum class ChatEmoji(
    val text: String,
) {
    Heart("\u2764\uFE0F"),
    Laugh("\uD83D\uDE02"),
    Fire("\uD83D\uDD25"),
    Clap("\uD83D\uDC4F"),
    ThumbsUp("\uD83D\uDC4D"),
    Wow("\uD83D\uDE2E"),
}

data class ChatReaction(
    /** Text and not [ChatEmoji], so that a reaction added later still shows. */
    val emoji: String,
    val count: Int,
    val mine: Boolean,
)

/** A member of the chat named in the text. The text holds "@username". */
data class ChatMention(
    val id: String,
    val username: String,
)

/** The start of the message being answered. The server leaves it out once that is unsent. */
data class ChatQuote(
    val id: String,
    val senderId: String,
    val author: String?,
    val body: String?,
    /** The title of a shared game. */
    val title: String?,
    /** Thumbnail URL when the quoted message carried a photo. */
    val image: String? = null,
)

/** Why the viewer can not write to this person. */
enum class ChatRestriction {
    /** The viewer blocked this person. */
    Blocking,

    /** The person takes no messages, or only from some people. */
    Paused,
    Followers,
    Following,
    Verified,
    Country,

    /** A reason this build does not know. Writing is refused all the same. */
    Other,
}
