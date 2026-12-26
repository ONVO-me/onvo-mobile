package me.onvo.feature.rooms.directory

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.PastedGame
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.rooms.RoomEntry
import me.onvo.domain.rooms.RoomFeed
import me.onvo.domain.rooms.RoomFilter
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.rooms.directory.DirectoryContract.Effect
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.feature.rooms.directory.DirectoryContract.Phase
import me.onvo.feature.rooms.directory.DirectoryContract.State
import me.onvo.feature.rooms.parts.LinkReader
import me.onvo.feature.rooms.parts.RoomChoices
import me.onvo.mvi.MviViewModel
import me.onvo.platform.network.NetworkStatus

/** @param onlyGame the page of one game instead of the directory of all. */
class DirectoryViewModel(
    private val onlyGame: String?,
    private val rooms: RoomsRepository,
    private val games: GamesRepository,
    private val choices: RoomChoices,
    session: SessionStore,
    network: NetworkStatus,
    play: PlayCenter,
) : MviViewModel<State, Intent, Effect>(State(isOneGame = onlyGame != null, showsRows = choices.showsRows)) {
    private var feed = RoomFeed()

    /** Where the next games come from. Null at the end of the list. */
    private var next: String? = null
    private val source: PageSource<Game> = games.games(GameQuery(mode = GameQuery.Mode.Online, sort = GameQuery.Sort.Popular))

    /** Changes with every new list. Answers to an older one are dropped. */
    private var generation = 0
    private var refreshing: Job? = null
    private var polling: Job? = null
    private var searching: Job? = null
    private var failures = 0
    private var visible = emptySet<String>()
    private var isAtTop = true

    private val link =
        LinkReader(viewModelScope, games) { game, room ->
            update { copy(isJoiningByLink = false) }
            send(Effect.OpenRoom(game, room))
        }

    init {
        viewModelScope.launch { link.state.collect { update { copy(link = it) } } }
        onlyGame?.let(games::peek)?.let { update { copy(games = persistentListOf(it)) } }
        viewModelScope.launch {
            combine(session.state, network.isOnline, play.nowPlaying) { login, isOnline, playing ->
                Triple(login is SessionState.Member, isOnline, playing?.roomId)
            }.collect { (isMember, isOnline, room) -> update { copy(isMember = isMember, isOnline = isOnline, ownRoom = room) } }
        }
        viewModelScope.launch {
            // The way back into the network is worth a fresh look at once.
            network.isOnline
                .drop(1)
                .distinctUntilChanged()
                .filter { it }
                .collect { refresh() }
        }
        viewModelScope.launch {
            // Who may enter depends on the login, and so do blocked hosts.
            session.state
                .map { (it as? SessionState.Member)?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { refresh() }
        }
        viewModelScope.launch { Strings.language.drop(1).collect { show() } }
        refresh()
    }

    override fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Poll -> poll()
            Intent.Refresh -> refresh()
            Intent.LoadMore -> loadMore()
            is Intent.Visible -> {
                visible = intent.games
                isAtTop = intent.isAtTop
            }
            is Intent.Search -> search(intent.text)
            Intent.ToggleOpenSeats -> setFilter { copy(openSeats = !openSeats) }
            Intent.ToggleGuests -> setFilter { copy(guests = !guests) }
            Intent.ClearFilter -> setFilter { RoomFilter() }
            Intent.ToggleLayout -> {
                choices.showsRows = !state.value.showsRows
                update { copy(showsRows = !showsRows) }
            }
            Intent.ShowArrivals -> {
                feed = feed.showArrivals()
                show()
                send(Effect.ScrollToTop)
            }
            is Intent.ChooseGames -> update { copy(isChoosingGames = intent.isOpen) }
            is Intent.JoinByLink -> {
                if (intent.isOpen) link.type("")
                update { copy(isJoiningByLink = intent.isOpen) }
            }
            is Intent.TypeLink -> link.type(intent.text)
            Intent.RetryLink -> link.retry()
            is Intent.SetGames -> choose(intent.games)
            is Intent.SetGameIds -> chooseIds(intent.ids)
        }
    }

    // Loading

    /** Starts over and puts the rooms in order. What is on screen stays until the answer is there. */
    private fun refresh() {
        generation += 1
        val current = generation
        refreshing?.cancel()
        update {
            copy(
                phase = if (feed.items.isEmpty()) Phase.Loading else phase,
                isRefreshing = feed.items.isNotEmpty(),
                isLoadingMore = false,
            )
        }
        refreshing =
            viewModelScope.launch {
                val answer = if (onlyGame != null || state.value.games.isNotEmpty()) readChosen() else fill(RoomFeed(), null)
                if (generation != current) return@launch
                when (answer) {
                    is AppResult.Success -> {
                        feed = answer.value.feed.arrange()
                        next = answer.value.next
                        failures = 0
                        update { copy(phase = Phase.Loaded, isRefreshing = false) }
                    }
                    is AppResult.Failure -> {
                        if (feed.items.isEmpty()) update { copy(phase = Phase.Failed(answer.error)) } else failures += 1
                        update { copy(isRefreshing = false) }
                    }
                }
                show()
            }
    }

    private class Filled(
        val feed: RoomFeed,
        val next: String?,
    )

    private suspend fun readChosen(): AppResult<Filled, AppError> {
        val chosen =
            state.value.games.ifEmpty {
                when (val game = games.load(onlyGame.orEmpty())) {
                    is AppResult.Failure -> return game
                    is AppResult.Success -> listOf(game.value)
                }
            }
        update { copy(games = chosen.toImmutableList()) }
        return read(chosen) { entries -> Filled(RoomFeed().append(chosen, entries), null) }
    }

    /** Reads page after page of popular games until there are enough rooms for a screen. */
    private suspend fun fill(
        into: RoomFeed,
        from: String?,
    ): AppResult<Filled, AppError> {
        var filled = Filled(into, from)
        repeat(PAGES_PER_TURN) {
            val page =
                when (val answer = source.load(filled.next)) {
                    is AppResult.Failure -> return answer
                    is AppResult.Success -> answer.value
                }
            // The Store already knows which games have no public room.
            val open = page.items.filter { it.publicRooms != 0 }
            when (val answer = read(open) { Filled(filled.feed.append(page.items, it), page.next) }) {
                is AppResult.Failure -> return answer
                is AppResult.Success -> filled = answer.value
            }
            if (page.next == null || page.items.isEmpty()) return AppResult.success(Filled(filled.feed, null))
            if (filled.feed.items.size >= ENOUGH) return AppResult.success(filled)
        }
        return AppResult.success(filled)
    }

    private suspend fun read(
        games: List<Game>,
        into: (List<RoomEntry>) -> Filled,
    ): AppResult<Filled, AppError> {
        if (games.isEmpty()) return AppResult.success(into(emptyList()))
        return when (val answer = rooms.directory(games.map { it.id })) {
            is AppResult.Failure -> answer
            is AppResult.Success -> AppResult.success(into(answer.value.orEmpty()))
        }
    }

    /** Adds the next games below. Also called while a filter leaves only a few rooms. */
    private fun loadMore() {
        val from = next ?: return
        if (state.value.phase != Phase.Loaded || state.value.isLoadingMore || state.value.isRefreshing) return
        val current = generation
        update { copy(isLoadingMore = true) }
        viewModelScope.launch {
            val answer = fill(RoomFeed(), from)
            if (generation != current) return@launch
            when (answer) {
                is AppResult.Success -> {
                    // Page by page, because later refreshes ask in the same portions.
                    val more = answer.value.feed
                    for (page in more.pages) {
                        val ids = page.mapTo(HashSet()) { it.id }
                        val entries = more.items.filter { it.game.id in ids }.map { RoomEntry(it.game.id, it.game.version, it.room) }
                        feed = feed.append(page, entries)
                    }
                    next = answer.value.next
                }
                // Scrolling or the next refresh tries again.
                is AppResult.Failure -> failures += 1
            }
            update { copy(isLoadingMore = false) }
            show()
        }
    }

    /** An invitation that lands in the search field is no search. */
    private fun search(text: String) {
        val pasted = PastedGame.parse(text.trim())?.ref ?: return setFilter { copy(text = text) }
        setFilter { copy(text = "") }
        val room = pasted.room
        if (room != null) send(Effect.OpenRoom(pasted.id, room)) else chooseIds(listOf(pasted.id))
    }

    private fun setFilter(change: RoomFilter.() -> RoomFilter) {
        update { copy(filter = filter.change().let { it.copy(text = it.text.take(GameLimits.search)) }) }
        show()
    }

    /** Looks through more games while a filter leaves few rooms. */
    private fun keepLooking() {
        searching?.cancel()
        val now = state.value
        if (!now.looksFurther || now.phase != Phase.Loaded || now.isLoadingMore) return
        searching =
            viewModelScope.launch {
                // The next letter may already leave more, or nothing at all.
                delay(TYPING)
                loadMore()
            }
    }

    private fun choose(games: List<Game>) {
        update { copy(isChoosingGames = false) }
        if (onlyGame != null || games.map { it.id } == state.value.games.map { it.id }) return
        feed = RoomFeed()
        next = null
        update { copy(games = games.toImmutableList(), phase = Phase.Loading, rooms = persistentListOf(), found = 0, arrivals = 0) }
        refresh()
    }

    private fun chooseIds(ids: List<String>) {
        if (onlyGame != null || ids.isEmpty()) return
        viewModelScope.launch {
            val answer = games.loadCards(ids)
            val found =
                ids
                    .distinct()
                    .take(GameLimits.directoryGames)
                    .mapNotNull(games::peek)
                    .filter { it.isMultiplayer }
            if (found.isNotEmpty()) {
                choose(found)
            } else if (answer is AppResult.Failure) {
                send(Effect.Failed(answer.error))
            }
        }
    }

    // Staying current

    private fun poll() {
        if (state.value.phase != Phase.Loaded || state.value.isRefreshing || !state.value.isOnline || polling?.isActive == true) return
        val current = generation
        polling =
            viewModelScope.launch {
                for (page in feed.pagesShowing(visible, PAGES_PER_POLL)) {
                    if (page.isEmpty()) continue
                    val answer = rooms.directory(page.map { it.id }, isRefresh = true)
                    if (generation != current) return@launch
                    when (answer) {
                        is AppResult.Failure -> {
                            failures += 1
                            return@launch show()
                        }
                        // The server wants fewer questions. That is no failure.
                        is AppResult.Success -> feed = feed.update(answer.value ?: return@launch, page)
                    }
                }
                failures = 0
                // At the top nothing moves away under the finger, so new rooms come in by themselves.
                if (isAtTop) feed = feed.showArrivals()
                show()
            }
    }

    /** Copies the feed to the screen, as the filters leave it. */
    private fun show() {
        val language = Strings.language.value
        update {
            copy(
                rooms = if (filter.isActive) feed.items.filter { filter.matches(it, language) }.toImmutableList() else feed.items,
                found = feed.items.size,
                arrivals = feed.arrivals.count { filter.matches(it, language) },
                hosts = (games.ifEmpty { feed.games.filter { it.isMultiplayer } }).take(HOSTS).toImmutableList(),
                // Without a game that turns guests away the chip would do nothing.
                offersGuestFilter = filter.guests || feed.items.any { !(it.game.allowsGuests && it.room.allowGuests) },
                hasMore = next != null,
                isStale = failures >= STALE,
            )
        }
        keepLooking()
    }

    private companion object {
        const val ENOUGH = 8
        const val PAGES_PER_TURN = 4
        const val PAGES_PER_POLL = 3
        const val HOSTS = 6
        const val STALE = 2
        val TYPING = 350.milliseconds
    }
}
