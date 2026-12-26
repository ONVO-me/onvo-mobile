package me.onvo.shared.posts.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import me.onvo.core.format.ContentLink
import me.onvo.design.media.LinkCard
import me.onvo.design.media.LinkTarget
import me.onvo.domain.games.PastedGame
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.LocalPostCommands
import me.onvo.shared.posts.text.postLinks

/** Where a text without anything attached leads to: a game of ours, or another site. */
internal sealed interface PostTarget {
    data class Game(
        val game: PastedGame,
    ) : PostTarget

    data class Site(
        val link: LinkTarget,
    ) : PostTarget

    companion object {
        /** The last address in the text, because that is where people put it. */
        fun of(post: Post): PostTarget? {
            val body = post.body ?: return null
            if (post.media != null || post.quoteId != null || "http" !in body.lowercase()) return null
            return when (val link = postLinks(body).lastOrNull { it is ContentLink.Web || it is ContentLink.Game }) {
                is ContentLink.Game -> PastedGame.parse(link.url)?.let(::Game)
                is ContentLink.Web -> LinkTarget.of(link.url)?.let(::Site)
                else -> null
            }
        }
    }
}

@Composable
internal fun PostLink(
    post: Post,
    modifier: Modifier = Modifier,
) {
    val target = remember(post.body, post.media, post.quoteId) { PostTarget.of(post) } ?: return
    val commands = LocalPostCommands.current
    when (target) {
        is PostTarget.Game -> PostGame(post, target.game.ref, modifier, isAnswerable = false)
        is PostTarget.Site -> LinkCard(target.link, modifier, onOpen = { commands.openUrl(target.link.url) })
    }
}
