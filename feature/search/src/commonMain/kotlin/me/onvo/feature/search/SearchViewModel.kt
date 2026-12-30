package me.onvo.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.text.Strings
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.PeopleSearch
import me.onvo.domain.people.offered
import me.onvo.domain.posts.Category
import me.onvo.domain.search.SearchRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.isMember
import me.onvo.domain.session.me
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.PublicAddress
import me.onvo.shared.people.handle
import me.onvo.shared.people.search.Finder
import me.onvo.shared.people.search.FinderState

/** People, games and topics in one search, and what is worth a look before anybody types. */
class SearchViewModel(
    private val saved: SavedStateHandle,
    private val search: SearchRepository,
    private val people: PeopleRepository,
    private val follows: FollowsRepository,
    /** The first page of the games that match. */
    private val findGames: suspend (query: String) -> AppResult<ImmutableList<Game>, AppError>,
    private val session: SessionStore,
    private val address: PublicAddress,
    private val isOnline: StateFlow<Boolean>,
    pause: Duration = 250.milliseconds,
) : MviViewModel<SearchState, SearchIntent, SearchEffect>(SearchState()) {
    private val peopleFinder = Finder(viewModelScope, pause, none = persistentListOf<Author>()) { search.people(it) }
    private val gameFinder = Finder(viewModelScope, pause, none = persistentListOf<Game>()) { findGames(it.take(MAX_GAME_TEXT)) }
    private var offers: List<Author> = emptyList()

    init {
        viewModelScope.launch {
            combine(peopleFinder.state, follows.relationships) { found, relationships ->
                found.shown { items ->
                    PeopleSearch
                        .ranked(items.filter { it.id != session.me?.id }, found.query) {
                            relationships.follow(it) == FollowState.Following
                        }.toImmutableList()
                }
            }.distinctUntilChanged().collect { update { copy(people = it) } }
        }
        viewModelScope.launch { gameFinder.state.collect { found -> update { copy(games = found.shown { it }) } } }
        viewModelScope.launch { search.recentPeople.collect { update { copy(recent = it) } } }
        // Somebody followed here stays in place, somebody blocked leaves.
        viewModelScope.launch {
            follows.relationships.map { it.blocked }.distinctUntilChanged().collect { blocked ->
                update { copy(suggested = offers.filter { it.id !in blocked }.toImmutableList()) }
            }
        }
        viewModelScope.launch {
            isOnline.collect { online ->
                val isBack = online && state.value.isOffline
                update { copy(isOffline = !online) }
                if (isBack) retry()
            }
        }
        if (session.isMember) viewModelScope.launch { loadOffers() }
        saved.get<String>(TEXT)?.takeIf { it.isNotEmpty() }?.let(::type)
        saved.get<String>(TAB)?.let { name -> SearchTab.entries.firstOrNull { it.name == name } }?.let { update { copy(tab = it) } }
    }

    override fun onIntent(intent: SearchIntent) {
        when (intent) {
            is SearchIntent.Type -> type(intent.text)
            is SearchIntent.Show -> {
                saved[TAB] = intent.tab.name
                update { copy(tab = intent.tab) }
            }
            SearchIntent.Retry -> retry()
            is SearchIntent.OpenPerson -> {
                search.opened(intent.person)
                send(SearchEffect.Profile(intent.person.handle))
            }
            is SearchIntent.OpenTopic -> send(SearchEffect.Topic(intent.topic.slug))
            SearchIntent.OpenLink -> state.value.link?.let { send(SearchEffect.Link(it)) }
            is SearchIntent.Forget -> search.forget(intent.person.id)
            SearchIntent.ClearRecent -> search.clearRecent()
        }
    }

    private fun retry() {
        if (state.value.people.error != null) peopleFinder.retry()
        if (state.value.games.error != null) gameFinder.retry()
        if (offers.isEmpty() && session.isMember) viewModelScope.launch { loadOffers() }
    }

    private fun type(text: String) {
        saved[TEXT] = text
        val query = PeopleSearch.query(text)
        val link = address.read(text.trim())
        update { copy(text = text, query = query, topics = topicsFor(query), link = link) }
        // An address is no name, and nobody is called like one.
        val words = if (link == null) text else ""
        peopleFinder.typed(words)
        gameFinder.typed(words)
    }

    private suspend fun loadOffers() {
        follows.loadBlocked()
        val people = people.suggested(limit = 30).getOrNull() ?: return
        offers = people.offered(session.me?.id, follows.relationships.value)
        update { copy(suggested = offers.toImmutableList()) }
    }

    private fun <T> FinderState<T>.shown(order: (ImmutableList<T>) -> ImmutableList<T>): Found<T> =
        Found(results?.let(order), isSearching, error)

    internal companion object {
        /** Longer texts are refused. */
        const val MAX_GAME_TEXT = 72
        private const val TEXT = "search.text"
        private const val TAB = "search.tab"

        /** Topics by their name in either language, the ones that begin with the text first. */
        fun topicsFor(query: String): ImmutableList<Category> {
            if (query.length < 2) return persistentListOf()

            val langs = buildSet {
                add("en")
                add("ar")
                add(Strings.language.value)
            }
            fun names(topic: Category) = langs.map { Strings.text("topic.${topic.slug}", it, emptyMap()) }

            fun words(name: String) = name.split(' ', '&').filter { it.isNotEmpty() }
            return Category.entries
                .filter { topic -> names(topic).any { it.contains(query, ignoreCase = true) } }
                .sortedBy { topic ->
                    if (names(topic).any { name -> words(name).any { it.startsWith(query, ignoreCase = true) } }) 0 else 1
                }.toImmutableList()
        }
    }
}
