package me.onvo.data.chats

import kotlin.time.Instant
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import me.onvo.data.api.ApiJson
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.OutboxEntry
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.chats.QueuedPicture
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind

/** What the outbox keeps on disk. The names in it must stay readable for later versions of the app. */
@Serializable
internal class OutboxArchive(
    private val entries: List<Entry> = emptyList(),
    private val drafts: Map<String, Draft> = emptyMap(),
) {
    @Serializable
    class Entry(
        val id: String,
        val chat: String,
        val body: String? = null,
        val game: Game? = null,
        val reply: Quote? = null,
        val picture: Picture? = null,
        val createdAt: Instant,
        val state: String = "",
        val attempts: Int = 0,
        val after: Instant? = null,
        val serverId: String? = null,
        val retriedAt: Instant? = null,
        val reaction: String? = null,
        val editedAt: Instant? = null,
        val isRemoved: Boolean = false,
    )

    @Serializable
    class Draft(
        val text: String = "",
        val reply: Quote? = null,
        val game: Game? = null,
        val pictures: List<Picture> = emptyList(),
    )

    @Serializable
    class Picture(
        val file: String,
        val width: Int,
        val height: Int,
        val uploadId: String? = null,
    )

    @Serializable
    class Quote(
        val id: String,
        val senderId: String,
        val author: String? = null,
        val body: String? = null,
        val title: String? = null,
        val image: String? = null,
    )

    @Serializable
    class Game(
        val id: String,
        val kind: String? = null,
        val version: Int? = null,
        val room: String? = null,
        val shot: Int = 0,
        val title: String? = null,
        val image: String? = null,
        val creator: String? = null,
        val link: String? = null,
    )

    val state: OutboxState
        get() =
            OutboxState(
                entries = entries.mapNotNull { it.entry() },
                drafts = drafts.mapNotNull { (key, draft) -> chat(key)?.let { it to draft.draft() } }.toMap().toPersistentMap(),
            )

    fun text(): String = ApiJson.encodeToString(this)

    companion object {
        /** Null when there is nothing to keep. */
        fun of(state: OutboxState): OutboxArchive? {
            // The server's copy takes the place of an accepted message.
            val entries = state.entries.filter { it.serverId == null || it.isOnlyHere }
            if (entries.isEmpty() && state.drafts.isEmpty()) return null
            return OutboxArchive(entries.map(::entry), state.drafts.entries.associate { key(it.key) to draft(it.value) })
        }

        fun read(text: String): OutboxArchive? = try {
            ApiJson.decodeFromString<OutboxArchive>(text)
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun key(chat: ChatID) = if (chat.isGroup) "group:${chat.value}" else "direct:${chat.value}"

        private fun chat(key: String): ChatID? {
            val id = key.substringAfter(':').ifEmpty { return null }
            return when (key.substringBefore(':')) {
                "group" -> ChatID.Group(id)
                "direct" -> ChatID.Direct(id)
                else -> null
            }
        }

        private fun entry(entry: OutboxEntry) = Entry(
            id = entry.id,
            chat = key(entry.chat),
            body = entry.message.body,
            game = entry.message.game?.let(::game),
            reply = entry.message.reply?.let(::quote),
            picture = entry.message.picture?.let(::picture),
            createdAt = entry.message.createdAt,
            state =
                when (val state = entry.message.state) {
                    OutboxMessage.State.Sending, OutboxMessage.State.Waiting -> "waiting"
                    OutboxMessage.State.Sent -> "sent"
                    is OutboxMessage.State.Failed -> "failed:" + state.why.name
                },
            attempts = entry.message.attempts,
            after = entry.after,
            serverId = entry.serverId,
            retriedAt = entry.retriedAt,
            reaction = entry.reaction,
            editedAt = entry.editedAt,
            isRemoved = entry.isRemoved,
        )

        private fun Entry.entry(): OutboxEntry? = OutboxEntry(
            message =
                OutboxMessage(
                    id = id,
                    chat = chat(chat) ?: return null,
                    body = body,
                    game = game?.ref(),
                    reply = reply?.quote(),
                    picture = picture?.queued(),
                    createdAt = createdAt,
                    state =
                        when {
                            state == "sent" -> OutboxMessage.State.Sent
                            state.startsWith("failed:") ->
                                OutboxMessage.State.Failed(
                                    OutboxMessage.Failure.entries.firstOrNull { it.name == state.substringAfter(':') }
                                        ?: OutboxMessage.Failure.Other,
                                )
                            // Nobody knows whether one arrived that was being sent. The same ID makes a second attempt safe.
                            else -> OutboxMessage.State.Waiting
                        },
                    attempts = attempts,
                ),
            after = after,
            serverId = serverId,
            retriedAt = retriedAt,
            reaction = reaction,
            editedAt = editedAt,
            isRemoved = isRemoved,
        )

        private fun draft(draft: ChatDraft) =
            Draft(draft.text, draft.reply?.let(::quote), draft.game?.let(::game), draft.pictures.map(::picture))

        private fun Draft.draft() = ChatDraft(text, reply?.quote(), game?.ref(), pictures.map { it.queued() })

        private fun picture(p: QueuedPicture) = Picture(p.file, p.width, p.height, p.uploadId)

        private fun Picture.queued() = QueuedPicture(file, width, height, uploadId)

        private fun quote(quote: ChatQuote) = Quote(quote.id, quote.senderId, quote.author, quote.body, quote.title, quote.image)

        private fun Quote.quote() = ChatQuote(id, senderId, author, body, title, image)

        private fun game(game: GameRef) =
            Game(game.id, game.kind.wire, game.version, game.room, game.shot, game.title, game.image, game.creator, game.link)

        private fun Game.ref() = GameRef(id, GameShareKind.of(kind), version, room, shot, title, image, creator, link)
    }
}
