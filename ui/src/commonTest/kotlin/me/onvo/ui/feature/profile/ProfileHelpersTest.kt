package me.onvo.ui.feature.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.domain.feature.profile.SocialLink
import me.onvo.domain.feature.profile.SocialLinkKind

class ProfileHelpersTest {
    @Test
    fun resolveSocialLinkUrl_preserves_scheme_and_prepends_https_or_mailto() {
        assertEquals(
            "https://x.com/onvo",
            resolveSocialLinkUrl(SocialLink(SocialLinkKind.Twitter, "https://x.com/onvo")),
        )
        assertEquals(
            "https://x.com/onvo",
            resolveSocialLinkUrl(SocialLink(SocialLinkKind.Twitter, "x.com/onvo")),
        )
        assertEquals(
            "mailto:hello@onvo.me",
            resolveSocialLinkUrl(SocialLink(SocialLinkKind.Email, "hello@onvo.me")),
        )
        assertEquals(
            "mailto:hello@onvo.me",
            resolveSocialLinkUrl(SocialLink(SocialLinkKind.Email, "mailto:hello@onvo.me")),
        )
        assertNull(resolveSocialLinkUrl(SocialLink(SocialLinkKind.Instagram, "   ")))
    }

    @Test
    fun formatCompactNumber_formats_thousands_and_millions() {
        assertEquals("0", formatCompactNumber(0))
        assertEquals("999", formatCompactNumber(999))
        assertEquals("1K", formatCompactNumber(1_000))
        assertEquals("1.2K", formatCompactNumber(1_240))
        assertEquals("120K", formatCompactNumber(120_400))
        assertEquals("1.5M", formatCompactNumber(1_500_000))
    }

    @Test
    fun formatCompactDisplayCount_keeps_server_abbreviated_strings() {
        assertEquals("1.2K", formatCompactDisplayCount("1.2K"))
        assertEquals("1.5K", formatCompactDisplayCount("1500"))
        assertEquals("0", formatCompactDisplayCount("  "))
    }
}
