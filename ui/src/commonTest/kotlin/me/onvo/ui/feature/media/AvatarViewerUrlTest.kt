package me.onvo.ui.feature.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AvatarViewerUrlTest {
    @Test
    fun prefers_explicit_large_url_when_present() {
        val result =
            resolveLargeAvatarUrl(
                url = "https://cdn.onvo.me/profile/123.jpg",
                urlLarge = "https://cdn.onvo.me/custom/123_400.jpg",
            )
        assertEquals("https://cdn.onvo.me/custom/123_400.jpg", result)
    }

    @Test
    fun derives_profile_large_from_last_profile_segment() {
        val result =
            resolveLargeAvatarUrl(
                url = "https://cdn.onvo.me/profile/user/profile/123.jpg",
                urlLarge = null,
            )
        assertEquals("https://cdn.onvo.me/profile/user/profile_large/123.jpg", result)
    }

    @Test
    fun returns_null_when_url_has_no_profile_segment() {
        assertNull(resolveLargeAvatarUrl(url = "https://lh3.googleusercontent.com/avatar.png", urlLarge = null))
        assertNull(resolveLargeAvatarUrl(url = null, urlLarge = null))
        assertNull(resolveLargeAvatarUrl(url = "", urlLarge = "   "))
    }
}
