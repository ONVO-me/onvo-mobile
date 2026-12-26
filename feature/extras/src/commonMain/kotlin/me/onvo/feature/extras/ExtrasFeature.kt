package me.onvo.feature.extras

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.extras.browser.BrowserRoot
import me.onvo.feature.extras.browser.PageSheet
import me.onvo.feature.extras.comments.MyCommentsRoot
import me.onvo.feature.extras.comments.MyCommentsViewModel
import me.onvo.feature.extras.music.MiniPlayerSlot
import me.onvo.feature.extras.music.MusicRoot
import me.onvo.feature.extras.music.MusicViewModel
import me.onvo.feature.extras.music.NowPlayingViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot
import me.onvo.shared.tools.toolsModule
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

private val extrasModule =
    module {
        viewModel { MusicViewModel(it.getOrNull(), get(), get()) }
        viewModelOf(::NowPlayingViewModel)
        viewModelOf(::MyCommentsViewModel)
    }

/** Music with its player, web pages, and the own comments. */
object ExtrasFeature : Feature {
    override val modules = listOf(toolsModule, extrasModule)

    override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.MiniMusic to { MiniPlayerSlot() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Music> { MusicRoot(it.query) }
        entry<Route.MyComments> { MyCommentsRoot() }
        entry<Route.Browser> { BrowserRoot(it.url) }
    }

    override fun SheetScope.sheets() {
        sheet<Sheet.Page>(SheetStyle.Tall) { PageSheet(it.url) }
    }
}
