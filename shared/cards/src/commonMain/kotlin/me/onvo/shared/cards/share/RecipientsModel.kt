package me.onvo.shared.cards.share

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.state.Debouncer
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.error
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.PeopleRepository

/** What to send. The same for everybody, and it can change between two taps. */
@Immutable
data class Parcel(
    val text: String,
    val game: GameRef? = null,
)

/** How it goes with one recipient. */
@Immutable
sealed interface SendProgress {
    data object Sending : SendProgress

    data object Sent : SendProgress

    data class Failed(
        val why: OutboxMessage.Failure,
    ) : SendProgress
}

@Immutable
data class RecipientsState(
    val query: String = "",
    val suggested: LoadState<ImmutableList<Recipient>> = LoadState.Idle,
    /** What was found for [query]. Null while nobody searches. */
    val found: LoadState<ImmutableList<Recipient>>? = null,
    val isSearching: Boolean = false,
    val progress: PersistentMap<ChatID, SendProgress> = persistentMapOf(),
    /** Why the last attempt did not arrive. */
    val problem: OutboxMessage.Failure? = null,
)

/**
 * The people and groups of a share sheet, and what was sent to each of them.
 *
 * @param scope a message goes on when the sheet closes, so this is the scope of the app.
 * @param me the own account, which is not offered.
 * @param blocked blocking somebody takes effect here at once.
 */
@Stable
class RecipientsModel(
    private val scope: CoroutineScope,
    private val chats: ChatsRepository,
    private val people: PeopleRepository,
    private val me: String?,
    blocked: Flow<Set<String>>,
) {
    private val shown = MutableStateFlow(RecipientsState())
    private val debounce = Debouncer(scope, 180.milliseconds)

    /** The search as it was understood, without spaces and @. */
    private var wanted: String? = null

    val state: Flow<RecipientsState> =
        combine(shown, blocked) { state, blocked ->
            if (blocked.isEmpty()) {
                state
            } else {
                state.copy(
                    suggested = state.suggested.without(blocked),
                    found = state.found?.without(blocked),
                )
            }
        }

    /** Loads the suggestions once, or again after they failed. */
    fun load() {
        val now = shown.value.suggested
        if (now.value != null || now.isLoading) return
        shown.update { it.copy(suggested = it.suggested.begin()) }
        scope.launch {
            val answer = suggestions()
            shown.update { it.copy(suggested = it.suggested.finish(answer)) }
        }
    }

    private suspend fun suggestions() = coroutineScope {
        val others = async { people.suggested(limit = SUGGESTED) }
        joinAll(chats.direct.load(), chats.groups.load())
        val list = Recipient.suggested(chats.groups.items, chats.direct.items, others.await().getOrNull().orEmpty(), me)
        // One list that failed is no reason to hide the others.
        val error = chats.direct.state.value.error
        if (list.isEmpty() && error != null) AppResult.failure(error) else AppResult.success(list)
    }

    fun search(text: String) {
        shown.update { it.copy(query = text) }
        val next = Recipient.query(text)
        if (next == null) {
            debounce.cancel()
            wanted = null
            shown.update { it.copy(found = null, isSearching = false) }
            return
        }
        if (next == wanted && shown.value.found?.error == null) return
        wanted = next
        // Groups are known already, so they do not wait for the server.
        val known = Recipient.matches(next, chats.groups.items, emptyList(), me)
        shown.update {
            val found = if (known.isEmpty()) it.found?.takeIf { old -> old.value != null } ?: LoadState.Loading else LoadState.Loaded(known)
            it.copy(found = found, isSearching = true)
        }
        debounce { find(next) }
    }

    private suspend fun find(query: String) {
        // The API searches from two letters on.
        val answer = if (query.length < 2) AppResult.success(persistentListOf()) else people.search(query)
        if (wanted != query) return
        val found = Recipient.matches(query, chats.groups.items, answer.getOrNull().orEmpty(), me)
        val error = (answer as? AppResult.Failure)?.error
        shown.update {
            val result = if (found.isEmpty() && error != null) LoadState.Failed(error) else LoadState.Loaded(found)
            it.copy(found = result, isSearching = false)
        }
    }

    /** Sends the parcel, unless it already arrived or is on its way. [onDone] gets the reason when it did not arrive. */
    fun send(
        parcel: Parcel,
        to: Recipient,
        onDone: (OutboxMessage.Failure?) -> Unit = {},
    ) {
        val now = shown.value.progress[to.id]
        if (now == SendProgress.Sending || now == SendProgress.Sent) return
        shown.update { it.copy(progress = it.progress.put(to.id, SendProgress.Sending), problem = null) }
        scope.launch {
            val message = OutboxMessage.to(to.id, parcel.text, parcel.game)
            val error = (chats.outbox.deliver(message) as? AppResult.Failure)?.error
            val failure = error?.let { (message.next(it) as? OutboxMessage.Next.Fail)?.why ?: OutboxMessage.Failure.Other }
            shown.update {
                it.copy(progress = it.progress.put(to.id, failure?.let(SendProgress::Failed) ?: SendProgress.Sent), problem = failure)
            }
            onDone(failure)
        }
    }

    private fun LoadState<ImmutableList<Recipient>>.without(blocked: Set<String>): LoadState<ImmutableList<Recipient>> =
        value?.let { list -> LoadState.Loaded(list.filterNot { (it.id as? ChatID.Direct)?.userId in blocked }.toImmutableList()) } ?: this

    private companion object {
        const val SUGGESTED = 8
    }
}
