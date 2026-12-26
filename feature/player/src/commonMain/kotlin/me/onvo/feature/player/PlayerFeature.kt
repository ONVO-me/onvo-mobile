package me.onvo.feature.player

import androidx.compose.runtime.Composable
import me.onvo.feature.player.ui.NowPlayingSlot
import me.onvo.feature.player.ui.PlayerSlot
import me.onvo.feature.player.ui.playerUiModule
import me.onvo.navigation.Feature
import me.onvo.navigation.Slot

object PlayerFeature : Feature {
    override val modules = listOf(playerModule, playerSystemModule, playerUiModule)

    override val slots =
        mapOf<Slot, @Composable () -> Unit>(
            Slot.Player to { PlayerSlot() },
            Slot.NowPlaying to { NowPlayingSlot() },
        )
}
