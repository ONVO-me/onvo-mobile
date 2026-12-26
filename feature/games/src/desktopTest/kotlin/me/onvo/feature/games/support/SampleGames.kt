package me.onvo.feature.games.support

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameQuery
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomItem
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState
import me.onvo.testkit.samples.Samples

/** The sample games of the testkit as the Store knows them. */
fun sampleGames(language: String): ImmutableList<Game> = Samples.games
    .mapIndexed { index, sample ->
        val person = Samples.people.first { it.id == sample.creatorId }
        Game(
            id = sample.id,
            version = 1,
            manifest =
                GameManifest(
                    title = sample.title(language),
                    description = sample.tagline(language),
                    category = GameCategory.of(sample.category) ?: GameCategory.Other,
                    online = sample.maxPlayers > 1,
                    guests = index % 2 == 0,
                    capacity = sample.maxPlayers,
                    images = persistentListOf(sample.coverUrl),
                ),
            creator = person.username,
            creatorProfile = GameCreator(person.id, person.name(language), person.avatarUrl, person.isVerified),
            saved = index % 3 == 1,
            plays = sample.plays,
            ratingAverage = sample.rating.takeIf { index % 5 != 4 },
            ratingCount = if (index % 5 == 4) 0 else sample.plays / 40,
            playersOnline = if (index % 4 == 0) 37 + index else 0,
        )
    }.toImmutableList()

fun loaded(
    games: ImmutableList<Game>,
    origin: GameListOrigin = GameListOrigin.Store,
    base: GameQuery = GameQuery(),
    query: GameQuery = base,
    hasMore: Boolean = false,
) = GameListState(
    origin,
    base,
    query,
    query,
    rows = PagedState(games, PagedPhase.Loaded, hasMore = hasMore),
    games = games,
)

fun sampleRooms(language: String): List<RoomItem> {
    val names =
        if (language ==
            "ar"
        ) {
            listOf("سهرة الجمعة", "مبتدئون فقط", "نهائي الليلة")
        } else {
            listOf("Friday night", "Beginners only", "Finals tonight")
        }
    return sampleGames(language).filter { it.isMultiplayer }.take(3).mapIndexed { index, game ->
        RoomItem(
            game,
            Room(
                "room-$index",
                names[index],
                capacity = 8,
                occupied = 5 - index,
                playing = 4 - index,
                requiresApproval =
                    index == 1,
            ),
        )
    }
}
