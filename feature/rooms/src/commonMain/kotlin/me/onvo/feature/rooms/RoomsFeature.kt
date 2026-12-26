package me.onvo.feature.rooms

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.feature.rooms.create.CreateRoot
import me.onvo.feature.rooms.create.CreateViewModel
import me.onvo.feature.rooms.directory.DirectoryRoot
import me.onvo.feature.rooms.directory.DirectoryViewModel
import me.onvo.feature.rooms.directory.GameRoomsPage
import me.onvo.feature.rooms.entrance.EntranceNews
import me.onvo.feature.rooms.entrance.RoomEntrance
import me.onvo.feature.rooms.parts.RoomChoices
import me.onvo.feature.rooms.preview.PreviewRoot
import me.onvo.feature.rooms.preview.PreviewViewModel
import me.onvo.feature.rooms.report.ReportRoot
import me.onvo.feature.rooms.report.ReportViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Public rooms: finding one, looking into it, opening one. */
object RoomsFeature : Feature {
    override val modules =
        listOf(
            module {
                single { RoomChoices(get()) }
                // Lives as long as the app: closing a sheet does not lose the way into a room.
                single {
                    val rooms = get<RoomsRepository>()
                    RoomEntrance(get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), rooms::remember)
                }
                viewModel { (game: String?) -> DirectoryViewModel(game, get(), get(), get(), get(), get(), get()) }
                viewModel { (game: String, room: String) ->
                    PreviewViewModel(game, room, get(), get(), get(), get(), get(), get(), get())
                }
                viewModel { (game: String?) ->
                    CreateViewModel(game, get(), get(), get(), get(), get(), get(), get(), get(), get(), get())
                }
                viewModel { (game: String, room: String) -> ReportViewModel(game, room, get()) }
            },
        )

    override val slots =
        mapOf<Slot, @Composable () -> Unit>(
            Slot.GamesRooms to { DirectoryRoot(null) },
            Slot.RoomNews to { EntranceNews() },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Rooms> { GameRoomsPage(it.gameId) }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.RoomPreview>(SheetStyle.Fitted) { PreviewRoot(it.gameId, it.roomId) }
        sheet<Sheet.CreateRoom>(SheetStyle.Tall) { Column { CreateRoot(it.gameId) } }
        sheet<Sheet.ReportRoom>(SheetStyle.Fitted) { Column { ReportRoot(it.gameId, it.roomId, it.name) } }
    }
}
