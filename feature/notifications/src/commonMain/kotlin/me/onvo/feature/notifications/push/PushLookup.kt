package me.onvo.feature.notifications.push

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.text.Strings
import me.onvo.domain.chats.ChatContent
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.questions.QuestionsRepository

/** What the server says about a push when it is asked. */
internal sealed interface PushFinding {
    data class News(
        val details: PushDetails,
    ) : PushFinding

    /** Read, answered or deleted meanwhile, on this device or on another one. */
    data object Settled : PushFinding
}

/**
 * Pushes carry no text of a message, because they pass through other companies. So this device
 * reads the message itself, with its own login. Reading a list never marks anything as read.
 */
internal class PushLookup(
    private val chats: ChatsRepository,
    private val questions: QuestionsRepository,
    private val people: PeopleRepository,
    /** The lists of the repositories live on this one. */
    private val main: CoroutineDispatcher,
    private val site: String = GameAddress.SITE,
) {
    suspend fun find(push: PushMessage): PushFinding = when (val subject = push.subject) {
        is PushSubject.Chat ->
            when (val chat = subject.chat) {
                is ChatID.Direct -> direct(chat, subject.messageId)
                is ChatID.Group -> group(chat, subject.messageId, push.actor)
            }
        is PushSubject.Question -> question(subject.id)
        else -> PushFinding.News(person(push.actor))
    }

    private suspend fun direct(
        chat: ChatID.Direct,
        messageId: String?,
    ): PushFinding {
        val row = chats.direct.fresh { it.peer.id == chat.userId } ?: return PushFinding.News(PushDetails())
        val known = PushDetails(name = row.peer.name, avatarUrl = row.peer.avatarUrl)
        // The list may still be the one from before this message.
        if (!isAtLeast(row.lastMessage.id, messageId)) return PushFinding.News(known)
        if (row.unread == 0) return PushFinding.Settled
        return PushFinding.News(known.with(row.lastMessage, row.unread))
    }

    private suspend fun group(
        chat: ChatID.Group,
        messageId: String?,
        actor: PushActor?,
    ): PushFinding {
        val row = chats.groups.fresh { it.groupId == chat.groupId } ?: return PushFinding.News(person(actor))
        val message = row.lastMessage
        val known = PushDetails(groupName = row.name)
        if (message == null || !isAtLeast(message.id, messageId)) return PushFinding.News(known.copy(name = actor?.name))
        if (row.unread == 0) return PushFinding.Settled
        val sender = message.author
        val named = known.copy(name = sender?.name ?: row.sender, avatarUrl = sender?.avatarUrl)
        return PushFinding.News(named.with(message, row.unread))
    }

    private fun PushDetails.with(
        message: ChatMessage,
        unread: Int,
    ) = copy(
        text = chatWords(message),
        joinUrl = roomUrl(message),
        time = message.createdAt.toEpochMilliseconds(),
        unread = unread,
    )

    private fun roomUrl(message: ChatMessage): String? {
        val game = ChatContent.of(message, site).card?.takeIf { it.kind == GameShareKind.Room } ?: return null
        return game.room?.let { GameAddress.Room(game.id, it).url(site) }
    }

    private suspend fun question(id: String?): PushFinding {
        if (id == null) return PushFinding.News(PushDetails())
        val answer = questions.load(id)
        if (answer is AppResult.Success && answer.value == null) return PushFinding.Settled
        val question = answer.getOrNull() ?: return PushFinding.News(PushDetails())
        val author = question.author
        return PushFinding.News(
            PushDetails(
                name = author?.name,
                avatarUrl = author?.avatarUrl,
                // Harmful words stay covered here as well.
                text = question.body?.takeIf { it.isNotBlank() && !question.isFlagged },
                time = question.createdAt.toEpochMilliseconds(),
            ),
        )
    }

    /** A search and not the profile, because opening a profile counts as a visit. */
    private suspend fun person(actor: PushActor?): PushDetails {
        val id = actor?.id ?: return PushDetails()
        val known = people.peek(id)?.author ?: actor.username?.let { search(it, id) }
        return PushDetails(name = known?.name, avatarUrl = known?.avatarUrl)
    }

    private suspend fun search(
        username: String,
        id: String,
    ): Author? = people.search(username, limit = 5).getOrNull()?.firstOrNull { it.id == id }

    private suspend fun <T> PagedList<T>.fresh(isWanted: (T) -> Boolean): T? = withContext(main) {
        refresh().join()
        items.firstOrNull(isWanted)
    }
}

/** One line for a message, also when it is only a card. */
internal fun chatWords(message: ChatMessage): String {
    val content = ChatContent.of(message)
    content.text?.let { return it }
    val card = content.card
    if (card != null) {
        val game = card.title ?: Strings.text("push.chat.aGame")
        return when (card.kind) {
            GameShareKind.Game -> Strings.text("push.chat.game", "game" to game)
            GameShareKind.Invite -> Strings.text("push.chat.invite", "game" to game)
            GameShareKind.Room -> Strings.text("push.chat.room", "game" to game)
        }
    }
    return Strings.text(
        when {
            message.removed -> "inbox.row.deleted"
            message.hasOtherAttachment -> "push.chat.attachment"
            message.isStoryReply -> "inbox.message.story"
            else -> "push.chat.new"
        },
    )
}
