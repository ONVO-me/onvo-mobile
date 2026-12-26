package me.onvo.feature.studio

import androidx.compose.runtime.Composable
import me.onvo.feature.studio.fresh.NewGameRoot
import me.onvo.feature.studio.handoff.HandoffRoot
import me.onvo.feature.studio.importing.ImportRoot
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle

/** Making games: the Build tab, new games, their files and the agents that build them. */
object StudioFeature : Feature {
    override val modules = listOf(studioModule, studioPlatformModule)

    override val tabs = mapOf<AppTab, @Composable () -> Unit>(AppTab.Build to { BuildRoot() })

    override fun SheetScope.sheets() {
        sheet<Sheet.NewGame>(SheetStyle.Fitted) { InColumn { NewGameRoot() } }
        sheet<Sheet.ImportGame>(SheetStyle.Tall) { sheet -> InColumn { ImportRoot(sheet.gameId) } }
        sheet<Sheet.HandToAgent>(SheetStyle.Tall) { sheet -> InColumn { HandoffRoot(sheet.gameId) } }
    }
}
