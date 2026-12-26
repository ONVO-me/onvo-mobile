package me.onvo.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostPermissions
import me.onvo.feature.home.bookmarks.BookmarksForGuests
import me.onvo.feature.home.bookmarks.BookmarksScreen
import me.onvo.feature.home.feed.HomeActions
import me.onvo.feature.home.feed.HomeScreen
import me.onvo.feature.home.feed.HomeState
import me.onvo.feature.home.topic.TopicScreen
import me.onvo.feature.home.topic.TopicState
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.people.list.SuggestedPeople
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostCommands
import me.onvo.shared.posts.desk.SilentPostCommands
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.navigation.FakeNavigator
import me.onvo.testkit.posts.SamplePosts
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

private object MemberCommands : PostCommands by SilentPostCommands {
    override fun permissions(
        post: Post,
        threadOwner: String?,
    ) = PostPermissions.of(post, "p-1", threadOwner = threadOwner)
}

class HomeShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable (SamplePosts) -> Unit,
    ) {
        shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
            CompositionLocalProvider(LocalPostCommands provides MemberCommands, LocalNavigator provides FakeNavigator()) {
                content(SamplePosts(LocalLanguage.current))
            }
        }
    }

    private fun loaded(posts: List<Post>) = PagedState(posts.toImmutableList(), PagedPhase.Loaded)

    private fun people(samples: SamplePosts) =
        SuggestedPeople(listOf("p-3", "p-4", "p-5", "p-7", "p-8").map(samples::person).toImmutableList())

    @Test
    fun home() = picture("home") {
        HomeScreen(HomeState(it.me, forYou = loaded(it.feed), suggested = people(it)), {}, HomeActions(), unread = 3)
    }

    @Test
    fun extremes() = picture("home-extreme", extremeShots) {
        HomeScreen(HomeState(it.me, forYou = loaded(it.feed), suggested = people(it)), {}, HomeActions(), unread = 128)
    }

    @Test
    fun first() = picture("home-first") { HomeScreen(HomeState(it.me, forYou = loaded(emptyList())), {}, HomeActions()) }

    @Test
    fun loading() = picture("home-loading") { HomeScreen(HomeState(it.me), {}, HomeActions()) }

    @Test
    fun followingNobody() = picture("home-following") {
        HomeScreen(HomeState(it.me, feed = HomeFeed.Following, following = loaded(emptyList()), suggested = people(it)), {}, HomeActions())
    }

    @Test
    fun newer() = picture("home-newer") {
        HomeScreen(HomeState(it.me, forYou = loaded(it.feed.reversed()), newPosts = persistentSetOf(HomeFeed.ForYou)), {}, HomeActions())
    }

    @Test
    fun guest() = picture("home-guest") { HomeScreen(HomeState(latest = loaded(it.feed)), {}, HomeActions()) }

    @Test
    fun topic() = picture("topic") {
        TopicScreen(TopicState(Category.Gaming, Category.featured.toImmutableList(), loaded(it.feed.drop(3))), {}, {})
    }

    @Test
    fun bookmarks() = picture("bookmarks") { BookmarksScreen(loaded(listOf(it.long, it.photo, it.replies[3]))) }

    @Test
    fun noBookmarks() = picture("bookmarks-empty") { BookmarksScreen(loaded(emptyList())) }

    @Test
    fun bookmarksForGuests() = picture("bookmarks-guest") { BookmarksForGuests({}, {}) }
}
