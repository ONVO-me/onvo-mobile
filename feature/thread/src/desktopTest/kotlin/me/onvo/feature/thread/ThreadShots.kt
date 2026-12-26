package me.onvo.feature.thread

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostPermissions
import me.onvo.domain.posts.PostThread
import me.onvo.navigation.LocalNavigator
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

class ThreadShots {
    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        tinted: String? = null,
        state: @Composable (SamplePosts) -> ThreadState,
    ) {
        shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
            CompositionLocalProvider(LocalPostCommands provides MemberCommands, LocalNavigator provides FakeNavigator()) {
                ThreadScreen(state(SamplePosts(LocalLanguage.current)), {}, {}, {}, is24Hour = true, tinted = tinted)
            }
        }
    }

    private fun open(
        samples: SamplePosts,
        post: Post = samples.text,
        pending: List<PendingReply> = emptyList(),
        turned: Set<String> = emptySet(),
    ): ThreadState {
        val thread = PostThread.of(post).merge(samples.replies)
        val rows = ReplyRows.of(thread, pending, turned = turned)
        return ThreadState(
            me = samples.me,
            thread = thread,
            phase = ThreadPhase.Loaded,
            hasReplies = true,
            rows = rows.rows,
        )
    }

    private fun pending(
        samples: SamplePosts,
        state: PendingReply.State,
    ) = PendingReply("p-${state.hashCode()}", "1", "21", "Wait for me", samples.me, Clock.System.now(), state)

    @Test
    fun thread() = picture("thread", tinted = "22") { open(it) }

    @Test
    fun deep() = picture("thread-deep") { open(it, post = it.text.copy(body = "gg"), turned = setOf("26", "21")) }

    @Test
    fun extremes() = picture("thread-extreme", extremeShots) { open(it) }

    @Test
    fun writing() = picture("thread-writing") {
        val states = listOf(PendingReply.State.Sending, PendingReply.State.Failed(AppError.Network.NoConnection()))
        open(it, pending = states.map { state -> pending(it, state) }).copy(
            firstNew = "30",
            writing = ReplyWriting("Three weeks, and one very long night.\nWorth it.", target = it.replies[3], isAnonymous = true),
        )
    }

    @Test
    fun guest() = picture("thread-guest") { open(it).copy(me = null) }

    @Test
    fun loading() = picture("thread-loading") { ThreadState(me = it.me) }

    @Test
    fun known() = picture("thread-known") { ThreadState(me = it.me, thread = PostThread.of(it.photo), phase = ThreadPhase.Loaded) }

    @Test
    fun gone() = picture("thread-gone") { ThreadState(me = it.me, phase = ThreadPhase.Unavailable) }

    @Test
    fun empty() = picture("thread-empty") {
        ThreadState(
            me = it.me,
            thread = PostThread.of(it.answer),
            phase = ThreadPhase.Loaded,
            hasReplies = true,
            rows = emptyList<ReplyLine>().toImmutableList(),
        )
    }
}
