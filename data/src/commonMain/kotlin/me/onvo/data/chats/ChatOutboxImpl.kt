package me.onvo.data.chats

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrNull
import me.onvo.core.result.map
import me.onvo.data.session.AccountFile
import me.onvo.data.session.LoginScope
import me.onvo.domain.chats.ChatChange
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.OutboxEntry
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository

/** The outbox of one login. It ends with the scope of the login, and then nothing goes out any more. */
internal class ChatOutboxImpl(
    private val login: LoginScope,
    private val api: ChatsApi,
    private val file: AccountFile,
    private val now: () -> Instant = Clock.System::now,
    private val pictures: ChatPictures? = null,
    private val uploads: UploadsRepository? = null,
) : ChatOutbox {
    private class Pause(
        /** Completed to go on earlier. */
        val end: CompletableDeferred<Unit>,
        /** A new connection can not shorten a pause that the server asked for. */
        val endsWithNetwork: Boolean,
    )

    private val shown = MutableStateFlow(OutboxState())
    override val state: StateFlow<OutboxState> = shown.asStateFlow()
    private val entries: List<OutboxEntry> get() = shown.value.entries

    /** Rows keep their identity when the server's copy takes the place of the local one. */
    var identities: Map<String, String> = emptyMap()
        private set

    private val lanes = HashMap<ChatID, Job>()
    private val pauses = HashMap<ChatID, Pause>()
    private val shares = HashMap<ChatID, Share>()

    private data class Share(
        val message: OutboxMessage,
        val storyId: String?,
    )

    private val writing = Mutex()
    private var revision = 0
    private var savedRevision = 0

    private val opening =
        login.scope.launch {
            val account = login.account
            if (account == null) {
                if (login.hasSignedOut) {
                    file.clear()
                    pictures?.removeAll()
                }
                return@launch
            }
            val left = file.open(account)?.let(OutboxArchive::read)?.state
            if (left != null) {
                // Somebody may have written something new in the meantime.
                shown.update { new -> OutboxState(left.entries + new.entries, left.drafts.putAll(new.drafts)) }
            }
            val kept =
                buildSet {
                    shown.value.entries.mapNotNullTo(this) { it.message.picture?.file }
                    shown.value.drafts.values.forEach { d -> d.pictures.mapTo(this) { it.file } }
                }
            pictures?.removeAll(keep = kept)
        }

    init {
        login.scope.launch {
            opening.join()
            startLanes()
        }
    }

    override suspend fun ready() = opening.join()

    // Messages of a chat

    override fun enqueue(
        message: OutboxMessage,
        after: Instant?,
    ) {
        shown.update { it.copy(entries = it.entries + OutboxEntry(message, after)) }
        startLanes()
    }

    override fun retry(id: String) {
        val entry = entries.firstOrNull { it.id == id } ?: return
        val old = entry.message
        when (old.state) {
            OutboxMessage.State.Sent -> return

            OutboxMessage.State.Failed(OutboxMessage.Failure.ReplyGone) ->
                update(id) { OutboxEntry(OutboxMessage.to(old.chat, old.body, old.game, picture = old.picture, createdAt = now()), it.after) }

            else -> {
                update(id) { it.copy(message = old.copy(state = OutboxMessage.State.Sending), retriedAt = now()) }
                pauses[old.chat]?.end?.complete(Unit)
            }
        }
        startLanes()
    }

    override fun discard(id: String) {
        val removed = entries.firstOrNull { it.id == id }?.message?.picture?.file
        shown.update { state -> state.copy(entries = state.entries.filterNot { it.id == id }) }
        if (removed != null) login.scope.launch { pictures?.remove(removed) }
        persist()
    }

    /** Changes a message that exists only on this device. It behaves like all others. */
    fun change(
        id: String,
        change: ChatChange,
    ) {
        if (entries.none { it.id == id && it.isOnlyHere }) return
        update(id) { entry ->
            when (change) {
                is ChatChange.React -> entry.copy(reaction = change.emoji.takeIf { it != entry.reaction })
                is ChatChange.Edit -> entry.copy(message = entry.message.copy(body = change.text.trim()), editedAt = now())
                ChatChange.Unsend -> entry.copy(isRemoved = true)
            }
        }
        persist()
    }

    override fun clear(chat: ChatID) {
        lanes.remove(chat)?.cancel()
        pauses.remove(chat)
        shares.remove(chat)
        val removedFiles =
            buildList {
                entries.filter { it.chat == chat }.mapNotNullTo(this) { it.message.picture?.file }
                shown.value.drafts[chat]?.pictures?.mapTo(this) { it.file }
            }
        shown.update { state -> OutboxState(state.entries.filterNot { it.chat == chat }, state.drafts.remove(chat)) }
        if (removedFiles.isNotEmpty()) login.scope.launch { removedFiles.forEach { pictures?.remove(it) } }
        startLanes()
    }

    /**
     * The newest page of a chat arrived. Accepted messages it holds, and those it is already past,
     * need no local copy any more.
     */
    fun settle(
        chat: ChatID,
        page: List<ChatMessage>,
    ) {
        val ids = page.mapTo(HashSet()) { it.id }
        val newest = page.mapNotNull { it.id.toLongOrNull() }.maxOrNull() ?: 0
        val settled =
            entries.filter { entry ->
                val id = entry.serverId
                entry.chat == chat && id != null && !entry.isOnlyHere && (id in ids || newest > (id.toLongOrNull() ?: Long.MAX_VALUE))
            }
        if (settled.isNotEmpty()) {
            shown.update { it.copy(entries = it.entries - settled.toSet()) }
            val files = settled.mapNotNull { it.message.picture?.file }
            if (files.isNotEmpty()) login.scope.launch { files.forEach { pictures?.remove(it) } }
        }
    }

    override fun setDraft(
        chat: ChatID,
        draft: ChatDraft,
    ) {
        val old = shown.value.drafts
        val next = if (draft.isEmpty) old.remove(chat) else old.put(chat, draft)
        if (next == old) return
        shown.update { it.copy(drafts = next) }
        persist()
    }

    // Sending

    override fun resume() {
        pauses.values.filter { it.endsWithNetwork }.forEach { it.end.complete(Unit) }
        startLanes()
    }

    override suspend fun idle() {
        lanes
            .filterKeys { it !in pauses }
            .values
            .toList()
            .forEach { it.join() }
    }

    private fun startLanes() {
        persist()
        // With another token stored, a lane would end at once and start again without a pause.
        if (!login.scope.isActive || !login.isCurrent()) return
        for (chat in entries.filter { it.isOpen }.map { it.chat }.distinct()) {
            if (chat in lanes) continue
            if (lanes.size - pauses.size >= PARALLEL) return
            // Lazy, because it may run at once and has to find itself in `lanes`.
            val lane =
                login.scope.launch(start = CoroutineStart.LAZY) {
                    opening.join()
                    while (step(chat)) pauses.remove(chat)
                    if (lanes[chat] == currentCoroutineContext().job) lanes.remove(chat)
                    // Another chat may have waited for its turn.
                    startLanes()
                }
            lanes[chat] = lane
            lane.start()
        }
    }

    /** Sends the next message of a chat, and waits when it has to be tried again. False when nothing is left to do. */
    private suspend fun step(chat: ChatID): Boolean {
        val entry = entries.firstOrNull { it.chat == chat && it.isOpen } ?: return false
        if (now() - (entry.retriedAt ?: entry.message.createdAt) >= LIFETIME) {
            fail(entry.id, OutboxMessage.Failure.Other)
            return true
        }
        var message = entry.message.copy(state = OutboxMessage.State.Sending, attempts = entry.message.attempts + 1)
        update(entry.id) { it.copy(message = message) }
        // On disk before the first request, or the end of the process could lose the message.
        persist().join()
        // It would be sent in the name of the next account.
        if (!login.isCurrent()) return false
        val pendingPicture = message.picture
        if (pendingPicture != null && pendingPicture.uploadId == null) {
            val bytes = pictures?.read(pendingPicture.file)
            val uploader = uploads
            if (bytes == null || uploader == null) {
                fail(entry.id, OutboxMessage.Failure.Other)
                return true
            }
            when (val uploaded = uploader.upload(bytes, UploadKind.DmImage)) {
                is AppResult.Failure -> {
                    failed(entry.id, message, uploaded.error)
                    return true
                }
                is AppResult.Success -> {
                    message = message.copy(picture = pendingPicture.copy(uploadId = uploaded.value.id))
                    update(entry.id) { it.copy(message = message) }
                    persist().join()
                }
            }
            if (!login.isCurrent()) return false
        }
        when (val answer = api.send(message)) {
            is AppResult.Success -> accepted(entry.id, answer.value)
            is AppResult.Failure -> {
                // If the server rejected the upload reference (400), clear uploadId so Retry re-uploads.
                val currentPic = message.picture
                if (answer.error.status == 400 && currentPic?.uploadId != null) {
                    message = message.copy(picture = currentPic.copy(uploadId = null))
                    update(entry.id) { it.copy(message = message) }
                }
                failed(entry.id, message, answer.error)
            }
        }
        return true
    }

    private fun accepted(
        id: String,
        serverId: String,
    ) {
        if (serverId != OutboxEntry.NOWHERE) identities = identities + (serverId to id)
        shown.update { state ->
            val next =
                state.entries.map {
                    if (it.id == id) it.copy(message = it.message.copy(state = OutboxMessage.State.Sent), serverId = serverId) else it
                }
            val extra = next.filter { it.isOnlyHere }.dropLast(KEPT)
            state.copy(entries = if (extra.isEmpty()) next else next - extra.toSet())
        }
        persist()
    }

    private fun fail(
        id: String,
        why: OutboxMessage.Failure,
    ) {
        update(id) { it.copy(message = it.message.copy(state = OutboxMessage.State.Failed(why))) }
        persist()
    }

    private suspend fun failed(
        id: String,
        message: OutboxMessage,
        error: AppError,
    ) {
        // Discarded while it was on its way.
        val entry = entries.firstOrNull { it.id == id } ?: return
        when (val next = message.next(error)) {
            is OutboxMessage.Next.Retry -> {
                val isNetwork = error.isOffline || error is AppError.Network.ServerError
                // A server that wants less haste is not a missing connection.
                if (isNetwork) update(id) { it.copy(message = it.message.copy(state = OutboxMessage.State.Waiting)) }
                pause(message.chat, next.after, isNetwork)
            }

            is OutboxMessage.Next.Fail -> {
                // The server looks for the game before it recognizes a repeated message. So a room that
                // closed in the meantime refuses a message that did arrive the first time.
                val mayHaveArrived = message.game != null && message.attempts > 1 && error.status in setOf(404, 409)
                val arrived = if (mayHaveArrived) arrival(entry) else null
                if (arrived != null) accepted(id, arrived) else fail(id, next.why)
            }
        }
    }

    private suspend fun pause(
        chat: ChatID,
        time: Duration,
        endsWithNetwork: Boolean,
    ) {
        val pause = Pause(CompletableDeferred(), endsWithNetwork)
        pauses[chat] = pause
        startLanes()
        withTimeoutOrNull(time) { pause.end.await() }
    }

    private suspend fun arrival(entry: OutboxEntry): String? {
        val page = api.page(entry.chat).getOrNull() ?: return null
        return page.items
            .firstOrNull { message ->
                val isMine =
                    when (val chat = entry.chat) {
                        is ChatID.Direct -> message.senderId != chat.userId
                        is ChatID.Group -> message.senderId == login.account
                    }
                isMine && message.id !in identities && entry.matches(message)
            }?.id
    }

    // Share sheets

    override suspend fun deliver(
        message: OutboxMessage,
        storyId: String?,
    ): EmptyResult<AppError> {
        val last = shares[message.chat]
        val isSame = last != null && last.storyId == storyId && last.message.hasContentOf(message)
        val share = if (last != null && isSame) last else Share(message, storyId)
        shares[message.chat] = share
        val answer = withTimeoutOrNull(SHARE_TIME) { deliver(share) } ?: AppResult.failure(AppError.Network.Timeout())
        if (answer is AppResult.Success) shares.remove(message.chat)
        return answer.map { }
    }

    private fun OutboxMessage.hasContentOf(other: OutboxMessage) = body == other.body && game == other.game && reply == other.reply

    private suspend fun deliver(share: Share): AppResult<String, AppError> {
        var message = share.message
        while (true) {
            message = message.copy(attempts = message.attempts + 1)
            if (!login.isCurrent()) return AppResult.failure(AppError.Auth.SessionExpired())
            val answer = api.send(message, share.storyId)
            val next = (answer as? AppResult.Failure)?.error?.let(message::next)
            if (next !is OutboxMessage.Next.Retry) return answer
            delay(next.after)
        }
    }

    // Disk

    private fun update(
        id: String,
        change: (OutboxEntry) -> OutboxEntry,
    ) = shown.update { state -> state.copy(entries = state.entries.map { if (it.id == id) change(it) else it }) }

    /** Completes when what is known now is on disk. */
    private fun persist(): Job {
        val account = login.account
        revision += 1
        val wanted = revision
        return login.scope.launch {
            // What is on disk has to be read before it is replaced.
            opening.join()
            if (account == null) return@launch
            writing.withLock {
                // Somebody else has just written the same or something newer.
                if (savedRevision >= wanted) return@launch
                val writes = revision
                file.write(account, OutboxArchive.of(shown.value)?.text())
                savedRevision = writes
            }
        }
    }

    private companion object {
        /** After this long nobody expects the message to go out by itself any more. */
        val LIFETIME = 24.hours
        val SHARE_TIME = 20.seconds

        /** Chats that send at the same moment. */
        const val PARALLEL = 2

        /** How many messages that exist only here are kept. */
        const val KEPT = 200
    }
}
