package me.onvo.shared.posts.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.domain.games.GameRef
import me.onvo.domain.posts.Post
import me.onvo.domain.rooms.InviteSource
import me.onvo.shared.cards.invite.GameShareCard

/**
 * The game a post recommends, or the invitation to play it.
 *
 * @param isAnswerable false where nobody waits for an answer: in a question and in a pasted link.
 */
@Composable
internal fun PostGame(
    post: Post,
    ref: GameRef,
    modifier: Modifier = Modifier,
    isAnswerable: Boolean = true,
) {
    GameShareCard(
        ref,
        modifier,
        source = InviteSource.Message(post.id).takeIf { isAnswerable && !post.isComment },
        createdAt = post.createdAt,
        author = post.writer,
    )
}
