package me.onvo.shared.posts.card

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import me.onvo.domain.people.Author
import me.onvo.shared.people.AuthorAvatar

/** The face beside a post. It opens the story or the profile, except for guests, who have none. */
@Composable
fun PostFace(
    author: Author,
    modifier: Modifier = Modifier,
    size: Dp = PostMetrics.face,
) = AuthorAvatar(author, modifier, size = size, opens = !author.isGuest)
