package me.onvo.shared.posts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.state.LoadState
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostPermissions
import me.onvo.navigation.LocalNavigator
import me.onvo.shared.posts.card.PostCard
import me.onvo.shared.posts.card.PostPage
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.desk.PostCommands
import me.onvo.shared.posts.desk.SilentPostCommands
import me.onvo.shared.posts.list.PostList
import me.onvo.shared.posts.list.PostListEvents
import me.onvo.shared.posts.sheets.Reaction
import me.onvo.shared.posts.sheets.ReactionKind
import me.onvo.shared.posts.sheets.ReactionsList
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

class PostShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable (SamplePosts) -> Unit,
    ) {
        shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
            CompositionLocalProvider(LocalPostCommands provides MemberCommands, LocalNavigator provides FakeNavigator()) {
                Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { content(SamplePosts(LocalLanguage.current)) }
            }
        }
    }

    private fun cards(
        name: String,
        specs: List<ShotSpec> = standardShots,
        posts: SamplePosts.() -> List<Post>,
    ) = picture(name, specs) { samples -> Column { for (post in samples.posts()) PostCard(post) } }

    @Test
    fun words() = cards("cards-words") { listOf(text, answer, long, short) }

    @Test
    fun media() = cards("cards-media") { listOf(photo, game, song) }

    @Test
    fun film() = cards("cards-film") { listOf(movie, code, link) }

    @Test
    fun context() = cards("cards-context") { listOf(repost, quote, quoteGone, guest, flagged, followers) }

    @Test
    fun extremes() = cards("cards-extreme", extremeShots) { listOf(answer, repost, quote, song) }

    @Test
    fun page() = picture("post-page") { samples -> Column { PostPage(samples.answer.copy(counts = samples.text.counts), true) {} } }

    @Test
    fun loading() = picture("list-loading") { PostList(PagedState(phase = PagedPhase.Loading), PostListEvents()) }

    @Test
    fun failed() = picture("list-failed") {
        PostList(PagedState(phase = PagedPhase.Failed(AppError.Network.NoConnection())), PostListEvents())
    }

    @Test
    fun reactions() = picture("reactions") { samples ->
        val people = listOf("p-2", "p-3", "p-4", "p-7").map { Reaction(it, samples.person(it)) }
        Box(Modifier.padding(top = 24.dp)) {
            ReactionsList(ReactionKind.Likes, 1284, 96, LoadState.Loaded(people.toImmutableList()), {}, {}, { _: Author -> })
        }
    }
}
