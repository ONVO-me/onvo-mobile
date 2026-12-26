package me.onvo.shared.posts.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.domain.posts.PostMedia
import me.onvo.shared.posts.desk.LocalPostCommands

/** What of a song can be played here, or null when its service has no preview. */
val PostMedia.Song.track: Track?
    get() =
        previewUrl?.takeIf { it.startsWith("https://") }?.let {
            Track(id, title, artist.orEmpty(), album, artwork, it, durationMs, serviceUrl)
        }

/** Only Spotify may open from a post. The address comes with the post, not from us. */
internal val PostMedia.Song.serviceUrl: String? get() = url?.takeIf { it.startsWith("https://open.spotify.com/") }

/**
 * A song with its picture. A tap plays the preview here and goes on while the person reads. A song
 * without a preview opens at its service.
 */
@Composable
fun SongCard(
    song: PostMedia.Song,
    modifier: Modifier = Modifier,
) {
    val commands = LocalPostCommands.current
    val music by commands.music.collectAsStateWithLifecycle()
    val position = commands.musicPosition.collectAsStateWithLifecycle()
    val track = song.track
    val mine = music.takeIf { track != null && it.current?.id == track.id }
    val service = song.serviceUrl
    val label = tr("feed.a11y.song", "title" to song.title)
    val open: (() -> Unit)? =
        when {
            track != null -> ({ commands.play(track) })
            service != null -> ({ commands.openUrl(service) })
            else -> null
        }
    val action =
        when {
            track == null -> tr("feed.card.openSong", "title" to song.title)
            mine?.isPlaying == true -> tr("posts.song.pause")
            else -> tr("posts.song.play")
        }
    val radius = OnvoShape.xl
    Row(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .then(if (open == null) Modifier else Modifier.pressable(onClick = open, label = action))
            .semantics(mergeDescendants = true) { contentDescription = label }
            .clip(radius)
            .background(OnvoTheme.colors.fill)
            .playedPart(mine, OnvoTheme.colors.fillPressed) { position.value }
            .padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(
            song.artwork,
            null,
            Modifier.size(56.dp).clip(OnvoShape.md).artEdge(OnvoShape.md),
            placeholder = ImagePlaceholder.Tone(song.title),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(song.title, style = OnvoTheme.type.label, color = OnvoTheme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            song.artist?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (open != null) PlayMark(mine, isLink = track == null)
    }
}

@Composable
private fun PlayMark(
    music: MusicState?,
    isLink: Boolean,
) {
    Box(
        Modifier.padding(end = OnvoSpacing.sm).size(38.dp).background(OnvoTheme.colors.text, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val color = OnvoTheme.colors.canvas
        when {
            music?.isPlaying == true && music.isBuffering -> Spinner(size = 18.dp, color = color)
            isLink -> Icon(OnvoIcon.ArrowUpRight, null, size = 18.dp, tint = color)
            else -> Icon(if (music?.isPlaying == true) OnvoIcon.Pause else OnvoIcon.Play, null, isSolid = true, size = 18.dp, tint = color)
        }
    }
}

/** The part of the preview that was heard, as a tone behind the words. Read while drawing only. */
private fun Modifier.playedPart(
    music: MusicState?,
    color: Color,
    position: () -> Long,
): Modifier {
    if (music == null || music.durationMs <= 0) return this
    return drawWithContent {
        val width = size.width * (position().toFloat() / music.durationMs).coerceIn(0f, 1f)
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        drawRect(color, topLeft = Offset(x, 0f), size = Size(width, size.height))
        drawContent()
    }
}
