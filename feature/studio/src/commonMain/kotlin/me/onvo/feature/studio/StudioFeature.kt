package me.onvo.feature.studio

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.studio.chat.BuildChatRoot
import me.onvo.feature.studio.chat.BuildSessionsRoot
import me.onvo.feature.studio.connect.BuilderConnectRoot
import me.onvo.feature.studio.create.RemixSheetRoot
import me.onvo.feature.studio.fresh.NewGameRoot
import me.onvo.feature.studio.handoff.HandoffRoot
import me.onvo.feature.studio.importing.ImportRoot
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot

/** Making games: the Build screen under Games, MindWire AI Builder chats, new games, their files and connected agents. */
object StudioFeature : Feature {
    override val modules = listOf(studioModule, studioPlatformModule)

    override val slots: Map<Slot, @Composable () -> Unit> =
        mapOf(
            Slot.GamesCreate to { BuildEmbedded() },
            Slot.GamesBuildMenu to { BuildMenuButton() },
            Slot.BuildShortcut to { BuildShortcut() },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Create> { BuildRoot() }
        entry<Route.BuildChats> { BuildSessionsRoot() }
        entry<Route.BuildChat> { BuildChatRoot(it.id) }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.NewGame>(SheetStyle.Fitted) { InColumn { NewGameRoot() } }
        sheet<Sheet.ImportGame>(SheetStyle.Tall) { sheet -> InColumn { ImportRoot(sheet.gameId) } }
        sheet<Sheet.HandToAgent>(SheetStyle.Tall) { sheet -> InColumn { HandoffRoot(sheet.gameId) } }
        sheet<Sheet.Remix>(SheetStyle.Tall) { sheet -> InColumn { RemixSheetRoot(sheet.gameId) } }
        sheet<Sheet.BuilderConnect>(SheetStyle.Tall) { sheet -> InColumn { BuilderConnectRoot(sheet.isIdeaWaiting) } }
    }
}
