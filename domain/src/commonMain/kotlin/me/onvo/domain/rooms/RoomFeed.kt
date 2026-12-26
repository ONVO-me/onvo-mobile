package me.onvo.domain.rooms

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits

/** One public room with the game it belongs to: everything a card needs. */
data class RoomItem(
    val game: Game,
    val room: Room,
) {
    val id: String get() = room.id

    companion object {
        /** Drops rooms of another release, because the card of the game describes the live one. */
        fun pair(
            entries: List<RoomEntry>,
            games: List<Game>,
        ): List<RoomItem> {
            val known = games.associateBy { it.id }
            return entries.mapNotNull { entry ->
                known[entry.game]?.takeIf { it.version == entry.version }?.let { RoomItem(it, entry.room) }
            }
        }

        /** The order of [RoomEntry.arranged]. */
        fun arranged(items: List<RoomItem>): List<RoomItem> = items.sortedWith(compareBy(roomOrder) { it.room })
    }
}

/**
 * The rooms on screen. Seats change in place, closed rooms leave, and new ones wait until the
 * reader asks for them, so no card ever moves under a finger.
 */
data class RoomFeed(
    /** The games that were asked for, in the pages in which they were loaded. */
    val pages: ImmutableList<ImmutableList<Game>> = persistentListOf(),
    val items: ImmutableList<RoomItem> = persistentListOf(),
    /** Opened since the list was put in order. */
    val arrivals: ImmutableList<RoomItem> = persistentListOf(),
) {
    val games: List<Game> get() = pages.flatten()

    fun append(
        games: List<Game>,
        entries: List<RoomEntry>,
    ): RoomFeed {
        val known = items.mapTo(HashSet()) { it.id }
        val new = RoomItem.pair(entries, games).filter { known.add(it.id) }
        return copy(
            pages = (pages + listOf(games.toImmutableList())).toImmutableList(),
            items = (items + RoomItem.arranged(new)).toImmutableList(),
        )
    }

    fun arrange(): RoomFeed = copy(items = RoomItem.arranged(items).toImmutableList())

    /** The newest answer about these games. Rooms of other games stay as they are. */
    fun update(
        entries: List<RoomEntry>,
        games: List<Game>,
    ): RoomFeed {
        val asked = games.mapTo(HashSet()) { it.id }
        val fresh = RoomItem.pair(entries, games).distinctBy { it.id }
        val byId = fresh.associateBy { it.id }
        val next = items.mapNotNull { if (it.game.id in asked) byId[it.id] else it }
        val known = next.mapTo(HashSet()) { it.id }
        val waiting = arrivals.filter { it.game.id !in asked } + fresh.filter { it.id !in known }
        return copy(items = next.toImmutableList(), arrivals = RoomItem.arranged(waiting).toImmutableList())
    }

    fun showArrivals(): RoomFeed = copy(items = (arrivals + items).toImmutableList(), arrivals = persistentListOf())

    /** For rows that are read from the start: new rooms go to the end. */
    fun appendArrivals(): RoomFeed = copy(items = (items + arrivals).toImmutableList(), arrivals = persistentListOf())

    /** The pages behind these games, for the next refresh. */
    fun pagesShowing(
        visible: Set<String>,
        atMost: Int,
    ): List<ImmutableList<Game>> {
        val shown = pages.filter { page -> page.any { it.id in visible } }
        return shown.ifEmpty { pages.take(1) }.take(atMost)
    }
}

/** What the chips and the search field leave over. */
data class RoomFilter(
    val text: String = "",
    val openSeats: Boolean = false,
    val guests: Boolean = false,
) {
    private val query: String get() = text.trimmedTo(GameLimits.search)

    val isActive: Boolean get() = openSeats || guests || query.isNotEmpty()

    /** Only a search is active, so clearing it brings everything back. */
    val isSearchOnly: Boolean get() = query.isNotEmpty() && !openSeats && !guests

    fun matches(
        item: RoomItem,
        language: String,
    ): Boolean {
        if (openSeats && !item.room.hasOpenSeat) return false
        if (guests && !(item.game.allowsGuests && item.room.allowGuests)) return false
        val query = query
        if (query.isEmpty()) return true
        return listOf(item.room.name, item.game.title, item.game.text(language).title).any { it.contains(query, ignoreCase = true) }
    }
}
