package me.onvo.feature.inbox.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.Debouncer
import me.onvo.core.text.Strings
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.GroupsRepository
import me.onvo.domain.chats.Inbox
import me.onvo.domain.chats.InboxEntry
import me.onvo.domain.chats.InboxFilter
import me.onvo.domain.chats.InboxHold
import me.onvo.domain.chats.InboxPlace
import me.onvo.domain.chats.InboxSearch
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.PeopleSearch
import me.onvo.domain.people.Relationships
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel
import me.onvo.shared.people.handle

/** The Inbox tab: chats, groups and questions in one list. */
class InboxViewModel(
    private val saved: SavedStateHandle,
    private val chats: ChatsRepository,
    groups: GroupsRepository,
    questions: QuestionsRepository,
    private val follows: FollowsRepository,
    private val people: PeopleRepository,
    private val preferences: PreferencesRepository,
    private val session: SessionStore,
    private val badges: AccountBadges,
    live: LiveUpdates,
) : MviViewModel<InboxState, InboxIntent, InboxRowEffect>(InboxState()) {
    /** What the reader chose above the list, and where they are in it. */
    private data class Choice(
        val filter: InboxFilter,
        val query: String,
        /** The rows as they were when the reader left the top. News waits until they come back. */
        val held: ImmutableList<InboxEntry>? = null,
        val people: ImmutableList<Author> = persistentListOf(),
    )

    private val choice =
        MutableStateFlow(
            Choice(
                filter = InboxFilter.of(saved.get<String>(FILTER)),
                query = saved.get<String>(QUERY).orEmpty(),
            ),
        )
    private val place get() = InboxPlace.Filtered(choice.value.filter)

    private val inbox = Inbox(chats, questions, live)
    private val reader = InboxListReader(viewModelScope, inbox) { place }

    /** The rows of the chosen filter as they are now, without a search and nothing held back. */
    private var fresh: ImmutableList<InboxEntry> = persistentListOf()
    private val actions = InboxRowActions(viewModelScope, chats, groups, questions, follows, session, ::send)
    private val typing = Debouncer(viewModelScope, 180.milliseconds)

    init {
        observeRows()
        observeAccount()
        loadTags()
        viewModelScope.launch { chats.loadRequests() }
        viewModelScope.launch { chats.loadThemes() }
        if (choice.value.query.isNotEmpty()) search(choice.value.query)
    }

    private fun loadTags() {
        viewModelScope.launch {
            val res = chats.tags()
            if (res is AppResult.Success) {
                update { copy(tags = res.value.toImmutableList()) }
            }
        }
    }

    private fun selectTag(tag: String?) {
        update { copy(selectedTag = tag, isLoadingFeedback = tag != null, feedbackChats = persistentListOf()) }
        if (tag == null) return
        val game = tag.removePrefix("feedback:")
        viewModelScope.launch {
            val res = chats.feedback(game)?.load(null)
            if (state.value.selectedTag != tag) return@launch
            update {
                copy(
                    isLoadingFeedback = false,
                    feedbackChats = if (res is AppResult.Success) res.value.items.toImmutableList() else persistentListOf(),
                )
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeRows() {
        val rows =
            choice.map { it.filter }.distinctUntilChanged().flatMapLatest { filter ->
                inbox.rows(InboxPlace.Filtered(filter)).map { filter to it }
            }
        combine(choice, rows, chats.outbox.state, reader.activity, session.state) { choice, (filter, all), outbox, activity, session ->
            // For a moment these can still be the rows of the last filter.
            if (filter != choice.filter) return@combine
            fresh = all.entries
            val held = choice.held
            val shown =
                when {
                    choice.query.isNotBlank() -> {
                        val name = Strings.text("inbox.row.anonymous")
                        InboxHold.Held(fresh.filter { InboxSearch.matches(it, choice.query, name) }, hasNews = false)
                    }
                    held != null -> InboxHold.apply(held, fresh)
                    else -> InboxHold.Held(fresh, hasNews = false)
                }
            val drawn = shown.rows.rows(outbox, session.member?.id)
            val list = reader.state(all, drawn, activity)
            update {
                copy(
                    filter = choice.filter,
                    query = choice.query,
                    list = if (choice.query.isBlank() || drawn.isNotEmpty()) list else list.searched(),
                    hasNews = shown.hasNews,
                    people = choice.people.besides(shown.rows),
                )
            }
        }.launchIn(viewModelScope)
    }

    /** Without a match older rows load on request, so there is nothing to wait for. */
    private fun InboxListState.searched() =
        if (phase == InboxListState.Phase.Loading && hasMore) copy(phase = InboxListState.Phase.Empty) else this

    private fun observeAccount() {
        combine(session.state, badges.counts, follows.relationships, actions.confirmation) { session, counts, relationships, confirmation ->
            update {
                copy(
                    viewer = session.member?.author,
                    hasPlus = session.member?.permissions?.isPlus == true,
                    archivedCount = counts.archivedQuestions,
                    sentCount = counts.sentQuestions,
                    notificationCount = counts.notificationBadge,
                    blocked = relationships.blocked,
                    confirmation = confirmation,
                )
            }
        }.launchIn(viewModelScope)
        combine(chats.requestCount, preferences.preferences) { requests, prefs ->
            update {
                copy(
                    requestCount = requests.count,
                    filterRequests = prefs.shown?.inbox?.get(InboxPreference.FilterRequests) == true,
                )
            }
        }.launchIn(viewModelScope)
        // Another account in the same tab starts from the top.
        session.state
            .map { it.member?.id }
            .distinctUntilChanged()
            .onEach {
                choice.update {
                    it.copy(
                        held = null,
                    )
                }
            }.launchIn(viewModelScope)
    }

    override fun onIntent(intent: InboxIntent) {
        when (intent) {
            is InboxIntent.Visible -> reader.setVisible(intent.isVisible)
            is InboxIntent.Choose -> {
                if (state.value.selectedTag != null) update { copy(selectedTag = null, feedbackChats = persistentListOf()) }
                choose(intent.filter)
            }
            is InboxIntent.SelectTag -> selectTag(intent.tag)
            is InboxIntent.Search -> search(intent.query)
            InboxIntent.ClearSearch -> {
                search("")
                choose(InboxFilter.All)
            }
            InboxIntent.Refresh -> {
                choice.update { it.copy(held = null) }
                reader.refresh()
                loadTags()
                viewModelScope.launch { chats.loadRequests() }
                state.value.selectedTag?.let(::selectTag)
            }
            InboxIntent.Retry -> reader.retry()
            InboxIntent.LoadMore -> reader.loadMore()
            is InboxIntent.AtTop -> hold(!intent.isAtTop)
            is InboxIntent.Write -> send(InboxRowEffect.OpenDirect(intent.person.handle))
            is InboxIntent.Row -> actions.onIntent(intent.intent)
        }
    }

    private fun hold(isAway: Boolean) {
        choice.update {
            when {
                !isAway -> it.copy(held = null)
                it.held != null -> it
                else -> it.copy(held = fresh)
            }
        }
    }

    private fun choose(filter: InboxFilter) {
        if (filter == choice.value.filter) return
        saved[FILTER] = filter.id
        saved[QUERY] = ""
        typing.cancel()
        choice.value = Choice(filter, query = "")
        reader.changed()
    }

    // People on ONVO

    private fun search(query: String) {
        saved[QUERY] = query
        val wanted = PeopleSearch.query(query)
        // The API searches from two letters on.
        val isShort = wanted.length < 2
        choice.update { it.copy(query = query, people = if (isShort) persistentListOf() else it.people) }
        if (isShort) typing.cancel() else typing { find(wanted) }
    }

    /** An addition to the results, so a failure only means that it stays away. */
    private suspend fun find(wanted: String) {
        viewModelScope.launch { follows.loadBlocked() }
        val answer = people.search(wanted) as? AppResult.Success ?: return
        if (wanted != PeopleSearch.query(choice.value.query)) return
        val relationships = follows.relationships.value
        val found =
            PeopleSearch
                .ranked(answer.value, wanted) { relationships.follow(it) == FollowState.Following }
                .filterNot { it.id == session.me?.id }
        choice.update { it.copy(people = found.toImmutableList()) }
    }

    /** The ones without a chat among the rows. */
    private fun List<Author>.besides(rows: List<InboxEntry>): ImmutableList<Author> {
        if (isEmpty()) return persistentListOf()
        val known = rows.mapNotNullTo(HashSet()) { (it as? InboxEntry.Direct)?.row?.peer?.id }
        val relationships: Relationships = follows.relationships.value
        return filterNot { it.id in known || relationships.isBlocked(it.id) }.take(MOST_PEOPLE).toImmutableList()
    }

    private companion object {
        const val FILTER = "inbox.filter"
        const val QUERY = "inbox.query"
        const val MOST_PEOPLE = 5
    }
}
