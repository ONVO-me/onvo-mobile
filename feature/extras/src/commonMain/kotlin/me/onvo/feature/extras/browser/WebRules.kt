package me.onvo.feature.extras.browser

import me.onvo.core.net.WebAddress

/** What the browser does with an address that somebody opens or a page asks for. */
internal sealed interface WebDecision {
    data class Load(
        val url: String,
    ) : WebDecision

    /** Mail and phone numbers belong to other apps. Only after a tap. */
    data class Outside(
        val url: String,
    ) : WebDecision

    data object Refuse : WebDecision
}

internal object WebRules {
    private val outside = setOf("mailto", "tel")

    fun decide(
        raw: String,
        hasGesture: Boolean = true,
    ): WebDecision {
        val address = WebAddress.parse(raw) ?: return WebDecision.Refuse
        return when {
            // "https://bank.example@evil.example" looks like the bank.
            address.hasCredentials -> WebDecision.Refuse
            address.scheme == "https" -> WebDecision.Load(raw.trim())
            // Nothing is read or sent without encryption. A page that has none does not open.
            address.scheme == "http" && address.port == null -> WebDecision.Load("https" + raw.trim().drop("http".length))
            address.scheme in outside && hasGesture -> WebDecision.Outside(raw.trim())
            else -> WebDecision.Refuse
        }
    }

    /** The host as people read it. */
    fun host(url: String): String = WebAddress
        .parse(url)
        ?.host
        ?.lowercase()
        ?.removePrefix("www.")
        .orEmpty()
}
