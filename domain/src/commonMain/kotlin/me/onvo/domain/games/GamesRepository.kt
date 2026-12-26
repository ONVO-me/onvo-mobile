package me.onvo.domain.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState

/**
 * The Store, game pages and everything else that shows a game.
 *
 * There is one [Game] for each ID in the whole app. A save, a vote or a new number shows on
 * every screen that observes it, whoever loaded the game.
 */
interface GamesRepository {
    /** What is known now. For the first frame of a page and for a tapped card. */
    fun peek(id: String): Game?

    /** The game with every change. Null while nobody loaded it. Loads nothing. */
    fun observe(id: String): Flow<Game?>

    /** The same games in the same order, always in their newest form. For lists and shelves. */
    fun observeAll(games: List<Game>): Flow<ImmutableList<Game>>

    /**
     * For a card that names a game: loads it unless the last answer is less than a minute old.
     * Many cards that ask at the same time share one request.
     */
    fun card(id: String): Flow<LoadState<Game>>

    /** Asks the server now, also for a private `link_…` game. */
    suspend fun load(id: String): AppResult<Game, AppError>

    /** Loads the games of these IDs that are not known or old, in as few requests as possible. */
    suspend fun loadCards(ids: Collection<String>): EmptyResult<AppError>

    /**
     * The game page: loads now and every ten seconds while somebody collects it, more slowly
     * while there is no connection. Ends when the game is gone.
     */
    fun live(id: String): Flow<LoadState<Game>>

    /** Games that answered "not found" while a card of them may still be on screen. */
    val unavailable: StateFlow<ImmutableSet<String>>

    // The Store

    /** The shelves above the grid. A shelf that could not be loaded is empty. */
    val store: StateFlow<StoreSections>

    /** @param isForced false reads the shelves only when they are older than a minute. */
    suspend fun loadStore(isForced: Boolean = false): EmptyResult<AppError>

    /** Games that match, page by page. This is the grid, a genre, a search and a creator. */
    fun games(query: GameQuery = GameQuery()): PageSource<Game>

    /** What to go on with below a game page. */
    suspend fun moreLike(game: Game): MoreGames

    // For the player

    /** The files of the live release. */
    suspend fun files(id: String): AppResult<GamePackage, AppError>

    /**
     * Tells that the creator released a new version, for as long as somebody collects it. The
     * first notice is the version that is live now, and the same one can come again after a
     * reconnect: compare it with the one on screen.
     */
    fun releases(id: String): Flow<ReleaseNotice>

    /**
     * Counts a play of a member, at most once in 30 minutes. Does nothing for a private link or
     * a guest.
     */
    suspend fun countPlay(
        id: String,
        version: Int,
    ): EmptyResult<AppError>

    // For the creator

    /** Shows the game first on the profile. A new pin replaces the one before, on every screen. */
    suspend fun setPinned(
        id: String,
        isPinned: Boolean,
    ): EmptyResult<AppError>

    /** @param reason 1 to 500 characters. */
    suspend fun report(
        target: GameReportTarget,
        reason: String,
    ): EmptyResult<AppError>
}

/** What a report is about. */
sealed interface GameReportTarget {
    val game: String

    data class Page(
        override val game: String,
    ) : GameReportTarget

    data class Comment(
        override val game: String,
        val comment: String,
    ) : GameReportTarget

    /** Only public rooms can be reported. */
    data class Room(
        override val game: String,
        val room: String,
    ) : GameReportTarget
}

/** The shelves above the grid of the Store. */
data class StoreSections(
    /** The newest games, for the large pages at the top. */
    val featured: ImmutableList<Game> = persistentListOf(),
    /** Games with votes, best first. Empty when there are fewer than three: that is no ranking. */
    val topRated: ImmutableList<Game> = persistentListOf(),
    /** What people play most. */
    val popular: ImmutableList<Game> = persistentListOf(),
    /** What this member played last. Empty for a guest. */
    val played: ImmutableList<Game> = persistentListOf(),
    /** The server has answered. Until then the place of the shelves is a skeleton. */
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
) {
    val isEmpty: Boolean get() = featured.isEmpty() && topRated.isEmpty() && popular.isEmpty() && played.isEmpty()

    companion object {
        const val FEATURED = 4
        const val RATED = 9
        const val FEWEST_RATED = 3
    }
}

/** Other games below a game page. */
data class MoreGames(
    val games: ImmutableList<Game> = persistentListOf(),
    /** They are by the same creator. Otherwise they are the newest ones of the Store. */
    val isFromCreator: Boolean = false,
)
