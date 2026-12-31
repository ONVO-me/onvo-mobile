package me.onvo.feature.stories

import androidx.compose.runtime.Composable
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.domain.chats.ChatsRepository
import me.onvo.feature.stories.platform.platformContext
import me.onvo.feature.stories.ring.RingSheetRoot
import me.onvo.feature.stories.row.StoryRowRoot
import me.onvo.feature.stories.row.StoryRowViewModel
import me.onvo.feature.stories.sheets.ActivityViewModel
import me.onvo.feature.stories.sheets.CaptionViewModel
import me.onvo.feature.stories.sheets.CommentsViewModel
import me.onvo.feature.stories.viewer.LiveStoryDesk
import me.onvo.feature.stories.viewer.StoryDesk
import me.onvo.feature.stories.viewer.StoryDrafts
import me.onvo.feature.stories.viewer.StoryViewerRoot
import me.onvo.feature.stories.viewer.StoryViewerViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The row of stories on Home, and the viewer with its sheets. The composer is a feature of its own. */
object StoriesFeature : Feature {
    override val modules = listOf(storiesModule)

    override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.HomeStories to { StoryRowRoot() })

    override fun SheetScope.sheets() {
        sheet<Sheet.Story>(SheetStyle.Stage) { StoryViewerRoot(it) }
        sheet<Sheet.StoryRing>(SheetStyle.Tall) { sheet ->
            val navigator = LocalNavigator.current
            RingSheetRoot(trying = sheet.trying, onClose = navigator::dismiss)
        }
    }
}

private val storiesModule =
    module {
        single { StoryDrafts() }
        single<StoryDesk> {
            LiveStoryDesk(get<ChatsRepository>().outbox, get(), get(), get(), platformContext(), get<DispatcherProvider>().default)
        }
        viewModel { StoryRowViewModel(get(), get(), get(), get(), get()) }
        viewModel { target -> StoryViewerViewModel(target.get(), get(), get(), get(), get(), get()) }
        viewModel { of -> CommentsViewModel(of.get(), of.get(), get(), get(), get()) }
        viewModel { of -> ActivityViewModel(of.get(), get()) }
        viewModel { of -> CaptionViewModel(of.get(), get()) }
    }
