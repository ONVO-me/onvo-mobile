package me.onvo.design.media

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme

/** How the media of a post, a question or a message is shown. */
@Immutable
sealed interface MediaAttachment {
    data class Resource(
        val resource: MediaResource,
    ) : MediaAttachment

    data class Pictures(
        val items: List<MediaItem>,
    ) : MediaAttachment

    data class Video(
        val url: String,
        val poster: String? = null,
        val aspect: Float? = null,
    ) : MediaAttachment

    data class Link(
        val target: LinkTarget,
    ) : MediaAttachment

    /** A film or song that the provider no longer has. */
    data object Unavailable : MediaAttachment

    companion object {
        /**
         * Reads the media fields of a post. Null when there is nothing to show.
         *
         * @param url `media_url`
         * @param type `media_type`
         * @param media the item that the server resolved from a catalogue
         */
        fun of(
            url: String?,
            type: String?,
            media: JsonObject? = null,
        ): MediaAttachment? {
            val kind = type?.lowercase().orEmpty()
            MediaResource.of(kind.ifEmpty { null }, media)?.let { return Resource(it) }
            if (kind == "movie" || kind == "song" || kind == "music") return Unavailable
            if (url == null || MediaUrl.resolve(url, origin = "https://relative.invalid") == null) return null
            if (kind.startsWith("video")) return Video(url)
            val target = LinkTarget.of(url)
            if (target != null && (kind == "link" || target.youTubeId != null)) return Link(target)
            // Uploads have been called "image/webp", "draw" and nothing at all over the years.
            return Pictures(listOf(MediaItem(url)))
        }
    }
}

/**
 * The media of a post, question or message. Shared games and rooms have their own cards.
 *
 * @param onOpenLink gets the address of a link, film or song that was tapped.
 */
@Composable
fun MediaEmbed(
    attachment: MediaAttachment,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 360.dp,
    onOpenLink: (url: String) -> Unit,
) {
    when (attachment) {
        is MediaAttachment.Resource -> ResourceCard(attachment.resource, modifier, onOpenLink)
        is MediaAttachment.Pictures -> MediaGrid(attachment.items, modifier, maxHeight)
        is MediaAttachment.Video -> {
            val item =
                remember(attachment) {
                    MediaItem(attachment.url, isVideo = true, poster = attachment.poster, aspect = attachment.aspect)
                }
            VideoEmbed(
                item,
                modifier.fillMaxWidth().then(
                    if (attachment.aspect ==
                        null
                    ) {
                        Modifier.height(maxHeight * 0.7f)
                    } else {
                        Modifier
                    },
                ),
                maxHeight,
            )
        }
        is MediaAttachment.Link -> LinkCard(attachment.target, modifier, onOpen = { onOpenLink(attachment.target.url) })
        MediaAttachment.Unavailable ->
            Text(tr("notif.unavailable"), modifier, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}
