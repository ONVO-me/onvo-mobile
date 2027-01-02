package me.onvo.domain.chats

import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.PastedGame

/** Rules for the words in a chat. All clients share the patterns, so all of them link the same words. */
object ChatText {
    private val mention = Regex("""(?<![\p{L}\p{N}_@])@([a-zA-Z0-9_]{2,30})(?![\p{L}\p{N}_])""")
    private val typing = Regex("""(?:^|[^\p{L}\p{N}_@])@([a-zA-Z0-9_]{0,30})$""")
    private val page = Regex("""^/(?:[A-Za-z0-9_.-]+(?:/msg/[0-9]+|\?story=[0-9]+|#message)|games/link_[a-f0-9]+)$""")

    data class Mention(
        val range: IntRange,
        val person: ChatMention,
    )

    /** Only people the server resolved are links, and only while they are in the chat. */
    fun mentions(
        text: String,
        tagged: List<ChatMention>,
        present: Set<String>,
    ): List<Mention> {
        if (tagged.isEmpty()) return emptyList()
        return names(text).mapNotNull { (range, name) ->
            tagged.firstOrNull { it.username.lowercase() == name }?.takeIf { it.id in present }?.let { Mention(range, it) }
        }
    }

    /** Whom the server will find in a text that is still on its way. */
    fun tagged(
        text: String,
        members: List<ChatMention>,
    ): List<ChatMention> {
        if ('@' !in text) return emptyList()
        val names = names(text).mapTo(HashSet()) { it.second }
        return members.filter { it.username.lowercase() in names }
    }

    private fun names(text: String): List<Pair<IntRange, String>> =
        mention.findAll(text).map { it.range to it.groupValues[1].lowercase() }.toList()

    // Writing

    /** The part of a name that is being typed at the end of the text, or null. */
    fun mentionQuery(text: String): String? = typing
        .find(text)
        ?.groupValues
        ?.get(1)
        ?.lowercase()

    /** Puts a chosen name in the place of the letters typed so far. */
    fun completing(
        text: String,
        username: String,
    ): String {
        val query = mentionQuery(text) ?: return text
        return text.dropLast(query.length + 1) + "@" + username + " "
    }

    /** The text with an "@" that starts a new name. */
    fun startingMention(text: String): String = when {
        mentionQuery(text) == "" -> text
        text.isEmpty() || text.last().isWhitespace() -> "$text@"
        else -> "$text @"
    }

    // Reading

    /**
     * True for a message that is exactly one ONVO address, which may open. Chat text comes from
     * strangers, so every other address stays plain text.
     */
    fun isAddress(
        text: String,
        site: String = GameAddress.SITE,
    ): Boolean {
        val origin = site.trimEnd('/')
        return text.startsWith("$origin/") && page.matches(text.substring(origin.length))
    }

    /** One to three emoji and nothing else. */
    fun isOnlyEmoji(text: String): Boolean {
        // The longest joined emoji have about 15 units.
        if (text.isEmpty() || text.length > 60) return false
        val characters = Graphemes.split(text)
        return characters.size <= 3 && characters.all(Graphemes::isEmoji)
    }
}

/** What a bubble shows: the words, and a card for a shared or pasted game, photo or page. */
data class ChatContent(
    val text: String?,
    val card: GameRef?,
    val image: ChatImage? = null,
    val page: PastedPage? = null,
) {
    companion object {
        /** [site] is the web address of ONVO, such as `https://onvo.me`. */
        fun of(
            message: ChatMessage,
            site: String = GameAddress.SITE,
            parsePage: (String) -> PastedPage? = { null },
        ): ChatContent {
            val body = message.body?.takeUnless { it.isBlank() }
            if (message.game != null || message.image != null || body == null) return ChatContent(body, message.game, message.image)
            PastedGame.trailing(body, site)?.let { found ->
                return ChatContent(found.caption.ifEmpty { null }, found.game.ref, null)
            }
            PastedPage.trailing(body, parsePage)?.let { found ->
                return ChatContent(found.caption.ifEmpty { null }, null, null, found.page)
            }
            return ChatContent(body, null, null)
        }
    }
}
