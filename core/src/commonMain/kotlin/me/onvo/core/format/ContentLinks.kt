package me.onvo.core.format

/** A part of a text that can be tapped. [start] and [end] are positions in the text. */
sealed interface ContentLink {
    val start: Int
    val end: Int

    /** [username] is in small letters and without the @. */
    data class Mention(
        override val start: Int,
        override val end: Int,
        val username: String,
    ) : ContentLink

    /** [tag] is without the #. */
    data class Hashtag(
        override val start: Int,
        override val end: Int,
        val tag: String,
    ) : ContentLink

    /** [url] always starts with http or https, even when the text leaves it out. */
    data class Web(
        override val start: Int,
        override val end: Int,
        val url: String,
    ) : ContentLink

    /** The page of an ONVO game. A `link_…` ID is a private build. */
    data class Game(
        override val start: Int,
        override val end: Int,
        val url: String,
        val game: String,
    ) : ContentLink
}

/** Finds the people, tags and addresses in what somebody wrote. */
object ContentLinks {
    /** The hosts whose `/games/…` pages are games of ONVO. */
    val onvoHosts = setOf("onvo.me", "www.onvo.me")

    // A server only knows these letters. A mail address or a longer word is not a mention.
    private val mention = Regex("""(?<![\p{L}\p{N}_@])@([a-zA-Z0-9_]{2,30})(?![\p{L}\p{N}_])""")
    private val hashtag = Regex("""(?<![\p{L}\p{N}_&/#])#([\p{L}\p{M}\p{N}_]{1,60})""")
    private val address =
        Regex(
            """(?<![\p{L}\p{N}_@./-])(https?://[^\s<>"]+|(?:[a-z0-9-]+\.)+([a-z]{2,24})(?![\p{L}\p{N}_@-])(?:[:/?#][^\s<>"]*)?)""",
            RegexOption.IGNORE_CASE,
        )
    private val gamePath = Regex("""^/games/([A-Za-z0-9_-]+)/?(?:[?#].*)?$""")

    /** Endings that people write without https. Others are more often a missing space after a full stop. */
    private val knownEndings =
        setOf(
            "com",
            "net",
            "org",
            "me",
            "io",
            "dev",
            "app",
            "co",
            "gg",
            "tv",
            "ai",
            "fm",
            "ly",
            "to",
            "gl",
            "be",
            "edu",
            "gov",
            "info",
            "xyz",
            "games",
            "studio",
            "site",
            "online",
            "store",
            "blog",
            "link",
            "live",
            "uk",
            "de",
            "fr",
            "sa",
            "ae",
            "eg",
            "kw",
            "qa",
            "bh",
            "om",
            "jo",
            "ma",
            "tn",
            "dz",
            "iq",
            "lb",
            "ps",
            "sy",
            "ye",
            "sd",
            "us",
            "ca",
            "eu",
            "nl",
            "es",
            "it",
            "tr",
            "in",
        )
    private val brackets = listOf("()", "[]", "{}")
    private const val TRAILING = ".,:;!?'\"…*_~،؛؟»”’"

    /** In reading order, never overlapping. */
    fun find(text: String): List<ContentLink> {
        val found = ArrayList<ContentLink>()
        if ('.' in text || "://" in text) addresses(text, found)
        if ('@' in text) {
            for (match in mention.findAll(text)) {
                found.addFree(ContentLink.Mention(match.range.first, match.range.last + 1, match.groupValues[1].lowercase()))
            }
        }
        if ('#' in text) {
            for (match in hashtag.findAll(text)) {
                val tag = match.groupValues[1]
                // "#1" is a rank and not a topic.
                if (tag.none { it.isLetter() }) continue
                found.addFree(ContentLink.Hashtag(match.range.first, match.range.last + 1, tag))
            }
        }
        found.sortBy { it.start }
        return found
    }

    /** The game behind an address, or null when it is any other page. */
    fun gameOf(url: String): String? {
        val rest = url.substringAfter("://", "")
        val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        // Nothing before an @ and no port: those are ways to look like another site.
        if (rest.substring(0, end).lowercase() !in onvoHosts) return null
        return gamePath.matchEntire(rest.substring(end))?.groupValues?.get(1)
    }

    private fun addresses(
        text: String,
        found: MutableList<ContentLink>,
    ) {
        for (match in address.findAll(text)) {
            val shown = withoutEnding(match.value)
            val hasScheme = shown.startsWith("http://", ignoreCase = true) || shown.startsWith("https://", ignoreCase = true)
            if (hasScheme) {
                val host = shown.substringAfter("://")
                if (host.isEmpty() || !host.first().isLetterOrDigit()) continue
            } else if (match.groupValues[2].lowercase() !in knownEndings) {
                continue
            }
            val url = if (hasScheme) shown else "https://$shown"
            val start = match.range.first
            val game = gameOf(url)
            found +=
                if (game != null) {
                    ContentLink.Game(start, start + shown.length, url, game)
                } else {
                    ContentLink.Web(start, start + shown.length, url)
                }
        }
    }

    /** Punctuation at the end belongs to the sentence, and a bracket only when it was not opened inside. */
    private fun withoutEnding(text: String): String {
        var end = text.length
        while (end > 0 && (text[end - 1] in TRAILING || closesNothing(text, end))) end--
        return text.substring(0, end)
    }

    private fun closesNothing(
        text: String,
        end: Int,
    ): Boolean {
        val pair = brackets.firstOrNull { it[1] == text[end - 1] } ?: return false
        val part = text.substring(0, end)
        return part.count { it == pair[1] } > part.count { it == pair[0] }
    }

    private fun MutableList<ContentLink>.addFree(link: ContentLink) {
        if (none { it.start < link.end && link.start < it.end }) add(link)
    }
}
