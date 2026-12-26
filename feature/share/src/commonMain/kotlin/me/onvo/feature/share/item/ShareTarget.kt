package me.onvo.feature.share.item

import me.onvo.design.brand.SocialBrand

/** The pages of other platforms that take a link. An installed app opens its page itself. */
internal enum class ShareTarget(
    val title: String,
    val brand: SocialBrand,
) {
    WhatsApp("WhatsApp", SocialBrand.WhatsApp),
    X("X", SocialBrand.X),
    Telegram("Telegram", SocialBrand.Telegram),
    Facebook("Facebook", SocialBrand.Facebook),
    Reddit("Reddit", SocialBrand.Reddit),
    LinkedIn("LinkedIn", SocialBrand.LinkedIn),
    ;

    fun address(
        link: String,
        text: String,
    ): String = when (this) {
        X -> page("https://twitter.com/intent/tweet", "url" to link, "text" to text)
        WhatsApp -> page("https://wa.me/", "text" to if (text.isEmpty()) link else "$text $link")
        Telegram -> page("https://t.me/share/url", "url" to link, "text" to text)
        Facebook -> page("https://www.facebook.com/sharer/sharer.php", "u" to link)
        Reddit -> page("https://www.reddit.com/submit", "url" to link, "title" to text)
        LinkedIn -> page("https://www.linkedin.com/sharing/share-offsite/", "url" to link)
    }

    private fun page(
        address: String,
        vararg values: Pair<String, String>,
    ): String = values.joinToString("&", prefix = "$address?") { (name, value) -> "$name=${value.encoded()}" }

    /** Everything that is not plain is encoded, a plus sign too: these pages read it as a space. */
    private fun String.encoded(): String = buildString {
        for (byte in this@encoded.encodeToByteArray()) {
            val sign = byte.toInt().toChar()
            if (byte >= 0 && (sign.isLetterOrDigit() || sign in "-._~")) {
                append(sign)
            } else {
                append('%').append((byte.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
            }
        }
    }
}
