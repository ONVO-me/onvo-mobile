package me.onvo.shared.people.picker

import androidx.compose.runtime.Stable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.PeopleSearch
import me.onvo.domain.people.Relationships
import me.onvo.shared.people.search.Finder

data class PeoplePickerState(
    val query: String = "",
    /** People of the latest chats. They are on the device, so they do not wait for the server. */
    val recent: ImmutableList<Author> = persistentListOf(),
    val suggested: LoadState<ImmutableList<Author>> = LoadState.Idle,
    /** What the search found. Null while nobody searches. */
    val found: ImmutableList<Author>? = null,
    val isSearching: Boolean = false,
    val searchError: AppError? = null,
    /** In the order they were chosen. */
    val picked: ImmutableList<Author> = persistentListOf(),
    /** How many people can be chosen. */
    val limit: Int = Int.MAX_VALUE,
    /** Chosen people that can not be taken back, such as the ones an invitation went to. */
    val locked: ImmutableSet<String> = persistentSetOf(),
) {
    val hasQuery: Boolean get() = PeopleSearch.query(query).isNotEmpty()
    val isFull: Boolean get() = picked.size >= limit

    fun isPicked(person: Author): Boolean = picked.any { it.id == person.id }

    fun canToggle(person: Author): Boolean = person.id !in locked && (isPicked(person) || !isFull)
}

/**
 * Finds people for a new message, a group, an invitation or a shared game: recent ones,
 * suggestions, and a search. It also keeps who was chosen.
 *
 * @param recent people of the latest chats, the newest first.
 * @param hidden people that are not offered, such as the members of the group already.
 */
@Stable
class PeoplePickerModel(
    private val scope: CoroutineScope,
    private val people: PeopleRepository,
    private val relationships: StateFlow<Relationships>,
    private val me: String?,
    recent: Flow<List<Author>> = flowOf(emptyList()),
    private val hidden: Set<String> = emptySet(),
    limit: Int = Int.MAX_VALUE,
    picked: List<Author> = emptyList(),
) {
    private val shown = MutableStateFlow(PeoplePickerState(limit = limit, picked = picked.toImmutableList()))
    val state: StateFlow<PeoplePickerState> = shown.asStateFlow()

    private var known: List<Author> = emptyList()
    private val suggestions = MutableStateFlow<LoadState<ImmutableList<Author>>>(LoadState.Idle)

    // The API searches from two letters on.
    private val finder = Finder(scope, shortest = 2, none = persistentListOf<Author>()) { people.search(it) }

    init {
        combine(recent, suggestions, finder.state, relationships) { recent, suggested, found, _ ->
            known = offered(recent)
            shown.update { state ->
                val ids = known.mapTo(HashSet()) { it.id }
                state.copy(
                    recent = known.toImmutableList(),
                    suggested =
                        when (suggested) {
                            is LoadState.Loaded -> LoadState.Loaded(offered(suggested.content).filter { it.id !in ids }.toImmutableList())
                            else -> suggested
                        },
                    found = if (found.query.isEmpty()) null else merged(found.query, found.results),
                    isSearching = found.isSearching,
                    searchError = found.error,
                )
            }
        }.launchIn(scope)
    }

    /** Loads the suggestions once. Safe to call on every appearance. */
    fun start() {
        if (suggestions.value.value != null || suggestions.value.isLoading) return
        suggestions.update { it.begin() }
        scope.launch {
            val answer = people.suggested(limit = SUGGESTED)
            suggestions.update { it.finish(answer) }
        }
    }

    fun retry() = if (shown.value.hasQuery) finder.retry() else start()

    fun search(text: String) {
        shown.update { it.copy(query = text) }
        finder.typed(text)
    }

    /** Chooses a person or takes them back. Does nothing when the list is full. */
    fun toggle(person: Author) = shown.update { state ->
        when {
            !state.canToggle(person) -> state
            state.isPicked(person) -> state.copy(picked = state.picked.filter { it.id != person.id }.toImmutableList())
            else -> state.copy(picked = (state.picked + person).toImmutableList())
        }
    }

    fun clear() = shown.update { it.copy(picked = it.picked.filter { person -> person.id in it.locked }.toImmutableList()) }

    /** Keeps these people chosen, for example because their invitation is on its way. */
    fun lock(ids: Set<String>) = shown.update { it.copy(locked = (it.locked + ids).toImmutableSet()) }

    private fun merged(
        query: String,
        results: List<Author>?,
    ): ImmutableList<Author> = PeopleSearch
        .ranked((PeopleSearch.filtered(known, query) + offered(results.orEmpty())).distinctBy { it.id }, query) {
            relationships.value.follow(it) == FollowState.Following
        }.toImmutableList()

    private fun offered(people: List<Author>): List<Author> =
        people.filter { it.id != me && !it.isGuest && it.id !in hidden && !relationships.value.isBlocked(it.id) }

    private companion object {
        const val SUGGESTED = 20
    }
}
