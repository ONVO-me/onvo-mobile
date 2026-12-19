package me.onvo.presentation.feature.share

/**
 * Social destinations for ShareSheet's Link mode, in the exact order shown in iOS
 * `ShareSheet.swift`.
 */
enum class ShareSocialTarget(
    val displayName: String,
) {
    X("X"),
    WhatsApp("WhatsApp"),
    Facebook("Facebook"),
    Reddit("Reddit"),
    LinkedIn("LinkedIn"),
}

/**
 * Builds external web share-intent URLs with strict RFC 3986 percent-encoding.
 *
 * Fixes the iOS bug where `shareEnc` used `CharacterSet.urlQueryAllowed`, which left
 * `&`, `=`, `+`, and `#` unescaped and broke shared text containing those characters.
 */
object ShareLinkIntents {
    /**
     * Percent-encodes [value] per RFC 3986 section 2.3: only unreserved ASCII characters
     * (`ALPHA / DIGIT / "-" / "." / "_" / "~"`) pass through verbatim; every other UTF-8
     * byte is emitted as `%XX` (uppercase hex).
     */
    fun rfc3986Encode(value: String): String {
        if (value.isEmpty()) return ""
        val bytes = value.encodeToByteArray()
        val out = StringBuilder(bytes.size + 16)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreserved(b)) {
                out.append(b.toChar())
            } else {
                out.append('%')
                out.append(HEX_DIGITS[b ushr 4])
                out.append(HEX_DIGITS[b and 0x0F])
            }
        }
        return out.toString()
    }

    fun buildUrl(
        target: ShareSocialTarget,
        url: String,
        text: String,
    ): String {
        val encodedUrl = rfc3986Encode(url)
        val encodedText = rfc3986Encode(text)
        return when (target) {
            ShareSocialTarget.X ->
                "https://twitter.com/intent/tweet?url=$encodedUrl&text=$encodedText"
            ShareSocialTarget.WhatsApp -> {
                val combined = if (text.isBlank()) url else "$text $url"
                "https://wa.me/?text=${rfc3986Encode(combined)}"
            }
            ShareSocialTarget.Facebook ->
                "https://www.facebook.com/sharer/sharer.php?u=$encodedUrl"
            ShareSocialTarget.Reddit ->
                "https://www.reddit.com/submit?url=$encodedUrl&title=$encodedText"
            ShareSocialTarget.LinkedIn ->
                "https://www.linkedin.com/sharing/share-offsite/?url=$encodedUrl"
        }
    }

    private fun isUnreserved(byte: Int): Boolean =
        (byte in 'A'.code..'Z'.code) ||
            (byte in 'a'.code..'z'.code) ||
            (byte in '0'.code..'9'.code) ||
            byte == '-'.code ||
            byte == '.'.code ||
            byte == '_'.code ||
            byte == '~'.code

    private const val HEX_DIGITS = "0123456789ABCDEF"
}
