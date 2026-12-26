package me.onvo.design.media

import androidx.compose.runtime.Immutable

/**
 * An address that a post links to.
 *
 * @property site the site without "www.".
 * @property path the part after the site, without the scheme or tracking values.
 */
@Immutable
data class LinkTarget(
    val url: String,
    val site: String,
    val path: String,
    val youTubeId: String?,
) {
    companion object {
        private val pattern = Regex("""^https?://([^/?#\s]+)([^?#\s]*)(?:\?([^#\s]*))?(?:#\S*)?$""", RegexOption.IGNORE_CASE)
        private val videoId = Regex("^[A-Za-z0-9_-]{11}$")
        private val youTube = setOf("youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com")

        /** Null for everything that is not a web address, so a card never opens a script or a file. */
        fun of(url: String?): LinkTarget? {
            val address = url?.trim().orEmpty()
            val (authority, path, query) = pattern.find(address)?.destructured ?: return null
            // What stands before an @ only looks like the site.
            if ('@' in authority) return null
            val host = authority.substringBefore(':').lowercase()
            if (host.isEmpty()) return null
            val site = host.removePrefix("www.")
            return LinkTarget(address, site, if (path == "/") "" else path, youTubeId(site, path, query))
        }

        private fun youTubeId(
            site: String,
            path: String,
            query: String,
        ): String? {
            val parts = path.split('/').filter { it.isNotEmpty() }
            val id =
                when {
                    site == "youtu.be" -> parts.firstOrNull()
                    site !in youTube -> null
                    parts.firstOrNull() == "watch" ->
                        query.split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                    parts.size == 2 && parts[0] in setOf("shorts", "embed", "live") -> parts[1]
                    else -> null
                }
            return id?.takeIf(videoId::matches)
        }
    }
}
