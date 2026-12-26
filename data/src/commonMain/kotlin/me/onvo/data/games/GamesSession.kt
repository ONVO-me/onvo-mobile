package me.onvo.data.games

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.onvo.data.rooms.InvitesRepositoryImpl
import me.onvo.data.rooms.RoomsRepositoryImpl
import me.onvo.domain.session.SessionScopedCache

/** Ends everything about games, rooms and invitations that belonged to a login. */
class GamesSession(
    private val scope: CoroutineScope,
    private val me: StateFlow<String?>,
    private val book: GameBook,
    private val lists: GameLists,
    private val games: GamesRepositoryImpl,
    private val ratings: RatingsRepositoryImpl,
    private val comments: GameCommentsRepositoryImpl,
    private val library: LibraryRepositoryImpl,
    private val rooms: RoomsRepositoryImpl,
    private val invites: InvitesRepositoryImpl,
) : SessionScopedCache {
    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var last = me.value
            me.collect { now ->
                if (last != null && last != now) clear()
                book.seenBy(now)
                last = now
            }
        }
    }

    override fun clearSession() {
        // Nothing here waits for a request, so it is done when this returns.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { clear() }
    }

    private suspend fun clear() {
        library.clear()
        ratings.clear()
        comments.clear()
        games.clear()
        lists.clear()
        rooms.clear()
        invites.clear()
        // Last, so that nothing above puts an old value back.
        book.clear()
    }
}
