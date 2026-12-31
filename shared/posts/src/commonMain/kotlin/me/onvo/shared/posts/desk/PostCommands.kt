package me.onvo.shared.posts.desk

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostPermissions

/**
 * Everything a person can do with a post, with the sign-in, the request and the words for it.
 * Cards take it from [LocalPostCommands]; [PostDesk] provides it.
 */
@Stable
interface PostCommands {
    /** @param threadOwner who the post around a reply belongs to, when it is known. */
    fun permissions(
        post: Post,
        threadOwner: String? = null,
    ): PostPermissions

    /** What the music player of the app does, for the songs in posts. */
    val music: StateFlow<MusicState>

    /** Milliseconds into the song. */
    val musicPosition: StateFlow<Long>

    /** Starts a song, or pauses it when it is the one that plays. */
    fun play(track: Track)

    // Going somewhere

    fun open(post: Post)

    /** Opens the thread with the keyboard up. */
    fun reply(post: Post)

    fun openThread(postId: String)

    fun openProfile(author: Author)

    fun openProfile(username: String)

    fun openUrl(url: String)

    // Reactions

    fun toggle(
        kind: EngagementKind,
        post: Post,
    )

    /** Who liked and who reposted it. */
    fun showReactions(post: Post)

    // Taking it elsewhere

    fun quote(post: Post)

    fun share(post: Post)

    fun copyLink(
        post: Post,
        threadOwner: Author? = null,
    )

    fun copyText(post: Post)

    fun copyCode(code: String)

    // Own posts

    fun edit(post: Post)

    fun askToRestore(post: Post) = Unit

    fun askToDelete(post: Post)

    // Posts of others

    fun report(post: Post)

    fun askToBlock(author: Author)

    fun hide(post: Post)
}

/** For pictures and previews: it draws like a guest and does nothing. */
object SilentPostCommands : PostCommands {
    override fun permissions(
        post: Post,
        threadOwner: String?,
    ) = PostPermissions.of(post, me = null, threadOwner = threadOwner)

    override val music: StateFlow<MusicState> = MutableStateFlow(MusicState())
    override val musicPosition: StateFlow<Long> = MutableStateFlow(0L)

    override fun play(track: Track) = Unit

    override fun open(post: Post) = Unit

    override fun reply(post: Post) = Unit

    override fun openThread(postId: String) = Unit

    override fun openProfile(author: Author) = Unit

    override fun openProfile(username: String) = Unit

    override fun openUrl(url: String) = Unit

    override fun toggle(
        kind: EngagementKind,
        post: Post,
    ) = Unit

    override fun showReactions(post: Post) = Unit

    override fun quote(post: Post) = Unit

    override fun share(post: Post) = Unit

    override fun copyLink(
        post: Post,
        threadOwner: Author?,
    ) = Unit

    override fun copyText(post: Post) = Unit

    override fun copyCode(code: String) = Unit

    override fun edit(post: Post) = Unit

    override fun askToDelete(post: Post) = Unit

    override fun report(post: Post) = Unit

    override fun askToBlock(author: Author) = Unit

    override fun hide(post: Post) = Unit
}

val LocalPostCommands = staticCompositionLocalOf<PostCommands> { SilentPostCommands }
