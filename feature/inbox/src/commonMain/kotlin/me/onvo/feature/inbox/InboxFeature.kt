package me.onvo.feature.inbox

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.domain.questions.QuestionShelf
import me.onvo.feature.inbox.compose.NewMessageViewModel
import me.onvo.feature.inbox.groups.GroupEditorViewModel
import me.onvo.feature.inbox.groups.GroupInfoRoot
import me.onvo.feature.inbox.groups.GroupInfoViewModel
import me.onvo.feature.inbox.list.InboxRoot
import me.onvo.feature.inbox.list.InboxViewModel
import me.onvo.feature.inbox.shelf.ShelfRoot
import me.onvo.feature.inbox.shelf.ShelfViewModel
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** The Inbox tab: the list, its shelves, and who is in a group. */
object InboxFeature : Feature {
    override val modules =
        listOf(
            module {
                viewModelOf(::InboxViewModel)
                viewModelOf(::NewMessageViewModel)
                viewModel { params -> ShelfViewModel(params.get<QuestionShelf>(), get(), get(), get(), get(), get(), get()) }
                viewModel { params -> GroupInfoViewModel(params.get<String>(), get(), get(), get(), get()) }
                viewModel { params -> GroupEditorViewModel(params.getOrNull<String>(), get(), get(), get(), get(), get(), get()) }
            },
        )

    override val tabs = mapOf<AppTab, @Composable () -> Unit>(AppTab.Inbox to { InboxRoot() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.InboxShelf> {
            val shelf =
                when (it.shelf) {
                    AppLink.InboxShelf.Archive -> QuestionShelf.Archive
                    AppLink.InboxShelf.Sent -> QuestionShelf.Sent
                    AppLink.InboxShelf.Answered -> QuestionShelf.Answered
                }
            ShelfRoot(shelf)
        }
        entry<Route.GroupInfo> { GroupInfoRoot(it.id) }
    }
}
