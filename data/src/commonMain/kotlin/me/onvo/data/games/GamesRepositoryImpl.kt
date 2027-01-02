package me.onvo.data.games

import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.status
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.state.Backoff
import me.onvo.core.state.LoadState
import me.onvo.core.text.trimmedTo
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GamePackage
import me.onvo.domain.games.GamePin
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.MoreGames
import me.onvo.domain.games.ReleaseNotice
import me.onvo.domain.games.StoreSections

/**
 * @param scope lives as long as the app.
 * @param me the ID of the member, or null for a guest.
 */
class GamesRepositoryImpl(
    private val api: Api,
    private val book: GameBook,
    private val lists: GameLists,
    private val scope: CoroutineScope,
    private val me: StateFlow<String?>,
    private val releaseNotices: (game: String) -> Flow<ReleaseNotice>,
) : GamesRepository {
    private val cards = CardLoader(api, book, scope)
    private val isMember: Boolean get() = me.value != null

    init {
        lists.onGames = cards::found
    }

    // One game

    override fun peek(id: String): Game? = book[id]

    override fun observe(id: String): Flow<Game?> = book.pages.map { it.games[id] }.distinctUntilChanged()

    override fun observeAll(games: List<Game>): Flow<ImmutableList<Game>> = book.pages
        .map { pages -> games.map { pages.games[it.id] ?: it } }
        .distinctUntilChanged()
        .map { it.toImmutableList() }

    override fun card(id: String): Flow<LoadState<Game>> = channelFlow {
        launch {
            cards.remember(id)
            // Signing in changes the answer: only members learn what they saved.
            me.collectLatest { member ->
                book.seenBy(member)
                cards.loadIfOld(id)
                // The change of the account ended the request, and nobody else asks for this card again.
                if (book[id] == null && cards.problems.value[id] == null) {
                    delay(ANOTHER_LOOK)
                    cards.loadIfOld(id)
                }
            }
        }
        state(id).collect { send(it) }
    }

    override suspend fun load(id: String): AppResult<Game, AppError> = cards.load(id)

    override suspend fun loadCards(ids: Collection<String>): EmptyResult<AppError> = cards.loadIfOld(ids)

    override fun live(id: String): Flow<LoadState<Game>> = channelFlow {
        launch {
            cards.remember(id)
            val backoff = Backoff(first = PAGE_PAUSE, longest = 1.minutes)
            while (true) {
                val answer = cards.load(id)
                when {
                    answer is AppResult.Success -> {
                        backoff.reset()
                        delay(PAGE_PAUSE)
                    }

                    answer is AppResult.Failure && answer.error.isNotFound -> return@launch
                    else -> delay(backoff.next())
                }
            }
        }
        state(id).collect { send(it) }
    }

    private fun state(id: String): Flow<LoadState<Game>> = combine(book.pages, cards.problems) { pages, problems ->
        val game = pages.games[id]
        val problem = problems[id]
        when {
            problem != null && problem.isNotFound -> LoadState.Failed(problem)
            game != null -> LoadState.Loaded(game)
            problem != null -> LoadState.Failed(problem)
            !GameID.isValid(id) -> LoadState.Failed(CardLoader.notFound)
            else -> LoadState.Loading
        }
    }.distinctUntilChanged()

    override val unavailable: StateFlow<ImmutableSet<String>> =
        cards.problems
            .map { problems -> problems.filterValues { it.isNotFound }.keys.toPersistentSet() }
            .stateIn(scope, SharingStarted.Eagerly, persistentSetOf())

    // The Store

    private data class Shelves(
        val featured: List<Game> = emptyList(),
        val rated: List<Game> = emptyList(),
        val popular: List<Game> = emptyList(),
        val played: List<Game> = emptyList(),
        val isLoaded: Boolean = false,
        val isLoading: Boolean = false,
    )

    private val shelves = MutableStateFlow(Shelves())
    private val storeLoads = Shared<Unit, Unit>(scope)

    @Volatile
    private var storeReadAt: Long? = null

    override val store: StateFlow<StoreSections> =
        combine(shelves, book.pages, unavailable) { shelves, pages, gone ->
            fun List<Game>.now() = filter { it.id !in gone }.map { pages.games[it.id] ?: it }
            val rated =
                shelves.rated
                    .now()
                    .filter { it.ratingCount > 0 }
                    .take(StoreSections.RATED)
            StoreSections(
                featured =
                    shelves.featured
                        .now()
                        .take(StoreSections.FEATURED)
                        .toImmutableList(),
                topRated = if (rated.size < StoreSections.FEWEST_RATED) persistentListOf() else rated.toImmutableList(),
                popular =
                    shelves.popular
                        .now()
                        .filter { (it.plays ?: 0) > 0 }
                        .toImmutableList(),
                played = shelves.played.now().toImmutableList(),
                isLoaded = shelves.isLoaded,
                isLoading = shelves.isLoading,
            )
        }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, StoreSections())

    override suspend fun loadStore(isForced: Boolean): EmptyResult<AppError> {
        val readAt = storeReadAt
        val isYoung = readAt != null && readAt > book.expiredAt && book.now() - readAt < STORE_FRESH.inWholeMilliseconds
        if (isYoung && !isForced) return if (isMember) readPlayed() else AppResult.success(Unit)
        return storeLoads.run(Unit) { readShelves() }
    }

    private suspend fun readShelves(): EmptyResult<AppError> = coroutineScope {
        val readsPlayed = isMember
        if (!shelves.value.isLoaded) showSaved(readsPlayed)
        shelves.update { it.copy(isLoading = true) }
        try {
            val featured = async { readFeatured() }
            val rated = async { lists.load(GameLists.Shelf.Store, GameQuery(sort = GameQuery.Sort.Rating)) }
            val popular = async { lists.load(GameLists.Shelf.Store, GameQuery(sort = GameQuery.Sort.Popular)) }
            val played = async { if (readsPlayed) lists.load(GameLists.Shelf.Played, GameQuery()) else AppResult.success(emptyList()) }
            val answers = listOf(featured.await(), rated.await(), popular.await(), played.await())
            shelves.update { old ->
                Shelves(
                    featured = answers[0].or(old.featured),
                    rated = answers[1].or(old.rated),
                    popular = answers[2].or(old.popular),
                    played = answers[3].or(old.played),
                    isLoaded = old.isLoaded || answers[0] is AppResult.Success,
                )
            }
            val failure = answers.firstOrNull { it is AppResult.Failure } as? AppResult.Failure
            if (failure == null) storeReadAt = book.now()
            failure ?: AppResult.success(Unit)
        } finally {
            shelves.update { it.copy(isLoading = false) }
        }
    }

    /** The server selects eligible artwork and ordering. Only older servers need the poster heuristic. */
    private suspend fun readFeatured(): AppResult<List<Game>, AppError> {
        val banners = lists.load(GameLists.Shelf.Featured, GameQuery())
        if (banners is AppResult.Failure && (banners.error.status == 404 || banners.error.status == 405)) {
            return lists.load(GameLists.Shelf.Store, GameQuery()).map { it.postersFirst() }
        }
        return banners
    }

    /** What the last visit showed, until the server answers. */
    private suspend fun showSaved(readsPlayed: Boolean) {
        val featured =
            lists.saved(GameLists.Shelf.Featured, GameQuery())
                ?: lists.saved(GameLists.Shelf.Store, GameQuery())?.postersFirst()
                ?: return
        val old =
            Shelves(
                featured = featured,
                rated = lists.saved(GameLists.Shelf.Store, GameQuery(sort = GameQuery.Sort.Rating)).orEmpty(),
                popular = lists.saved(GameLists.Shelf.Store, GameQuery(sort = GameQuery.Sort.Popular)).orEmpty(),
                played = if (readsPlayed) lists.saved(GameLists.Shelf.Played, GameQuery()).orEmpty() else emptyList(),
                isLoaded = true,
            )
        shelves.update { if (it.isLoaded) it else old }
    }

    /** Something may have been played since the last look at the Store. */
    private suspend fun readPlayed(): EmptyResult<AppError> {
        if (!lists.hasNewPlays()) return AppResult.success(Unit)
        return when (val answer = lists.load(GameLists.Shelf.Played, GameQuery())) {
            is AppResult.Success -> {
                shelves.update { it.copy(played = answer.value) }
                AppResult.success(Unit)
            }

            is AppResult.Failure -> answer
        }
    }

    private fun AppResult<List<Game>, AppError>.or(old: List<Game>): List<Game> = (this as? AppResult.Success)?.value ?: old

    override fun games(query: GameQuery): PageSource<Game> = lists.source(GameLists.Shelf.Store, query)

    override suspend fun moreLike(game: Game): MoreGames {
        if (game.isLink) return MoreGames()
        val own = lists.load(GameLists.Shelf.Store, GameQuery(creator = game.creator), limit = MORE_OF_CREATOR).or(emptyList())
        val others = own.filter { it.id != game.id }
        if (others.isNotEmpty()) return MoreGames(others.toImmutableList(), isFromCreator = true)
        val newest =
            lists
                .load(GameLists.Shelf.Store, GameQuery(category = game.category), limit = MORE_OF_STORE)
                .or(emptyList())
                .ifEmpty { lists.load(GameLists.Shelf.Store, GameQuery(), limit = MORE_OF_STORE).or(emptyList()) }
        return MoreGames(newest.filter { it.id != game.id }.take(MORE_OF_STORE - 1).toImmutableList())
    }

    // For the player

    override suspend fun files(id: String): AppResult<GamePackage, AppError> {
        if (!GameID.isValid(id)) return AppResult.failure(CardLoader.notFound)
        return api.get("games/$id/play") { it.gamePackage() }
    }

    override fun releases(id: String): Flow<ReleaseNotice> = releaseNotices(id)

    override suspend fun countPlay(
        id: String,
        version: Int,
    ): EmptyResult<AppError> {
        if (GameID.isLink(id) || !isMember) return AppResult.success(Unit)
        val answer = api.put("games/$id/played", jsonBody("version" to version))
        if (answer is AppResult.Success) lists.played(id)
        return answer
    }

    override fun playRecorded(id: String) {
        if (isMember && !GameID.isLink(id)) lists.played(id)
    }

    // For the creator

    override suspend fun setPinned(
        id: String,
        isPinned: Boolean,
        note: String?,
    ): EmptyResult<AppError> {
        val before = book[id]
        val creator = before?.creatorProfile?.id
        book.pin(id, isPinned, note)
        val body =
            if (note != null) {
                jsonBody("pinned" to isPinned, "note" to note)
            } else {
                jsonBody("pinned" to isPinned)
            }
        val answer =
            api.put("games/$id/pin", body) { row ->
                val list = if ("pins" in row) row.list("pins") { it.gamePin() } else null
                list ?: if (isPinned) listOf(GamePin(id, note?.trim()?.ifEmpty { null })) else emptyList()
            }
        when (answer) {
            is AppResult.Success -> {
                if (creator != null) book.applyPins(creator, answer.value)
                book.settleAll(GameBook.Field.Pinned)
                return AppResult.success(Unit)
            }

            is AppResult.Failure -> {
                if (before != null) {
                    book.edit(id, GameBook.Field.Pinned) { it.copy(pinned = before.pinned, pinNote = before.pinNote) }
                }
                book.settleAll(GameBook.Field.Pinned)
                return answer
            }
        }
    }

    override suspend fun sendFeedback(
        game: String,
        body: String,
        clientId: String,
    ): EmptyResult<AppError> = api.post("games/$game/feedback", jsonBody("body" to body, "client_id" to clientId.lowercase()))

    override suspend fun report(
        target: GameReportTarget,
        reason: String,
    ): EmptyResult<AppError> {
        val words = reason.trimmedTo(GameLimits.reportReason)
        if (words.isEmpty()) return AppResult.failure(AppError.Validation.Required("reason"))
        val body =
            when (target) {
                is GameReportTarget.Page -> jsonBody("reason" to words)
                is GameReportTarget.Comment ->
                    jsonBody(
                        "reason" to words,
                        "comment_id" to (target.comment.toLongOrNull() ?: return AppResult.failure(CardLoader.notFound)),
                    )

                is GameReportTarget.Room -> jsonBody("reason" to words, "room_id" to target.room)
            }
        return api.post("games/${target.game}/reports", body)
    }

    /** The end of a login. */
    suspend fun clear() {
        cards.clear()
        storeLoads.clear()
        storeReadAt = null
        shelves.value = Shelves()
    }

    private companion object {
        val PAGE_PAUSE = 10.seconds
        val STORE_FRESH = 1.minutes
        val ANOTHER_LOOK = 1.seconds
        const val MORE_OF_CREATOR = 7
        const val MORE_OF_STORE = 7
    }
}

internal fun ApiRequest.Companion.games(
    path: String,
    query: GameQuery,
    limit: Int,
    offset: Int,
): ApiRequest = get(
    path,
    "q" to query.text.trimmedTo(GameLimits.search).ifEmpty { null },
    "category" to query.category?.wire,
    "online" to if (query.mode == GameQuery.Mode.Online) true else null,
    "solo" to if (query.mode == GameQuery.Mode.Solo) true else null,
    "mode" to if (query.mode == GameQuery.Mode.Interactive) "interactive" else null,
    // A shelf keeps its own order only when no sort is sent.
    "sort" to
        when (query.sort) {
            GameQuery.Sort.Standard -> null
            GameQuery.Sort.Popular -> "popular"
            GameQuery.Sort.Rating -> "rating"
        },
    "creator" to query.creator,
    "limit" to limit,
    "offset" to offset,
    cached = offset == 0,
)

/** A poster is all picture, so games without one wait for the list below, unless there are no others. */
private fun List<Game>.postersFirst(): List<Game> = filter { !it.cover.isNullOrEmpty() }.ifEmpty { this }
