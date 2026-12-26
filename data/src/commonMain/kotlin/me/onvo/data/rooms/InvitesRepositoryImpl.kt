package me.onvo.data.rooms

import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.state.Backoff
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value
import me.onvo.data.api.Api
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.games.Shared
import me.onvo.data.games.monotonicMillis
import me.onvo.data.games.unlessAccountChanged
import me.onvo.data.settings.KvStore
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.rooms.AnsweredInvite
import me.onvo.domain.rooms.AttachResult
import me.onvo.domain.rooms.InviteAnswer
import me.onvo.domain.rooms.InviteChange
import me.onvo.domain.rooms.InviteSource
import me.onvo.domain.rooms.InvitesRepository
import me.onvo.domain.rooms.OpenedInvite
import me.onvo.domain.rooms.RoomInvite
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member

/**
 * @param scope lives as long as the app.
 * @param updates tells when a room was opened for somebody, null to do without.
 */
class InvitesRepositoryImpl(
    private val api: Api,
    store: KvStore,
    private val session: StateFlow<SessionState>,
    private val scope: CoroutineScope,
    updates: LiveUpdates? = null,
    private val clock: () -> Long = monotonicMillis(),
    private val wallClock: () -> Instant = Clock.System::now,
) : InvitesRepository {
    private data class Entry(
        val state: LoadState<RoomInvite> = LoadState.Idle,
        val readAt: Long? = null,
        /** Grows with every change made here. An answer from before it is dropped. */
        val mark: Int = 0,
        val isChanging: Boolean = false,
    )

    private val entries = MutableStateFlow<PersistentMap<InviteSource, Entry>>(persistentMapOf())
    private val reads = Shared<InviteSource, Unit>(scope)
    private val backoff = Backoff(first = GAP)

    @Volatile
    private var restsUntil = Long.MIN_VALUE

    private val answered = AccountList(store, "answeredInvites", { it.json() }) { it.answeredInvite() }
    private val changed = MutableStateFlow<PersistentMap<InviteSource, InviteChange>>(persistentMapOf())
    private val first = MutableStateFlow<InviteSource?>(null)
    private val news = MutableStateFlow<ImmutableList<OpenedInvite>>(persistentListOf())

    override val changes: StateFlow<ImmutableMap<InviteSource, InviteChange>> = changed.asStateFlow()
    override val firstAnswer: StateFlow<InviteSource?> = first.asStateFlow()
    override val opened: StateFlow<ImmutableList<OpenedInvite>> = news.asStateFlow()

    init {
        answered.follow(session, scope) { items -> items.filter { it.ends > wallClock() } }
        if (updates != null) {
            scope.launch {
                session.map { it.member?.id }.distinctUntilChanged().collectLatest { member ->
                    if (member != null) updates.changes(AccountTopics.Notifications).collect { checkAnswered(isNews = true) }
                }
            }
        }
    }

    // Reading

    override fun live(source: InviteSource): Flow<LoadState<RoomInvite>> = channelFlow {
        launch {
            session.map { it.member?.id }.distinctUntilChanged().collectLatest { member ->
                if (member == null) return@collectLatest
                if (age(source) >= GAP) refresh(source)
                while (true) {
                    delay(LOOK)
                    follow(source)
                }
            }
        }
        combine(entries, session) { entries, session ->
            val state = entries[source]?.state ?: LoadState.Idle
            when {
                session is SessionState.SignedOut || session is SessionState.Guest -> LoadState.Failed(AppError.Auth.SessionExpired())
                state == LoadState.Idle -> LoadState.Loading
                else -> state
            }
        }.distinctUntilChanged().collect { send(it) }
    }

    /** For a card that is still there. Only people with a part in the invitation wait for news. */
    private suspend fun follow(source: InviteSource) {
        when (val state = entries.value[source]?.state ?: LoadState.Idle) {
            LoadState.Idle, LoadState.Loading -> refresh(source)
            is LoadState.Loaded -> if ((state.content.interested || state.content.owner) && age(source) >= POLL) refresh(source)
            // "Over" is final. Everything else may be better now.
            is LoadState.Failed -> if (!state.problem.isNotFound && age(source) >= POLL) refresh(source)
        }
    }

    private fun age(source: InviteSource) = entries.value[source]?.readAt?.let { (clock() - it).milliseconds } ?: FOREVER

    override suspend fun refresh(source: InviteSource) {
        if (session.value.member == null || clock() < restsUntil) return
        reads.run(source) { read(source) }
    }

    private suspend fun read(source: InviteSource): EmptyResult<AppError> {
        val mark = entries.value[source]?.mark ?: 0
        edit(source) { it.copy(state = it.state.begin()) }
        val answer = api.get(source.path) { it.roomInvite() }
        val error = (answer as? AppResult.Failure)?.error
        if (error?.status == 429) {
            restsUntil = clock() + backoff.next(error.retryAfter).inWholeMilliseconds
            // Not an answer about this invitation. The card looks again after the rest.
            edit(source) { if (it.state.isLoading) it.copy(state = LoadState.Idle) else it }
            return answer.map { }
        }
        if (error == null) backoff.reset()
        var isNews = false
        edit(source) {
            isNews = it.mark == mark && !it.isChanging
            when {
                !isNews -> it.copy(readAt = clock())
                // An answer and not a failure: the invitation is over.
                error != null && error.isNotFound -> it.copy(state = LoadState.Failed(error), readAt = clock())
                else -> it.copy(state = it.state.finish(answer), readAt = clock())
            }
        }
        if (isNews && answer is AppResult.Success) settle(source, answer.value)
        if (isNews && error?.isNotFound == true) take(source)
        return answer.map { }
    }

    private fun edit(
        source: InviteSource,
        change: (Entry) -> Entry,
    ) = entries.update { it.put(source, change(it[source] ?: Entry())) }

    // Answering

    override suspend fun setInterested(
        source: InviteSource,
        isOn: Boolean,
        note: AnsweredInvite,
    ): InviteAnswer {
        val before =
            entries.value[source]
                ?.takeIf { !it.isChanging }
                ?.state
                ?.value ?: return InviteAnswer.Accepted
        if (!before.collectsInterest) return InviteAnswer.Accepted
        edit(source) { it.copy(state = LoadState.Loaded(before.withInterest(isOn)), isChanging = true) }
        // Leaving the screen does not lose the answer.
        val work = scope.async { answer(source, isOn, note, before) }
        val result = unlessAccountChanged { AppResult.success(work.await()) }
        return (result as? AppResult.Success)?.value ?: InviteAnswer.Failed
    }

    private suspend fun answer(
        source: InviteSource,
        isOn: Boolean,
        note: AnsweredInvite,
        before: RoomInvite,
    ): InviteAnswer {
        when (val answer = api.put(source.path, jsonBody("interested" to isOn)) { it.roomInvite() }) {
            is AppResult.Success -> {
                changeDone(source) { it.copy(state = LoadState.Loaded(answer.value), readAt = clock()) }
                if (isOn) {
                    first.update { it ?: source }
                    answered.change { items -> (listOf(note) + items.filter { it.source != source }).take(MOST) }
                } else {
                    take(source)
                }
                return InviteAnswer.Accepted
            }

            is AppResult.Failure -> {
                changeDone(source) { it.copy(state = LoadState.Loaded(before)) }
                readAfterChange(source)
                return if (answer.error.isNotFound || answer.error.status == 409) InviteAnswer.Over else InviteAnswer.Failed
            }
        }
    }

    private fun changeDone(
        source: InviteSource,
        change: (Entry) -> Entry = { it },
    ) = edit(source) { change(it).copy(mark = it.mark + 1, isChanging = false) }

    /** A read from before the change may still run and is dropped, so this one starts after it. */
    private suspend fun readAfterChange(source: InviteSource) {
        if (reads.isRunning(source)) refresh(source)
        refresh(source)
    }

    // The side of the sender

    override suspend fun attach(
        source: InviteSource,
        room: String,
        isNew: Boolean,
    ): AttachResult {
        val pauses = ArrayDeque(if (isNew) DIRECTORY_PAUSES else emptyList())
        while (true) {
            val result = attachNow(source, room)
            if (result == AttachResult.Done) {
                changed.update { it.put(source, InviteChange.OpenedRoom(room)) }
                changeDone(source)
                scope.launch { readAfterChange(source) }
            }
            if (result != AttachResult.RoomClosed) return result
            delay(pauses.removeFirstOrNull() ?: return result)
        }
    }

    override suspend fun cancel(source: InviteSource): AttachResult {
        val result = attachNow(source, room = null)
        // It is over anyway, which is what was asked for.
        if (result != AttachResult.Done && result != AttachResult.Outdated) return result
        changed.update { it.put(source, InviteChange.Cancelled) }
        changeDone(source)
        return AttachResult.Done
    }

    private suspend fun attachNow(
        source: InviteSource,
        room: String?,
    ): AttachResult {
        // Null is a value here and not a missing one.
        val body = jsonBody("room_id" to (room ?: JsonNull))
        return when (val answer = unlessAccountChanged { scope.async { api.patch(source.path, body) }.await() }) {
            is AppResult.Success -> AttachResult.Done
            is AppResult.Failure -> attachProblem(answer.error)
        }
    }

    // "The room is open"

    override fun showed(invite: OpenedInvite) = news.update { items -> items.filter { it != invite }.toImmutableList() }

    override suspend fun checkAnswered(isNews: Boolean) {
        val now = wallClock()
        answered.change { items -> items.filter { it.ends > now } }
        for (item in answered.items.value) if (isNews || age(item.source) >= GAP) refresh(item.source)
    }

    private fun settle(
        source: InviteSource,
        invite: RoomInvite,
    ) {
        val room = invite.roomId ?: return
        val item = take(source) ?: return
        if (invite.interested) news.update { (it + OpenedInvite(item, room)).toImmutableList() }
    }

    /** Returns the note, so that its news is told only once. */
    private fun take(source: InviteSource): AnsweredInvite? {
        val item = answered.items.value.firstOrNull { it.source == source } ?: return null
        answered.change { items -> items.filter { it.source != source } }
        return item
    }

    /** The end of a login. */
    suspend fun clear() {
        reads.clear()
        backoff.reset()
        restsUntil = Long.MIN_VALUE
        entries.value = persistentMapOf()
        changed.value = persistentMapOf()
        first.value = null
        news.value = persistentListOf()
    }

    internal companion object {
        /** Until an invitation that comes back on screen is read again. */
        private val GAP = 12.seconds
        private val POLL = 22.seconds
        private val LOOK = 8.seconds
        private val FOREVER = Duration.INFINITE
        private const val MOST = 20

        /** A new room needs a moment until the directory knows it. */
        private val DIRECTORY_PAUSES = listOf(300.milliseconds, 600.milliseconds, 1.seconds, 2.seconds, 2.seconds)

        /** The API uses one code for several reasons, and only its message tells them apart. */
        fun attachProblem(error: AppError): AttachResult {
            fun says(word: String) = error.refusal?.says(word) == true
            return when (error.status) {
                404 -> if (says("invitation")) AttachResult.Outdated else AttachResult.RoomClosed
                409 ->
                    if (says("release")) {
                        AttachResult.Outdated
                    } else if (says("room")) {
                        AttachResult.RoomClosed
                    } else {
                        AttachResult.Failed
                    }
                else -> AttachResult.Failed
            }
        }
    }
}

private val InviteSource.path: String
    get() =
        when (this) {
            is InviteSource.Message -> "game-invites/message/$id"
            is InviteSource.Story -> "game-invites/story/$id"
        }

private fun AnsweredInvite.json() = jsonBody(
    "place" to if (source is InviteSource.Story) "story" else "message",
    "id" to source.id,
    "game" to game,
    "title" to title,
    "host" to host?.let { jsonBody("name" to it.name, "avatar" to it.avatar) },
    "ends" to ends.toString(),
)

private fun JsonRow.answeredInvite(): AnsweredInvite {
    val id = string("id") ?: missing("id")
    return AnsweredInvite(
        source = if (string("place") == "story") InviteSource.Story(id) else InviteSource.Message(id),
        game = string("game") ?: missing("game"),
        title = string("title").orEmpty(),
        host = row("host")?.let { host -> host.text("name")?.let { AnsweredInvite.Host(it, host.text("avatar")) } },
        ends = date("ends") ?: missing("ends"),
    )
}
