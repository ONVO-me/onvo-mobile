package me.onvo.design.media

import androidx.compose.runtime.Immutable

/**
 * A picture or video that can be opened in the viewer: a screenshot, a post's photo, an avatar.
 *
 * @property id unique in its list.
 * @property label what TalkBack says instead of "Photo", such as "Screenshot 2" or a person's name.
 * @property caption a text under the picture in the viewer.
 * @property poster the still picture of a video.
 * @property aspect width divided by height, when it is known before the picture is loaded.
 */
@Immutable
data class MediaItem(
    val url: String,
    val id: String = url,
    val label: String? = null,
    val caption: String? = null,
    val isVideo: Boolean = false,
    val poster: String? = null,
    val aspect: Float? = null,
) {
    /** What is drawn while a video does not play. */
    internal val still: String? get() = if (isVideo) poster else url

    companion object {
        /** One item per address. An address that comes twice still gives two pages. */
        fun list(
            urls: List<String>,
            label: (index: Int) -> String? = { null },
        ): List<MediaItem> {
            val seen = HashMap<String, Int>()
            return urls.mapIndexed { index, url ->
                val repeats = seen[url] ?: 0
                seen[url] = repeats + 1
                MediaItem(url, id = if (repeats == 0) url else "$url#$repeats", label = label(index))
            }
        }
    }
}
