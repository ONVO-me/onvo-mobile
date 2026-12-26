package me.onvo.shared.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.cards.game.GameChip
import me.onvo.shared.cards.game.GameFeatureCard
import me.onvo.shared.cards.game.GameGridCard
import me.onvo.shared.cards.game.GameRow
import me.onvo.shared.cards.picker.GamePickerContent
import me.onvo.shared.cards.picker.GamePickerState
import me.onvo.shared.cards.picker.PickerSection
import me.onvo.shared.cards.rooms.HostGameTile
import me.onvo.shared.cards.rooms.OpenRoomRow
import me.onvo.shared.cards.rooms.Presence
import me.onvo.shared.cards.rooms.PresenceCard
import me.onvo.shared.cards.rooms.RoomCard
import me.onvo.shared.cards.rooms.RoomCardSkeleton
import me.onvo.shared.cards.rooms.RoomRow
import me.onvo.shared.cards.rooms.RoomRowSkeleton
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

class GamePictures {
    private val all = standardShots + extremeShots.take(2)

    @Test
    fun games() {
        picture("games", all) {
            GameFeatureCard(Sample.games[0], "test")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameGridCard(Sample.games[1], "test", Modifier.weight(1f))
                GameGridCard(Sample.games[2], "test", Modifier.weight(1f))
            }
            GameRow(Sample.games[3], "test", rank = 1)
            GameRow(Sample.games[0], "test", rank = 2)
            GameChip(Sample.games[1])
        }
    }

    @Test
    fun rooms() {
        picture("rooms", all) {
            RoomCard(Sample.rooms[0])
            Sample.rooms.forEach { RoomRow(it) }
            OpenRoomRow(Sample.rooms[0].room, {})
            OpenRoomRow(Sample.rooms[1].room, {}, isCurrent = true)
        }
        picture("rooms-more", standardShots.take(1)) {
            PresenceCard(Presence(Sample.people[2], Sample.rooms[0], isHosting = true))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HostGameTile(Sample.games[4], {}, Modifier.width(180.dp))
                RoomCardSkeleton(Modifier.width(180.dp))
            }
            RoomRowSkeleton()
        }
    }

    private fun picker(
        name: String,
        state: GamePickerState,
        specs: List<ShotSpec>,
    ) = shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
        SheetGround {
            GamePickerContent(
                state = state,
                title = tr("inbox.composer.attach"),
                prompt = tr("inbox.picker.search"),
                allowsRooms = true,
                hasShelves = true,
                onSection = {},
                onShelf = {},
                onSearch = {},
                onGame = {},
                onAppear = {},
                onRetry = {},
                onRetryMore = {},
            ) {}
        }
    }

    @Test
    fun picker() {
        val games = Sample.games.toImmutableList()
        picker("picker", GamePickerState(games = games, isSearching = false), all)
        picker(
            "picker-invite",
            GamePickerState(PickerSection.Invite, games = games.take(2).toImmutableList(), isSearching = false),
            all.take(1),
        )
        picker("picker-loading", GamePickerState(games = games.take(0).toImmutableList()), all.take(1))
        picker("picker-none", GamePickerState(text = "zzz", games = games.take(0).toImmutableList(), isSearching = false), all.take(1))
        picker(
            "picker-error",
            GamePickerState(games = games.take(0).toImmutableList(), isSearching = false, error = AppError.Network.NoConnection()),
            all.take(1),
        )
    }
}
