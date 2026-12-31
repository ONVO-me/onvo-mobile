package me.onvo.shared.posts.desk

import androidx.compose.runtime.Stable
import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.text
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.Toast
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostPermissions
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.navigation.ComposeDraft
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Navigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.PeopleActions
import me.onvo.shared.people.handle
import me.onvo.shared.posts.PostServices

@Stable
internal class LivePostCommands(
    private val services: PostServices,
    private val navigator: Navigator,
    private val toasts: ToastCenter,
    private val people: PeopleActions,
    private val haptics: Haptics,
    private val clipboard: Clipboard,
    private val desk: PostDeskState,
) : PostCommands {
    override val music: StateFlow<MusicState> get() = services.music.state
    override val musicPosition: StateFlow<Long> get() = services.music.position

    override fun play(track: Track) {
        if (music.value.current?.id == track.id) services.music.toggle() else services.music.play(listOf(track))
    }

    override fun permissions(
        post: Post,
        threadOwner: String?,
    ): PostPermissions = PostPermissions.of(
        post = post,
        me = services.session.me?.id,
        isOwnGuest = post.id in services.replies.ownGuestReplies.value,
        threadOwner = threadOwner,
    )

    // Going somewhere

    override fun open(post: Post) {
        val postId = post.postId ?: return
        navigator.open(Route.Thread(postId, post.id.takeIf { post.isComment }))
    }

    override fun reply(post: Post) {
        val postId = post.postId ?: return
        navigator.asMember(SignInReason.Post) {
            navigator.open(Route.Thread(postId, post.id.takeIf { post.isComment }, writes = true))
        }
    }

    override fun openThread(postId: String) = navigator.open(Route.Thread(postId))

    override fun openProfile(author: Author) {
        if (!author.isGuest) openProfile(author.handle)
    }

    override fun openProfile(username: String) = navigator.open(Route.Profile(username))

    override fun openUrl(url: String) = navigator.openUrl(url)

    // Reactions

    override fun toggle(
        kind: EngagementKind,
        post: Post,
    ) {
        navigator.asMember(if (kind == EngagementKind.Save) SignInReason.Bookmarks else SignInReason.React) {
            if (kind == EngagementKind.Save) haptics.select() else haptics.tap()
            services.engagement.toggle(kind, post)
        }
    }

    override fun showReactions(post: Post) {
        desk.reactions = post
    }

    /** A reaction that the server refused turns back, and here are the words for it. */
    suspend fun watchFailures() {
        services.engagement.failures.collect { failure ->
            haptics.failure()
            toasts.error(words(failure.error))
        }
    }

    // Taking it elsewhere

    override fun quote(post: Post) {
        val postId = post.postId ?: return
        navigator.asMember(SignInReason.Post) { navigator.present(Sheet.Compose(ComposeDraft(quotePostId = postId))) }
    }

    override fun share(post: Post) {
        services.address.shareItem(post)?.let { navigator.present(Sheet.Share(it)) }
    }

    override fun copyLink(
        post: Post,
        threadOwner: Author?,
    ) {
        services.address.of(post, threadOwner)?.let { copy(it, "postMenu.linkCopied") }
    }

    override fun copyText(post: Post) = copy(post.body.orEmpty(), "feed.menu.textCopied")

    override fun copyCode(code: String) = copy(code, "posts.code.copied")

    private fun copy(
        text: String,
        done: String,
    ) {
        services.scope.launch {
            clipboard.setClipEntry(plainTextEntry(text))
            toasts.success(Strings.text(done))
        }
    }

    // Own posts

    override fun edit(post: Post) {
        desk.editing = post
    }

    override fun askToRestore(post: Post) {
        if (services.session.state.value.member?.permissions?.isPlus == true) {
            desk.restoring = post
        } else {
            navigator.present(Sheet.Membership(topic = MembershipTopic.Restore))
        }
    }

    fun restore(post: Post) {
        val questions = services.questions ?: return
        val questionId = post.question?.id ?: post.id
        change({ questions.restore(questionId) }) {
            services.posts.announce(PostChange.Removed(post.postId ?: post.id))
            toasts.success(Strings.text("inbox.restored"))
        }
    }

    override fun askToDelete(post: Post) {
        desk.deleting = post
    }

    fun delete(post: Post) =
        change({ services.posts.delete(post) }, { if (it is AppError.Network.Conflict) "feed.delete.failed" else null }) {
            toasts.success(Strings.text(if (post.isComment) "feed.delete.reply.done" else "postMenu.deleted"))
        }

    // Posts of others

    override fun report(post: Post) {
        navigator.asMember(SignInReason.General) {
            val sheet =
                if (post.isComment) {
                    Sheet.Report(ReportKind.Message, post.id)
                } else {
                    Sheet.Report(
                        ReportKind.Post,
                        post.postId ?: post.id,
                    )
                }
            navigator.present(sheet)
        }
    }

    override fun askToBlock(author: Author) {
        navigator.asMember(SignInReason.General) { desk.blocking = author }
    }

    fun block(author: Author) = people.setBlocked(author, true)

    override fun hide(post: Post) {
        val postId = post.postId ?: return
        navigator.asMember(SignInReason.General) {
            change({ services.posts.setHidden(postId, true) }) {
                val undo = Toast.Action(Strings.text("feed.menu.undo")) { change({ services.posts.setHidden(postId, false) }) }
                toasts.success(Strings.text("postMenu.hidden"), undo)
            }
        }
    }

    private fun change(
        send: suspend () -> AppResult<Unit, AppError>,
        failure: (AppError) -> String? = { null },
        done: () -> Unit = {},
    ) {
        services.scope.launch {
            when (val result = send()) {
                is AppResult.Success -> done()
                is AppResult.Failure -> {
                    haptics.failure()
                    toasts.error(failure(result.error)?.let { Strings.text(it) } ?: words(result.error))
                }
            }
        }
    }

    private fun words(error: AppError): String = if (error.isNotFound) Strings.text("notif.unavailable") else error.text()
}
