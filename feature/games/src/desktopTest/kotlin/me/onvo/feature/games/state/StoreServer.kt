package me.onvo.feature.games.state

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameQuery

fun game(
    id: String,
    creator: String = "ana",
    votes: Int = 0,
    saved: Boolean? = null,
    online: Boolean = true,
) = Game(
    id = id,
    version = 1,
    manifest = GameManifest(title = "Game $id", category = GameCategory.Puzzle, online = online, capacity = 4),
    creator = creator,
    creatorProfile = GameCreator(id = "$creator-id", displayName = "Ana"),
    ratingCount = votes,
    saved = saved,
)

fun gamesOf(vararg ids: String): List<Game> = ids.map { game(it) }

/** Answers of a pretended server that a test can change, and what it was asked. */
class StoreServer {
    val answers = mutableMapOf<GameQuery, List<Game>>()
    val asked = mutableListOf<GameQuery>()
    var error: AppError? = null
    private val held = mutableMapOf<GameQuery, CompletableDeferred<Unit>>()

    fun source(query: GameQuery): PageSource<Game> = PageSource {
        asked += query
        held[query]?.await()
        error?.let { AppResult.failure(it) } ?: AppResult.success(Page(answers[query].orEmpty()))
    }

    /** Answers to this query wait until [release]. */
    fun hold(query: GameQuery) {
        held[query] = CompletableDeferred()
    }

    fun release(query: GameQuery) {
        held.remove(query)?.complete(Unit)
    }
}

class TestClock : Clock {
    private var time = Instant.fromEpochSeconds(1_800_000_000)

    override fun now() = time

    fun advance(by: Duration) {
        time += by
    }
}
