package me.onvo.data.games

import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits

/**
 * Loads single games. A feed that draws ten game cards at once asks the server once: cards that
 * ask within a few milliseconds travel together.
 */
internal class CardLoader(
    private val api: Api,
    private val book: GameBook,
    private val scope: CoroutineScope,
) {
    private val shared = Shared<String, Game>(scope)
    private val lock = Mutex()
    private val waiting = LinkedHashMap<String, CompletableDeferred<AppResult<Game, AppError>>>()

    /** An older server does not know the question for several games. */
    @Volatile
    private var hasBatches = true

    private val failures = MutableStateFlow<PersistentMap<String, AppError>>(persistentMapOf())

    /** Why the last request for a game failed. "Not found" also hides a game that is known. */
    val problems: StateFlow<PersistentMap<String, AppError>> = failures.asStateFlow()

    suspend fun clear() {
        shared.clear()
        failures.value = persistentMapOf()
        lock.withLock {
            waiting.values.forEach { it.complete(AppResult.failure(AppError.Unknown())) }
            waiting.clear()
        }
    }

    /** Asks for exactly this game now. */
    suspend fun load(id: String): AppResult<Game, AppError> {
        if (!GameID.isValid(id)) return AppResult.failure(notFound)
        return shared.run(id) { note(id, single(id)) }
    }

    /** Asks unless the last answer is young, whether it was good or bad. */
    suspend fun loadIfOld(id: String): AppResult<Game, AppError> {
        if (!GameID.isValid(id)) return AppResult.failure(notFound)
        val known = book[id]
        val problem = failures.value[id]
        if (problem != null && problem.isNotFound && isYoung(id)) return AppResult.failure(problem)
        if (known != null && problem == null && isYoung(id)) return AppResult.success(known)
        if (GameID.isLink(id) || !hasBatches) return load(id)
        return shared.run(id) { together(id) }
    }

    suspend fun loadIfOld(ids: Collection<String>): AppResult<Unit, AppError> = coroutineScope {
        val answers = ids.distinct().map { id -> async { loadIfOld(id) } }.awaitAll()
        answers.firstOrNull { it is AppResult.Failure && !it.error.isNotFound } as? AppResult.Failure ?: AppResult.success(Unit)
    }

    /** The card of the last visit, for the time until the server answers. */
    suspend fun remember(id: String) {
        // A link may have been turned off since, so nothing is kept of it.
        if (book[id] != null || GameID.isLink(id) || !GameID.isValid(id)) return
        api.cached(request(id)) { it.game() }?.let { book.remember(listOf(it)) }
    }

    private suspend fun isYoung(id: String): Boolean {
        val asked = lock.withLock { askedAt[id] } ?: Long.MIN_VALUE
        val read = book.age(id)?.let { book.now() - it } ?: Long.MIN_VALUE
        val last = maxOf(asked, read)
        return last > book.expiredAt && book.now() - last < FRESH.inWholeMilliseconds
    }

    private val askedAt = HashMap<String, Long>()

    private suspend fun note(
        id: String,
        answer: AppResult<Game, AppError>,
    ): AppResult<Game, AppError> {
        lock.withLock { askedAt[id] = book.now() }
        failures.update { if (answer is AppResult.Failure) it.put(id, answer.error) else it.remove(id) }
        return answer
    }

    /** Lists bring games too. One that is there again is not missing any more. */
    fun found(games: List<Game>) {
        if (failures.value.isNotEmpty()) failures.update { known -> games.fold(known) { all, game -> all.remove(game.id) } }
    }

    private suspend fun single(id: String): AppResult<Game, AppError> {
        val since = book.now()
        // A game that may be gone must not look alive because an old copy of it exists.
        return when (val answer = api.fresh(request(id)) { it.game() }) {
            is AppResult.Success -> AppResult.success(book.take(answer.value, since))
            is AppResult.Failure -> answer
        }
    }

    // A private link can be turned off at any time, so it is never kept.
    private fun request(id: String) =
        if (GameID.isLink(id)) ApiRequest.get("games/$id/live", auth = Auth.None) else ApiRequest.get("games/$id", cached = true)

    private suspend fun together(id: String): AppResult<Game, AppError> {
        val answer = CompletableDeferred<AppResult<Game, AppError>>()
        val isFirst =
            lock.withLock {
                waiting[id] = answer
                waiting.size == 1
            }
        if (isFirst) {
            scope.launch {
                delay(GATHERING)
                val all = lock.withLock { waiting.toMap().also { waiting.clear() } }
                all.entries.chunked(GameLimits.directoryGames).forEach { part -> launch { batch(part.associate { it.key to it.value }) } }
            }
        }
        return note(id, answer.await())
    }

    private suspend fun batch(cards: Map<String, CompletableDeferred<AppResult<Game, AppError>>>) {
        try {
            if (cards.size == 1) {
                val (id, card) = cards.entries.first()
                card.complete(single(id))
                return
            }
            val since = book.now()
            // The raw rows too: a row that can not be read is a failure and not a missing game.
            val request = ApiRequest.get("games", "games" to cards.keys.joinToString(","), "limit" to cards.size)
            val named = HashSet<String>()
            val answer =
                api.load(request) { row ->
                    if ("items" !in row) row.missing("items")
                    row.list("items") { item ->
                        item.string("game")?.let(named::add)
                        item.game()
                    }
                }
            when (answer) {
                is AppResult.Success -> {
                    val games = book.take(answer.value, since).associateBy { it.id }
                    for ((id, card) in cards) {
                        val problem = if (id in named) AppError.Network.Serialization() else notFound
                        card.complete(games[id]?.let { AppResult.success(it) } ?: AppResult.failure(problem))
                    }
                }

                is AppResult.Failure -> {
                    if (answer.error.status !in UNKNOWN_QUESTION) return cards.values.forEach { it.complete(answer) }
                    hasBatches = false
                    coroutineScope { cards.forEach { (id, card) -> launch { card.complete(single(id)) } } }
                }
            }
        } finally {
            // Nobody waits forever, whatever happened to the request.
            cards.values.forEach { it.complete(AppResult.failure(AppError.Unknown())) }
        }
    }

    companion object {
        val notFound: AppError = AppError.Network.ClientError(404)
        private val FRESH = 1.minutes
        private val GATHERING = 25.milliseconds
        private val UNKNOWN_QUESTION = setOf(400, 404, 422)
    }
}
