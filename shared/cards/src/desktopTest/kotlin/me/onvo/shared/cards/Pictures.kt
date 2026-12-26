package me.onvo.shared.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameText
import me.onvo.domain.people.Author
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomItem
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.samples.SamplePerson
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Games, people and rooms for the pictures of this module. */
internal object Sample {
    val games: List<Game> =
        Samples.games.mapIndexed { index, game ->
            val creator = Samples.people.first { it.id == game.creatorId }
            Game(
                id = game.titleEn.lowercase().replace(' ', '-'),
                version = 3,
                manifest =
                    GameManifest(
                        title = game.titleEn,
                        description = game.taglineEn,
                        category = GameCategory.entries.firstOrNull { it.wire == game.category } ?: GameCategory.Other,
                        online = game.maxPlayers > 1,
                        capacity = game.maxPlayers,
                        images = persistentListOf(game.coverUrl),
                        translations = persistentMapOf("ar" to GameText(game.titleAr, game.taglineAr)),
                    ),
                creator = creator.username,
                creatorProfile = GameCreator(creator.id, creator.nameEn, creator.avatarUrl, creator.isVerified),
                saved = index % 3 == 1,
                plays = game.plays,
                ratingAverage = game.rating.takeIf { index != 3 },
                ratingCount = 120,
                publicRooms = 2,
                playersOnline = if (index % 2 == 0) 1_240 - index * 90 else 0,
            )
        }

    val people: List<Author> = Samples.people.map(::author)

    private fun author(person: SamplePerson) =
        Author(person.id, person.username, displayName = person.nameEn, avatarUrl = person.avatarUrl, isVerified = person.isVerified)

    val rooms: List<RoomItem> =
        listOf(
            RoomItem(games[0], Room("0a".repeat(10), "Friday night laps", 12, 7, 6, creatorCountry = "MA")),
            RoomItem(games[1], Room("0b".repeat(10), "Slow boats only, no rush at all please", 4, 4, 4)),
            RoomItem(games[2], Room("0c".repeat(10), "Ollie school", 8, 2, 2, requiresCode = true, creatorCountry = "JP")),
            RoomItem(games[4], Room("0d".repeat(10), "سهرة الأصدقاء", 6, 3, 3, requiresApproval = true)),
        )
}

internal fun picture(
    name: String,
    specs: List<ShotSpec> = standardShots,
    spacing: Dp = 20.dp,
    page: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) = shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                OnvoTheme.colors.canvas,
            ).verticalScroll(rememberScrollState())
            .padding(horizontal = page, vertical = 20.dp),
        Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** The background of a sheet, for its content alone. */
@Composable
internal fun SheetGround(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(OnvoTheme.colors.sheet), content = content)
