package me.onvo.feature.share

import androidx.compose.runtime.Composable
import me.onvo.design.controls.LocalIsCovered
import me.onvo.domain.live.LiveUpdates
import me.onvo.feature.share.game.GameShareRoot
import me.onvo.feature.share.game.GameShareViewModel
import me.onvo.feature.share.link.MyLinkRoot
import me.onvo.feature.share.link.MyLinkViewModel
import me.onvo.feature.share.sheet.ShareRoot
import me.onvo.feature.share.sheet.ShareViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.ShareItem
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot
import me.onvo.shared.cards.cardsModule
import me.onvo.shared.cards.invite.RoomNews
import org.koin.compose.koinInject
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Games, rooms, posts, profiles and the own link: to people on ONVO and out of the app. */
object ShareFeature : Feature {
    /** The cards of games and rooms belong to many features. This one brings their services. */
    override val modules = listOf(cardsModule, shareModule)

    override val slots =
        mapOf<Slot, @Composable () -> Unit>(
            Slot.InviteNews to { RoomNews(koinInject<LiveUpdates>(), isCovered = LocalIsCovered.current) },
        )

    override fun SheetScope.sheets() {
        sheet<Sheet.ShareGame>(SheetStyle.Tall) { GameShareRoot(it.gameId, it.room) }
        sheet<Sheet.Share>(SheetStyle.Tall) { ShareRoot(it) }
        sheet<Sheet.MyLink>(SheetStyle.Tall) { MyLinkRoot() }
    }
}

private val shareModule get() =
    module {
        viewModel { (gameId: String, room: ShareRoom?) ->
            GameShareViewModel(gameId, room, get(), get(), get(), get(), get(), get(), get())
        }
        viewModel { (item: ShareItem, showsCard: Boolean) ->
            ShareViewModel(item, showsCard, get(), get(), get(), get(), get())
        }
        viewModel { MyLinkViewModel(get(), get(), get(), get(), get(), get()) }
    }
