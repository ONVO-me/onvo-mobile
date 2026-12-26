package me.onvo.data.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.LibraryRepository

class LibraryRepositoryImpl(
    api: Api,
    private val book: GameBook,
    private val lists: GameLists,
    scope: CoroutineScope,
) : LibraryRepository {
    private val choices = MutableStateFlow<PersistentMap<String, Boolean>>(persistentMapOf())
    private val stored = MutableStateFlow(0)
    private val changes =
        SettledChanges<String, Boolean>(
            scope = scope,
            send = { game, isSaved ->
                api.put("games/$game/library", jsonBody("saved" to isSaved)).also { answer ->
                    if (answer is AppResult.Success) stored.update { it + 1 }
                }
            },
            show = ::show,
            settled = { game, _ -> book.settle(game, GameBook.Field.Saved) },
        )

    override val savedChanges: StateFlow<ImmutableMap<String, Boolean>> = choices.asStateFlow()
    override val storedChanges: StateFlow<Int> = stored.asStateFlow()
    override val justPlayed: StateFlow<ImmutableList<String>> = lists.justPlayed

    override fun saved(query: GameQuery): PageSource<Game> = lists.source(GameLists.Shelf.Saved, query)

    override fun played(query: GameQuery): PageSource<Game> = lists.source(GameLists.Shelf.Played, query)

    override suspend fun setSaved(
        game: Game,
        isSaved: Boolean,
    ): EmptyResult<AppError> {
        book.remember(listOf(game))
        return changes.set(game.id, isSaved, confirmed = { book[game.id]?.saved ?: game.isSaved })
    }

    private fun show(
        game: String,
        isSaved: Boolean,
    ) {
        book.edit(game, GameBook.Field.Saved) { it.copy(saved = isSaved) }
        choices.update { it.put(game, isSaved) }
    }

    /** The end of a login. */
    suspend fun clear() {
        changes.clear()
        choices.value = persistentMapOf()
        stored.value = 0
    }
}
