package me.onvo.presentation.feature.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShareLinkIntentsTest {
    @Test
    fun rfc3986EncodeLeavesUnreservedCharactersUnchanged() {
        val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        assertEquals(unreserved, ShareLinkIntents.rfc3986Encode(unreserved))
    }

    @Test
    fun rfc3986EncodeEscapesQueryDelimitersThatIosBroke() {
        // iOS bug: CharacterSet.urlQueryAllowed did not escape &, =, +, #, ?, /, :
        val raw = "Q&A = fun + #onvo? yes/no: 100%"
        val encoded = ShareLinkIntents.rfc3986Encode(raw)
        assertFalse(encoded.contains('&'), "Ampersand must be escaped")
        assertFalse(encoded.contains('='), "Equals must be escaped")
        assertFalse(encoded.contains('+'), "Plus must be escaped")
        assertFalse(encoded.contains('#'), "Hash must be escaped")
        assertFalse(encoded.contains(' '), "Space must be escaped as %20")
        assertEquals(
            "Q%26A%20%3D%20fun%20%2B%20%23onvo%3F%20yes%2Fno%3A%20100%25",
            encoded,
        )
    }

    @Test
    fun rfc3986EncodeHandlesUtf8ArabicAndEmoji() {
        assertEquals("%D9%85%D8%B1%D8%AD%D8%A8%D8%A7", ShareLinkIntents.rfc3986Encode("مرحبا"))
        assertEquals("%F0%9F%94%A5", ShareLinkIntents.rfc3986Encode("\uD83D\uDD25"))
    }

    @Test
    fun buildUrlEscapesAmpersandInsideTextWithoutCorruptingQueryParams() {
        val url = "https://onvo.me/p/abc?ref=app&v=3"
        val text = "Cats & dogs = best"

        val xUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.X, url, text)
        assertEquals(
            "https://twitter.com/intent/tweet?url=https%3A%2F%2Fonvo.me%2Fp%2Fabc%3Fref%3Dapp%26v%3D3" +
                "&text=Cats%20%26%20dogs%20%3D%20best",
            xUrl,
        )

        val waUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.WhatsApp, url, text)
        assertEquals(
            "https://wa.me/?text=Cats%20%26%20dogs%20%3D%20best%20https%3A%2F%2Fonvo.me%2Fp%2Fabc%3Fref%3Dapp%26v%3D3",
            waUrl,
        )

        val fbUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.Facebook, url, text)
        assertEquals(
            "https://www.facebook.com/sharer/sharer.php?u=https%3A%2F%2Fonvo.me%2Fp%2Fabc%3Fref%3Dapp%26v%3D3",
            fbUrl,
        )

        val redditUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.Reddit, url, text)
        assertEquals(
            "https://www.reddit.com/submit?url=https%3A%2F%2Fonvo.me%2Fp%2Fabc%3Fref%3Dapp%26v%3D3" +
                "&title=Cats%20%26%20dogs%20%3D%20best",
            redditUrl,
        )

        val linkedInUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.LinkedIn, url, text)
        assertEquals(
            "https://www.linkedin.com/sharing/share-offsite/?url=https%3A%2F%2Fonvo.me%2Fp%2Fabc%3Fref%3Dapp%26v%3D3",
            linkedInUrl,
        )
    }

    @Test
    fun whatsAppOmitsLeadingSpaceWhenTextIsBlank() {
        val waUrl = ShareLinkIntents.buildUrl(ShareSocialTarget.WhatsApp, "https://onvo.me/alice", "")
        assertTrue(waUrl.endsWith("?text=https%3A%2F%2Fonvo.me%2Falice"))
    }
}
