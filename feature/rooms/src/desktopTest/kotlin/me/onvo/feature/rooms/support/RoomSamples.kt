package me.onvo.feature.rooms.support

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameText
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomItem
import me.onvo.testkit.samples.SampleGame
import me.onvo.testkit.samples.Samples

/** Games and rooms with invented names. */
object RoomSamples {
    val games: List<Game> = Samples.games.filter { it.maxPlayers > 1 }.map(::game)

    private fun game(sample: SampleGame): Game {
        val creator = Samples.people.first { it.id == sample.creatorId }
        return Game(
            id = sample.id,
            version = 1,
            manifest =
                GameManifest(
                    title = sample.titleEn,
                    description = sample.taglineEn + ". Every round changes the map, and nobody knows the way twice.",
                    capacity = sample.maxPlayers,
                    minPlayers = 2,
                    images = persistentListOf(sample.coverUrl),
                    translations = persistentMapOf("ar" to GameText(sample.titleAr, sample.taglineAr)),
                ),
            creator = creator.username,
            creatorProfile = GameCreator(creator.id, creator.nameEn),
            publicRooms = 2,
        )
    }

    val rooms: List<Room> =
        listOf(
            room("a1", "Friday laps", 5, 8, country = "DE"),
            room("b2", "بناة الهدوء", 2, 8, approval = true, country = "JO", allowed = listOf("JO", "SA", "EG", "AE")),
            room("c3", "Two on a wire", 1, 4, code = true),
            room("d4", "First come, first served, and please bring your own very small boat", 7, 8, country = "BR"),
            room("e5", "Night shift", 4, 4),
            room("f6", "Doors closed", 3, 6, locked = true, country = "JP"),
        )

    val items: List<RoomItem> = rooms.mapIndexed { index, room -> RoomItem(games[index % games.size], room) }

    fun room(
        id: String,
        name: String = "Room $id",
        occupied: Int = 1,
        capacity: Int = 8,
        approval: Boolean = false,
        code: Boolean = false,
        locked: Boolean = false,
        guests: Boolean = true,
        country: String? = null,
        allowed: List<String> = emptyList(),
        listed: Boolean = true,
    ) = Room(
        id = id.padEnd(20, '0'),
        name = name,
        capacity = capacity,
        occupied = occupied,
        playing = occupied,
        listed = listed,
        requiresApproval = approval,
        requiresCode = code,
        locked = locked,
        allowGuests = guests,
        creatorCountry = country,
        allowedCountries = allowed.toImmutableList(),
    )

    /** A small game for a view model test. */
    fun plain(
        id: String,
        capacity: Int = 8,
        guests: Boolean = true,
        openRooms: Int? = 1,
        online: Boolean = true,
    ) = Game(
        id = id,
        version = 1,
        manifest = GameManifest(title = "Game $id", capacity = capacity, minPlayers = 1, guests = guests, online = online),
        creator = "lina",
        creatorProfile = GameCreator("7"),
        publicRooms = openRooms,
    )
}
