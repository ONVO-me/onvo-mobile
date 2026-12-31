package me.onvo.data.chats

import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrElse
import me.onvo.core.result.getOrNull
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatDress
import me.onvo.domain.chats.ChatHistory
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.chats.ChatMention
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatPage
import me.onvo.domain.chats.ChatPhotoUpload
import me.onvo.domain.chats.ChatRestriction
import me.onvo.domain.chats.ChatText
import me.onvo.domain.chats.ChatThread
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.ChatTimeline
import me.onvo.domain.chats.DirectChatState
import me.onvo.domain.chats.OutboxEntry
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository

internal class ChatThreadImpl(
    override val chat: ChatID,
    private val login: ChatLogin,
    private val scope: CoroutineScope,
    person: Author?,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    private val now: () -> Instant = Clock.System::now,
) : ChatThread {
    private val api get() = login.api
    private val outbox get() = login.outbox
    private val viewer: String? = login.login.account

    private val shown = MutableStateFlow(ChatThreadState(chat = chat, viewer = viewer, person = person))
    override val state: StateFlow<ChatThreadState> = shown.asStateFlow()
    private val said = Channel<ChatNotice>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val notices: Flow<ChatNotice> = said.receiveAsFlow()

    private var history = ChatHistory()
    private var direct: DirectChatState? = null
    private var islandMessage: ChatMessage? = null

    /** The account of the other person is gone. */
    private var isGone = false

    /** Changes that the server has not confirmed yet, by message. */
    private val pending = HashMap<String, ChatMessage>()
    private val receipts = HashSet<String>()
    private val seenMentions = HashSet<String>()
    private val handled = HashSet<String>()

    /** The last read of the newest messages worked, so what is on screen is what there is. */
    private var isFresh = false

    /** Reading a group takes its mention off the list, so the list has to be asked first. */
    private var knowsMention = !chat.isGroup
    private var reading: Job? = null
    private var readAgain = false
    private var reads = 0
    private var spots = 0

    init {
        followOutbox()
        followServer()
        scope.launch {
            login.mutedChats.map { it[chat] }.distinctUntilChanged().collect { muted ->
                if (muted != null) shown.update { it.copy(isMuted = muted) }
            }
        }
        scope.launch {
            login.chatDresses
                .map { dresses -> if (chat in dresses) dresses[chat] to true else null to false }
                .distinctUntilChanged()
                .collect { (dress, known) ->
                    if (known) shown.update { it.copy(theme = dress?.theme, background = dress?.background) }
                }
        }
        when (chat) {
            is ChatID.Direct ->
                scope.launch {
                    follows.relationships
                        .map { it.blocks[chat.userId] }
                        .distinctUntilChanged()
                        .collect { if (it != null) blockChanged(it) }
                }

            is ChatID.Group ->
                scope.launch {
                    login.knownGroups.map { it[chat.groupId] }.distinctUntilChanged().collect { group ->
                        if (group != null && group != shown.value.group) {
                            shown.update { it.copy(group = group) }
                            updateLock()
                            show()
                        }
                    }
                }
        }
    }

    // Following

    /** The server tells about news only while somebody looks at the chat. Coming back reads what was missed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun followServer() {
        val topic = if (chat.isGroup) AccountTopics.Groups else AccountTopics.DirectMessages
        val isWatched = shown.subscriptionCount.map { it > 0 }.distinctUntilChanged()
        scope.launch {
            isWatched.flatMapLatest { if (it) login.live.changes(topic) else emptyFlow() }.collect { refresh() }
        }
        // Not at the first look: the screen calls `load` then.
        scope.launch { isWatched.drop(2).collect { if (it && reads > 0) refresh() } }
    }

    private fun followOutbox() {
        scope.launch {
            outbox.state
                .map { it.entries(chat) }
                .distinctUntilChanged()
                .collect(::outboxChanged)
        }
    }

    /** A message went out, waits or failed. */
    private fun outboxChanged(entries: List<OutboxEntry>) {
        show()
        val refused = OutboxMessage.State.Failed(OutboxMessage.Failure.NotAllowed)
        val news =
            entries
                .filter { it.message.state == refused || (it.serverId != null && !it.isOnlyHere) }
                .filter { handled.add("${it.id} ${it.serverId}") }
        when {
            news.isEmpty() -> Unit
            // A refusal can mean that the chat has closed. Its state says why.
            news.any { it.serverId == null } -> scope.launch { refresh() }
            else -> readSoon()
        }
    }

    /** The live connection normally tells about an own change. When it does not, read anyway. */
    private fun readSoon() {
        val before = reads
        scope.launch {
            delay(1200.milliseconds)
            if (reads == before) refresh()
        }
    }

    // Loading

    override suspend fun load() {
        outbox.ready()
        if (shown.value.phase == ChatThreadState.Phase.Loading && history.messages.isEmpty()) {
            val saved = api.saved(chat)
            if (saved != null && history.messages.isEmpty() && shown.value.phase == ChatThreadState.Phase.Loading) {
                take(saved)
                history = history.replacedWith(listOf(saved))
                show()
            }
        }
        if (chat is ChatID.Direct) scope.launch { loadPerson(chat.userId) }
        if (!knowsMention) scope.launch { findMention() }
        val place = login.places.remove(chat)
        refresh()
        if (place != null) show(place)
    }

    /** Calls during a read lead to one more. */
    override suspend fun refresh() {
        reading?.takeIf { it.isActive }?.let {
            readAgain = true
            return it.join()
        }
        val job =
            scope.launch {
                do {
                    readAgain = false
                    readNewest()
                } while (readAgain)
            }
        reading = job
        job.join()
    }

    private suspend fun readNewest() {
        reads += 1
        val page = api.page(chat).getOrElse { return failed(it) }
        history = history.refreshed(page) ?: caughtUp(page) ?: return
        take(page)
        updateLock()
        // The server knows about the block, so nothing that waits can go out any more.
        if (page.direct?.restriction == ChatRestriction.Blocking && outbox.state.value.holdsAnything(chat)) outbox.clear(chat)
        outbox.settle(chat, page.items)
        isFresh = true
        shown.update { it.copy(error = null, phase = ChatThreadState.Phase.Ready) }
        show()
    }

    /** Something in the older part may have changed, so it is read again as far as it was loaded. */
    private suspend fun caughtUp(newest: ChatPage): ChatHistory? {
        val pages = mutableListOf(newest)
        while (pages.size < MAX_STEPS && !history.reaches(pages)) {
            val cursor = pages.last().cursor ?: break
            pages +=
                api.page(chat, cursor = cursor, limit = ChatsApi.LARGE_PAGE).getOrElse {
                    failed(it)
                    return null
                }
        }
        return history.replacedWith(pages)
    }

    private fun failed(error: AppError) {
        isFresh = false
        val isClosed = error !is AppError.Auth.AccountLocked && (error.isNotFound || error.status == 403)
        if (!isClosed) {
            // Without a connection the saved copy is what is known.
            updateLock()
            shown.update {
                val hasNothing = it.lines.isEmpty() && !it.isKnown
                it.copy(error = error, phase = if (hasNothing) ChatThreadState.Phase.Failed else ChatThreadState.Phase.Ready)
            }
            return show()
        }
        history = ChatHistory()
        islandMessage = null
        when (chat) {
            is ChatID.Group -> {
                login.isGone(chat)
                shown.update { it.copy(phase = ChatThreadState.Phase.Gone, error = null) }
            }

            // Nobody has this ID, or it is the viewer's own.
            is ChatID.Direct -> {
                isGone = true
                shown.update { it.copy(phase = ChatThreadState.Phase.Ready, error = null, isKnown = true, lock = ChatLock.Closed) }
            }
        }
        show()
    }

    private fun take(page: ChatPage) {
        if (page.images != null || page.quota != null) {
            shown.update { it.copy(images = page.images ?: it.images, quota = page.quota) }
        }
        page.direct?.let {
            direct = it
            shown.update { s -> s.copy(isRequest = it.isRequest) }
            login.learnedMuted(chat, it.muted)
            login.learnedDress(chat, ChatDress(theme = it.theme, background = it.background))
            if (it.theme != null) scope.launch { login.loadThemes(forTheme = it.theme) }
        }
        page.group?.let { group ->
            shown.update { it.copy(group = group, theme = group.theme, background = group.background) }
            login.learned(group)
            if (group.theme != null) scope.launch { login.loadThemes(forTheme = group.theme) }
        }
    }

    private fun updateLock() {
        val group = shown.value.group
        val direct = direct
        val lock =
            when {
                group != null -> ChatLock.of(group, viewer)
                direct != null -> ChatLock.of(direct, shown.value.isBlocked, isGone)
                else -> return
            }
        shown.update { it.copy(lock = lock, isKnown = true) }
    }

    /** The person's face, and whether the account is still there. */
    private suspend fun loadPerson(userId: String) {
        people
            .load(userId)
            .onSuccess { know(it.author, it.isBlocked, isGone = !it.isAvailable) }
            .onFailure {
                if (!it.isNotFound) return
                isGone = true
                updateLock()
            }
    }

    override fun know(
        person: Author,
        isBlocked: Boolean,
        isGone: Boolean,
    ) {
        this.isGone = isGone
        shown.update { it.copy(person = person, isBlocked = isBlocked) }
        updateLock()
        show()
    }

    /** The person was blocked or unblocked, here or on another screen. */
    private suspend fun blockChanged(isBlocked: Boolean) {
        if (shown.value.isBlocked == isBlocked) return
        shown.update { it.copy(isBlocked = isBlocked) }
        updateLock()
        if (reads > 0) refresh()
    }

    /** The mention may be further up than the loaded messages. The list of groups knows it. */
    private suspend fun findMention() {
        val list = login.groups
        (if (list.state.value.isFirstLoad) list.load() else list.refresh()).join()
        val found = list.items.firstOrNull { it.chat == chat }?.mentionId
        knowsMention = true
        if (found != null && found !in seenMentions) shown.update { it.copy(mention = found) }
        show()
    }

    // Going back

    /** Goes on until a message was added: without a new row nothing would ask again. */
    override suspend fun loadOlder() {
        if (shown.value.isLoadingOlder) return
        shown.update { it.copy(isLoadingOlder = true, olderFailed = false) }
        try {
            repeat(MAX_STEPS) {
                val asked = history
                val cursor = asked.cursor.takeIf { asked.hasMore } ?: return
                val page =
                    api.page(chat, cursor = cursor).getOrElse {
                        shown.update { state -> state.copy(olderFailed = true) }
                        return
                    }
                val next = history.withOlder(page, asked)
                when {
                    next != null -> history = next
                    // The page is newer than what is here, so that has to catch up first.
                    history.cursor == asked.cursor && history.revision == asked.revision -> refresh()
                }
                if (history.messages.size > asked.messages.size) return
            }
        } finally {
            shown.update { it.copy(isLoadingOlder = false) }
            show()
        }
    }

    override suspend fun show(messageId: String) {
        repeat(MAX_STEPS) {
            if (shown.value.line(messageId) != null || !history.hasMore) return@repeat
            loadOlder()
        }
        if (shown.value.line(messageId) == null) {
            val page = api.page(chat, anchor = messageId, limit = 1)
            islandMessage = page.getOrNull()?.items?.firstOrNull { it.id == messageId } ?: islandMessage
            show()
            val error = (page as? AppResult.Failure)?.error
            if (error?.isOffline == true) return say(ChatNotice.NetworkError)
        }
        val line = shown.value.line(messageId) ?: return say(ChatNotice.Unavailable)
        seen(messageId)
        spots += 1
        shown.update { it.copy(spot = ChatThreadState.Spot(line.id, spots)) }
    }

    override fun appeared(line: ChatLine) {
        if (viewer != null && line.message.mentions.any { it.id == viewer }) seen(line.message.id)
    }

    private fun seen(mention: String) {
        seenMentions += mention
        shown.update { if (it.mention == mention) it.copy(mention = null) else it }
    }

    // What is on screen

    /** Puts the server's messages, the outbox and changes on their way together. */
    private fun show() {
        val state = shown.value
        val lines =
            ChatTimeline
                .lines(
                    messages = history.messages.map { pending[it.id] ?: it },
                    chat = chat,
                    viewer = viewer,
                    entries = outbox.state.value.entries(chat),
                    identities = outbox.identities,
                    members = mentionable(state),
                    now = now(),
                ).map { line ->
                    // An accepted message whose row still comes from the outbox.
                    val changed = if (line.entry == null) pending[line.message.id] else null
                    if (changed == null) line else line.copy(message = changed, delivery = line.delivery.takeUnless { changed.removed })
                }
        if (history.messages.any { it.id == islandMessage?.id }) islandMessage = null
        val island = islandMessage?.let { ChatTimeline.lines(listOf(pending[it.id] ?: it), chat, viewer, now = now()).first() }
        shown.update {
            it.copy(
                lines = lines.toImmutableList(),
                // Only the newest message of a chat shows whether it was read.
                island = island?.copy(delivery = null),
                hasOlder = history.hasMore,
                mention = it.mention ?: mention(lines),
                unread = unread(lines),
                phase = if (lines.isNotEmpty() && it.phase in beforeRows) ChatThreadState.Phase.Ready else it.phase,
            )
        }
    }

    private fun mentionable(state: ChatThreadState) = state.others.map { ChatMention(it.id, it.username) }

    private fun mention(lines: List<ChatLine>): String? {
        if (!chat.isGroup || viewer == null) return null
        return lines
            .lastOrNull { line ->
                !line.isMine && !line.message.isSeen && line.message.id !in seenMentions && line.message.mentions.any { it.id == viewer }
            }?.message
            ?.id
    }

    // Read receipts

    private fun unread(lines: List<ChatLine>): String? {
        if (!isFresh || !knowsMention) return null
        return lines
            .lastOrNull { !it.isMine && !it.message.isSeen && !it.message.removed }
            ?.message
            ?.id
            ?.takeUnless { it in receipts }
    }

    override suspend fun markRead(messageId: String): Boolean {
        if (!receipts.add(messageId)) return false
        show()
        val error =
            when (val answer = api.markRead(chat, messageId)) {
                is AppResult.Success -> {
                    login.wasRead(chat, messageId)
                    return true
                }

                is AppResult.Failure -> answer.error
            }
        // A refusal stays one, however often it is asked.
        val status = error.status
        if (status != null && status in 400..499 && status != 401 && status != 429) return false
        scope.launch {
            delay(5.seconds)
            // Now it is unread again, and the screen tries once more.
            receipts -= messageId
            show()
        }
        return false
    }

    // Writing

    override fun send(draft: ChatDraft) {
        if (draft.isEmpty) return
        outbox.setDraft(chat, ChatDraft())
        val after = history.messages.lastOrNull()?.createdAt
        val pictures = draft.pictures.take(MAX_PICTURES_PER_SEND)
        if (pictures.isEmpty()) {
            val message = OutboxMessage.to(chat, draft.text, draft.game, draft.reply, createdAt = now())
            outbox.enqueue(message, after = after)
        } else {
            // Up to 10 pictures: first carries any reply quote, last carries any caption body.
            pictures.forEachIndexed { index, pic ->
                val isFirst = index == 0
                val isLast = index == pictures.lastIndex
                val message =
                    OutboxMessage.to(
                        chat = chat,
                        body = if (isLast) draft.text else null,
                        game = null,
                        reply = if (isFirst) draft.reply else null,
                        picture = pic,
                        createdAt = now(),
                    )
                outbox.enqueue(message, after = after)
            }
            // Optimistically decrement rolling 24h free photo quota.
            shown.update { state ->
                val q = state.quota ?: return@update state
                val left = (q.left - pictures.size).coerceAtLeast(0)
                state.copy(quota = q.copy(left = left))
            }
        }
        show()
    }

    override fun retry(line: ChatLine) {
        line.entry?.let(outbox::retry)
        show()
    }

    override fun discard(line: ChatLine): OutboxMessage? {
        val entry =
            outbox.state.value.entries
                .firstOrNull { it.id == line.entry } ?: return null
        outbox.discard(entry.id)
        show()
        return entry.message
    }

    override suspend fun change(
        line: ChatLine,
        change: ChatChange,
    ): Boolean {
        val entry = line.entry
        if (entry != null) {
            if (line.isSettled) outbox.change(entry, change)
            show()
            return line.isSettled
        }
        val id = line.message.id
        if (id in pending) return false
        val message =
            when (change) {
                is ChatChange.React -> line.message.reacting(change.emoji)
                ChatChange.Unsend -> line.message.unsent()
                is ChatChange.Edit ->
                    line.message.copy(
                        body = change.text.trim(),
                        editedAt = now(),
                        mentions = ChatText.tagged(change.text, mentionable(shown.value)).toImmutableList(),
                    )
            }
        pending[id] = message
        show()
        val request =
            when (change) {
                is ChatChange.React -> ChatChange.React(message.myReaction)
                is ChatChange.Edit -> ChatChange.Edit(change.text.trim())
                ChatChange.Unsend -> change
            }
        try {
            api.change(chat, id, request).getOrElse {
                say(ChatNotice.ActionFailed)
                return false
            }
            if (islandMessage?.id == id) islandMessage = message
            history = history.updated(message)
            // A copy that is still in the outbox gives way to the server's.
            if (history.messages.none { it.id == id }) refresh() else readSoon()
            return true
        } finally {
            pending -= id
            show()
        }
    }

    override suspend fun setMuted(muted: Boolean) {
        login.setMuted(chat, muted).onFailure { say(ChatNotice.NetworkError) }
    }

    override suspend fun setLook(
        theme: String?,
        photo: ChatPhotoUpload?,
    ): AppResult<ChatDress, AppError> = login.setLook(chat, theme, photo)

    override suspend fun accept(): EmptyResult<AppError> {
        val directChat = chat as? ChatID.Direct ?: return AppResult.success(Unit)
        return login.acceptDirect(directChat.userId).onSuccess {
            shown.update { it.copy(isRequest = false) }
            refresh()
        }
    }

    private fun say(notice: ChatNotice) {
        said.trySend(notice)
    }

    private companion object {
        const val MAX_STEPS = 3
        const val MAX_PICTURES_PER_SEND = 10
        val beforeRows = setOf(ChatThreadState.Phase.Loading, ChatThreadState.Phase.Failed)
    }
}
