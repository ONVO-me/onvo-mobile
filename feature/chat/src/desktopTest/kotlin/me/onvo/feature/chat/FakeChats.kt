package me.onvo.feature.chat

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.people.Author

internal const val ME = "p-1"
internal const val OTHER = "p-2"

/** Noon of a day, so that no test crosses midnight. */
internal val noon: Instant = Instant.parse("2026-06-10T12:00:00Z")

internal fun message(
    id: String,
    from: String = OTHER,
    body: String? = "Text $id",
    at: Instant = noon,
    seen: Boolean = true,
) = ChatMessage(id = id, senderId = from, createdAt = at, body = body, isSeen = seen)

internal fun line(
    message: ChatMessage,
    delivery: ChatLine.Delivery? = null,
    heading: ChatLine.Heading? = null,
) = ChatLine(id = "m" + message.id, message = message, isMine = message.senderId == ME, delivery = delivery, heading = heading)

/** An open chat that only does what a test tells it. */
internal class FakeThread(
    override val chat: ChatID,
    person: Author?,
) : ChatThread {
    override val state = MutableStateFlow(ChatThreadState(chat, viewer = ME, person = person))
    val said = Channel<ChatNotice>(Channel.BUFFERED)
    override val notices: Flow<ChatNotice> = said.receiveAsFlow()

    val calls = mutableListOf<String>()
    val sent = mutableListOf<ChatDraft>()

    /** What the server answers to a change. */
    var accepts = true

    /** Set it to let [load] wait. */
    var gate: CompletableDeferred<Unit>? = null
    var onLoad: () -> Unit = {}
    var discarded: OutboxMessage? = null

    fun has(vararg lines: ChatLine) = state.update {
        it.copy(phase = ChatThreadState.Phase.Ready, isKnown = true, lines = lines.toList().toImmutableList())
    }

    override suspend fun load() {
        calls += "load"
        gate?.await()
        onLoad()
    }

    override suspend fun refresh() {
        calls += "refresh"
    }

    override suspend fun loadOlder() {
        calls += "older"
    }

    override suspend fun show(messageId: String) {
        calls += "show $messageId"
    }

    override fun send(draft: ChatDraft) {
        sent += draft
    }

    override fun retry(line: ChatLine) {
        calls += "retry ${line.id}"
    }

    override fun discard(line: ChatLine): OutboxMessage? {
        calls += "discard ${line.id}"
        return discarded
    }

    override suspend fun change(
        line: ChatLine,
        change: ChatChange,
    ): Boolean {
        calls += "$change ${line.id}"
        return accepts
    }

    override suspend fun markRead(messageId: String): Boolean {
        calls += "read $messageId"
        return true
    }

    override fun appeared(line: ChatLine) {
        calls += "appeared ${line.id}"
    }

    override suspend fun setMuted(muted: Boolean) = state.update { it.copy(isMuted = muted) }

    override fun know(
        person: Author,
        isBlocked: Boolean,
        isGone: Boolean,
    ) = state.update { it.copy(person = person, isBlocked = isBlocked) }
}

internal class FakeOutbox : ChatOutbox {
    override val state = MutableStateFlow(OutboxState())

    override suspend fun ready() = Unit

    override fun enqueue(
        message: OutboxMessage,
        after: Instant?,
    ) = Unit

    override fun retry(id: String) = Unit

    override fun discard(id: String) = Unit

    override fun setDraft(
        chat: ChatID,
        draft: ChatDraft,
    ) = state.update { it.copy(drafts = if (draft.isEmpty) it.drafts.remove(chat) else it.drafts.put(chat, draft)) }

    override suspend fun deliver(
        message: OutboxMessage,
        storyId: String?,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override fun clear(chat: ChatID) = Unit

    override fun resume() = Unit

    override suspend fun idle() = Unit
}

internal class FakeChats : ChatsRepository {
    var recent: List<Author> = emptyList()
    val opened = mutableListOf<FakeThread>()

    /** Prepares a chat before anybody looks at it. */
    var onOpen: FakeThread.() -> Unit = {}

    override val direct: PagedList<DirectChat> get() = error("No lists here")
    override val groups: PagedList<GroupChat> get() = error("No lists here")
    override val directGames: PagedList<DirectChat> get() = error("No lists here")
    override val groupGames: PagedList<GroupChat> get() = error("No lists here")
    override val outbox = FakeOutbox()

    override fun open(
        chat: ChatID,
        scope: CoroutineScope,
        person: Author?,
    ): ChatThread = FakeThread(chat, person).also(onOpen).also(opened::add)

    override fun openAt(
        chat: ChatID,
        messageId: String,
    ) = Unit

    override suspend fun setMuted(
        chat: ChatID,
        muted: Boolean,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun markRead(chat: ChatID): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun directShare(messageId: String): AppResult<DirectChat?, AppError> = AppResult.success(null)

    override suspend fun groupShare(messageId: String): AppResult<GroupChat?, AppError> = AppResult.success(null)

    override fun recentPeople(): List<Author> = recent
}

internal class FakeGroups : GroupsRepository {
    var refuses: AppError? = null

    override fun peek(groupId: String): ChatGroup? = null

    override fun observe(groupId: String): Flow<ChatGroup?> = flowOf(null)

    override suspend fun load(groupId: String): AppResult<ChatGroup, AppError> = AppResult.failure(AppError.Network.NoConnection())

    override suspend fun create(
        name: String,
        members: List<String>,
    ): AppResult<String, AppError> = AppResult.success("g")

    override suspend fun add(
        groupId: String,
        members: List<String>,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun remove(
        groupId: String,
        userId: String,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun leaving(groupId: String): AppResult<GroupLeaving, AppError> = AppResult.success(GroupLeaving.Member)

    override suspend fun leave(groupId: String): EmptyResult<AppError> = refuses?.let { AppResult.failure(it) } ?: AppResult.success(Unit)
}
