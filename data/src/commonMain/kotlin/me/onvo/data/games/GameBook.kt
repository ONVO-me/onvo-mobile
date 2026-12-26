package me.onvo.data.games

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameViewer

/**
 * The one place that holds games. Every answer of the server and every change made on this device
 * goes through it, so all screens show the same.
 *
 * An answer can be older than what somebody did meanwhile. Each request therefore says when it
 * began, and what was changed after that stays as it is.
 */
class GameBook(
    private val clock: () -> Long = monotonicMillis(),
) {
    /** What can be changed here before the server says it. */
    enum class Field { Saved, Pinned, Votes, Replies, Rooms }

    data class Pages(
        val games: PersistentMap<String, Game> = persistentMapOf(),
        val viewers: PersistentMap<String, GameViewer> = persistentMapOf(),
        /** When the request began that brought the game. */
        internal val readAt: PersistentMap<String, Long> = persistentMapOf(),
        /** Until when a value of this device wins. */
        internal val edits: PersistentMap<Edit, Long> = persistentMapOf(),
        internal val member: String? = null,
        internal val expiredAt: Long = Long.MIN_VALUE,
    )

    data class Edit(
        val game: String,
        val field: Field,
    )

    private val current = MutableStateFlow(Pages())
    val pages: StateFlow<Pages> = current.asStateFlow()

    operator fun get(id: String): Game? = current.value.games[id]

    fun viewer(id: String): GameViewer? = current.value.viewers[id]

    /** Call it right before a request and give it to [take]. */
    fun now(): Long = clock()

    /**
     * Says who looks now. A guest who signs in keeps what is on screen, but the server has other
     * answers for them, so everything known until here is old.
     */
    fun seenBy(member: String?) = current.update {
        if (it.member == member) it else it.copy(member = member, readAt = persistentMapOf(), expiredAt = clock())
    }

    /** Answers from before this moment were for somebody else. */
    val expiredAt: Long get() = current.value.expiredAt

    /** Milliseconds since the last answer, or null when there was none. */
    fun age(id: String): Long? = current.value.readAt[id]?.let { clock() - it }

    fun clear() {
        current.value = Pages()
    }

    // Answers of the server

    /** @return the games as the app shows them from now on. */
    fun take(
        answer: List<Game>,
        since: Long,
    ): List<Game> {
        if (answer.isEmpty()) return answer
        current.update { pages ->
            var games = pages.games
            var readAt = pages.readAt
            for (game in answer) {
                val known = games[game.id]
                // A slow answer must not replace the one to a later question.
                if (known != null && since < (readAt[game.id] ?: Long.MIN_VALUE)) continue
                val merged = if (known == null) game else pages.merge(known, game, since)
                if (merged != known) games = games.put(game.id, merged)
                readAt = readAt.put(game.id, since)
            }
            pages.copy(games = games, readAt = readAt)
        }
        val games = current.value.games
        return answer.map { games[it.id] ?: it }
    }

    fun take(
        game: Game,
        since: Long,
    ): Game = take(listOf(game), since).first()

    /** Something from the last visit. It never replaces what is known. */
    fun remember(old: List<Game>): List<Game> {
        current.update { pages ->
            val news = old.filter { it.id !in pages.games }
            if (news.isEmpty()) pages else pages.copy(games = news.fold(pages.games) { games, game -> games.put(game.id, game) })
        }
        val games = current.value.games
        return old.map { games[it.id] ?: it }
    }

    fun takeViewer(
        game: String,
        viewer: GameViewer,
        since: Long,
    ) = current.update { pages ->
        if (pages.wins(game, Field.Votes, since)) {
            // The own vote is newer. Who made the game does not change.
            val known = pages.viewers[game] ?: return@update pages.copy(viewers = pages.viewers.put(game, viewer))
            pages.copy(viewers = pages.viewers.put(game, known.copy(isCreator = viewer.isCreator)))
        } else {
            pages.copy(viewers = pages.viewers.put(game, viewer))
        }
    }

    private fun Pages.merge(
        known: Game,
        fresh: Game,
        since: Long,
    ): Game {
        fun wins(field: Field) = wins(fresh.id, field, since)
        var next = fresh
        // Only answers for a member say it.
        if (fresh.saved == null || wins(Field.Saved)) next = next.copy(saved = known.saved)
        if (wins(Field.Pinned)) next = next.copy(pinned = known.pinned)
        if (wins(Field.Votes)) {
            next =
                next.copy(
                    ratingAverage = known.ratingAverage,
                    ratingCount = known.ratingCount,
                    ratingDistribution = known.ratingDistribution,
                )
        }
        if (wins(Field.Replies)) next = next.copy(replyCount = known.replyCount)
        if (wins(Field.Rooms)) next = next.copy(publicRooms = known.publicRooms, playersOnline = known.playersOnline)
        return next
    }

    private fun Pages.wins(
        game: String,
        field: Field,
        since: Long,
    ): Boolean = (edits[Edit(game, field)] ?: Long.MIN_VALUE) > since

    // Changes made here

    /** Shows a change that the server does not know yet. It stays until [settle]. */
    fun edit(
        id: String,
        field: Field,
        change: (Game) -> Game,
    ) = edit(id, field, until = Long.MAX_VALUE, change)

    /** Shows something that is newer than any answer that is on its way. */
    fun note(
        id: String,
        field: Field,
        change: (Game) -> Game,
    ) = edit(id, field, until = clock(), change)

    /** The server has the change, or it was taken back. */
    fun settle(
        id: String,
        field: Field,
    ) = current.update { pages ->
        pages.copy(edits = pages.edits.put(Edit(id, field), clock() + SETTLING.inWholeMilliseconds))
    }

    fun editViewer(
        game: String,
        change: (GameViewer) -> GameViewer,
    ) = current.update { pages ->
        pages.copy(viewers = pages.viewers.put(game, change(pages.viewers[game] ?: GameViewer())))
    }

    private fun edit(
        id: String,
        field: Field,
        until: Long,
        change: (Game) -> Game,
    ) = current.update { pages ->
        val known = pages.games[id]
        pages.copy(
            games = if (known == null) pages.games else pages.games.put(id, change(known)),
            edits = pages.edits.put(Edit(id, field), until),
        )
    }

    /** Everything of this kind that waited is decided. */
    fun settleAll(field: Field) = current.update { pages ->
        val until = clock() + SETTLING.inWholeMilliseconds
        val waiting = pages.edits.filter { (edit, end) -> edit.field == field && end == Long.MAX_VALUE }
        pages.copy(edits = pages.edits.putAll(waiting.mapValues { until }))
    }

    /** The game that the creator of this one shows first, as far as it is known. */
    fun pinnedWith(id: String): String? {
        val creator = this[id]?.creatorProfile?.id ?: return null
        return current.value.games.values
            .firstOrNull { it.pinned && it.creatorProfile.id == creator }
            ?.id
    }

    /** A creator has one pinned game at most, so a new pin takes the others away. */
    fun pin(
        id: String,
        isPinned: Boolean,
    ) {
        val creator = this[id]?.creatorProfile?.id
        if (creator != null) {
            val others =
                current.value.games.values
                    .filter { it.pinned && it.id != id && it.creatorProfile.id == creator }
            others.forEach { other -> edit(other.id, Field.Pinned) { it.copy(pinned = false) } }
        }
        edit(id, Field.Pinned) { it.copy(pinned = isPinned) }
    }

    private companion object {
        /** A copy of the database may still answer with the old value for a moment. */
        val SETTLING = 4.seconds
    }
}

internal fun monotonicMillis(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
