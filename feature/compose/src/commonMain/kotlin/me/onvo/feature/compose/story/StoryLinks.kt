package me.onvo.feature.compose.story

/** Addresses on a sticker. */
internal object StoryLinks {
    private val HOST = Regex("^(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]*[\\p{L}\\p{N}])?\\.)+[\\p{L}]{2,}$")

    /** The full address for what somebody typed, or null when it is none. Only web addresses. */
    fun address(typed: String): String? {
        val text = typed.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() } || text.length > 200) return null
        val scheme = text.substringBefore("://", "").lowercase()
        if (scheme.isNotEmpty() && scheme != "https" && scheme != "http") return null
        val rest = if (scheme.isEmpty()) text else text.substringAfter("://")
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        // Something before an @ could pretend to be another site.
        if (!HOST.matches(host.substringBefore(':'))) return null
        return (scheme.ifEmpty { "https" }) + "://" + rest
    }

    /** What stands on the sticker: the site, without what nobody reads. */
    fun title(address: String): String = address
        .substringAfter("://")
        .removePrefix("www.")
        .substringBefore('?')
        .substringBefore('#')
        .trimEnd('/')
}
