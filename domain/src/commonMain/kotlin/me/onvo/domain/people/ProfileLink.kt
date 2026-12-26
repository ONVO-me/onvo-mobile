package me.onvo.domain.people

/** The services a profile can link to. */
enum class LinkType(
    val wire: String,
    val label: String,
    val prefix: String,
) {
    Instagram("ig", "Instagram", "https://instagram.com/"),
    X("tw", "X", "https://x.com/"),
    TikTok("tk", "TikTok", "https://tiktok.com/@"),
    YouTube("yt", "YouTube", "https://youtube.com/@"),
    Spotify("sp", "Spotify", "https://open.spotify.com/user/"),
    GitHub("gh", "GitHub", "https://github.com/"),
    LinkedIn("ln", "LinkedIn", "https://linkedin.com/in/"),
    Facebook("fb", "Facebook", "https://facebook.com/"),
    SoundCloud("sc", "SoundCloud", "https://soundcloud.com/"),
    Pinterest("pt", "Pinterest", "https://pinterest.com/"),
    Snapchat("sn", "Snapchat", "https://snapchat.com/add/"),
    Reddit("rd", "Reddit", "https://reddit.com/user/"),
    WhatsApp("wa", "WhatsApp", "https://wa.me/"),
    Behance("bh", "Behance", "https://behance.net/"),
    Anghami("an", "Anghami", "https://anghami.com/"),
    Email("gm", "Email", "mailto:"),
    ;

    companion object {
        fun of(wire: String?): LinkType? = entries.firstOrNull { it.wire == wire }
    }
}

data class ProfileLink(
    val id: String,
    val type: LinkType,
    val url: String,
    /** Links are saved as one list, so an editor must send this back or it is lost. */
    val title: String? = null,
) {
    /** The address to open. The server stores any text, so only web pages and mail pass. */
    val destination: String?
        get() {
            val raw = url.trim()
            if (raw.isEmpty() || raw == type.prefix || raw.any { it.isWhitespace() || it.isISOControl() }) return null
            val scheme =
                SCHEME
                    .find(raw)
                    ?.groupValues
                    ?.get(1)
                    ?.lowercase()
            return when {
                scheme == "http" || scheme == "https" -> raw.takeIf { WEB.matches(it) }
                scheme == "mailto" -> raw.takeIf { "@" in it }
                scheme != null -> null
                type == LinkType.Email -> raw.takeIf { "@" in it }?.let { "mailto:$it" }
                "." in raw -> "https://$raw".takeIf { WEB.matches(it) }
                else -> type.prefix + raw.trimStart('@')
            }
        }

    companion object {
        const val MAX_COUNT = 20

        // "example.com:8080" has a port, not a scheme.
        private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+-]*):(?![0-9]+(?:/|$))")
        private val WEB = Regex("^https?://[^/?#@\\\\]+(?:[/?#].*)?$", RegexOption.IGNORE_CASE)
    }
}
