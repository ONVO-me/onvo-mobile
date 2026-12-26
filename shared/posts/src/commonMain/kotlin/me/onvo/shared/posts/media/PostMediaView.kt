package me.onvo.shared.posts.media

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostMedia

/**
 * The one thing attached to a post: a picture, a GIF, a drawing, a video, a film, a song or a game.
 *
 * @param isQuestion a question shows its game, but its invitation is not for the reader.
 * @param isPage at the top of its thread, where a picture may take its own shape at once.
 */
@Composable
fun PostMediaView(
    post: Post,
    media: PostMedia,
    modifier: Modifier = Modifier,
    isQuestion: Boolean = false,
    isPage: Boolean = false,
) {
    val writer = if (isQuestion) post.question?.writer ?: post.writer else post.writer
    val name = if (writer.isGuest) tr("guest.name") else writer.name
    when (media) {
        is PostMedia.Image -> PostPicture(media.url, tr("feed.a11y.photo", "name" to name), modifier, settles = isPage)
        is PostMedia.Drawing -> PostPicture(media.url, tr("posts.a11y.drawing", "name" to name), modifier, settles = isPage)
        is PostMedia.Video -> PostVideo(media.url, tr("posts.a11y.video", "name" to name), modifier)
        is PostMedia.Movie -> MovieCard(media, modifier)
        is PostMedia.Song -> SongCard(media, modifier)
        is PostMedia.Game -> PostGame(post, media.ref, modifier, isAnswerable = !isQuestion)
        // Something newer than this app.
        is PostMedia.Unknown ->
            Text(tr("notif.unavailable"), modifier, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}
