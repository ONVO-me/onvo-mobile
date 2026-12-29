package me.onvo.feature.games.support

import java.lang.reflect.Proxy
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameSearchHistory
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.games.StoreSections
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.Relationships
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.feature.games.state.StoreServer
import me.onvo.platform.network.NetworkStatus

/** Everything of an interface that a test does not expect to be used. */
inline fun <reified T : Any> unused(): T = T::class.java.cast(
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("${T::class.simpleName}.${method.name} is not part of this test")
    },
)

class FakeGames(
    val server: StoreServer = StoreServer(),
) : GamesRepository by unused() {
    /** What changed after a list was loaded. */
    val changed = MutableStateFlow(emptyMap<String, Game>())
    override val unavailable = MutableStateFlow<ImmutableSet<String>>(persistentSetOf())
    override val store = MutableStateFlow(StoreSections())
    var sections = StoreSections()
    val storeLoads = mutableListOf<Boolean>()

    override fun observeAll(games: List<Game>): Flow<ImmutableList<Game>> =
        changed.map { now -> games.map { now[it.id] ?: it }.toImmutableList() }

    override suspend fun loadStore(isForced: Boolean): EmptyResult<AppError> {
        storeLoads += isForced
        store.value = sections.copy(isLoaded = true)
        return AppResult.success(Unit)
    }

    override fun games(query: GameQuery): PageSource<Game> = server.source(query)
}

class FakeLibrary(
    val saved: StoreServer = StoreServer(),
    val played: StoreServer = StoreServer(),
) : LibraryRepository {
    override val savedChanges = MutableStateFlow<ImmutableMap<String, Boolean>>(persistentMapOf())
    override val storedChanges = MutableStateFlow(0)
    override val justPlayed = MutableStateFlow<ImmutableList<String>>(persistentListOf())
    var error: AppError? = null

    override fun saved(query: GameQuery) = saved.source(query)

    override fun played(query: GameQuery) = played.source(query)

    override suspend fun setSaved(
        game: Game,
        isSaved: Boolean,
    ): EmptyResult<AppError> {
        val before = savedChanges.value
        savedChanges.value = (before + (game.id to isSaved)).toPersistentMap()
        error?.let {
            savedChanges.value = before
            return AppResult.failure(it)
        }
        storedChanges.value += 1
        return AppResult.success(Unit)
    }
}

class FakeFollows : FollowsRepository by unused() {
    override val relationships = MutableStateFlow(Relationships())

    override suspend fun loadBlocked() = Unit

    fun block(userId: String) {
        relationships.value = Relationships(blocks = persistentMapOf(userId to true))
    }
}

class FakePlay : PlayCenter by unused() {
    override val stage = MutableStateFlow(PlayStage.None)
    override val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val prefetched = mutableListOf<String>()
    var warmUps = 0

    override fun prefetch(gameId: String) {
        prefetched += gameId
    }

    override fun warmUp() {
        warmUps += 1
    }
}

class FakeNetwork : NetworkStatus {
    override val isOnline = MutableStateFlow(true)
}

class FakeHistory : GameSearchHistory {
    override val words = MutableStateFlow<ImmutableList<String>>(persistentListOf())

    override fun remember(text: String) {
        words.value = (listOf(text.trim()) + words.value.filterNot { it == text.trim() }).toImmutableList()
    }

    override fun forget(word: String) {
        words.value = words.value.filterNot { it == word }.toImmutableList()
    }

    override fun clear() {
        words.value = persistentListOf()
    }
}
