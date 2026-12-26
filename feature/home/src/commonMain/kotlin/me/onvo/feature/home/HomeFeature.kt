package me.onvo.feature.home

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.home.bookmarks.BookmarksRoot
import me.onvo.feature.home.bookmarks.BookmarksViewModel
import me.onvo.feature.home.feed.HomeRoot
import me.onvo.feature.home.feed.HomeViewModel
import me.onvo.feature.home.topic.TopicRoot
import me.onvo.feature.home.topic.TopicViewModel
import me.onvo.navigation.AppTab
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import me.onvo.shared.posts.postsModule
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val homeModule =
    module {
        viewModel { HomeViewModel(get(), get(), get(), get(), get()) }
        viewModel { BookmarksViewModel(get(), get()) }
        viewModel { (slug: String) -> TopicViewModel(slug, get(), get()) }
    }

/** The first tab, the posts of a topic and the saved posts. */
object HomeFeature : Feature {
    override val modules = listOf(postsModule, homeModule)

    override val tabs = mapOf<AppTab, @Composable () -> Unit>(AppTab.Home to { HomeRoot() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Category> { TopicRoot(it.slug) }
        entry<Route.Bookmarks> { BookmarksRoot() }
    }
}
