package me.onvo.presentation.feature.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class ShareCardCacheTest {
    private fun key(
        templateId: String,
        locale: String = "en",
        hasAvatar: Boolean = false,
    ): ShareCardCacheKey =
        ShareCardCacheKey(
            templateId = templateId,
            isProfile = false,
            displayName = "Alex",
            username = "alex",
            verified = true,
            headline = "Hello",
            question = "Why?",
            avatarUrl = null,
            guestAvatarUrl = null,
            hasAvatarBitmap = hasAvatar,
            hasGuestAvatarBitmap = false,
            localeCode = locale,
        )

    @Test
    fun lruEvictsLeastRecentlyUsedEntry() = runTest {
        val cache = ShareCardLruCache<String>(maxEntries = 2)
        val k1 = key("noir")
        val k2 = key("mono")
        val k3 = key("ocean")

        cache.put(k1, "v1")
        cache.put(k2, "v2")
        // Touch k1 so k2 becomes the eldest.
        assertEquals("v1", cache.get(k1))

        cache.put(k3, "v3")

        assertEquals(2, cache.size())
        assertEquals("v1", cache.get(k1))
        assertNull(cache.get(k2))
        assertEquals("v3", cache.get(k3))
    }

    @Test
    fun cacheDistinguishesLocaleAndAvatarAvailability() = runTest {
        val cache = ShareCardLruCache<String>(maxEntries = 4)
        val enNoAvatar = key("noir", locale = "en", hasAvatar = false)
        val enWithAvatar = key("noir", locale = "en", hasAvatar = true)
        val arNoAvatar = key("noir", locale = "ar", hasAvatar = false)

        cache.put(enNoAvatar, "en0")
        cache.put(enWithAvatar, "en1")
        cache.put(arNoAvatar, "ar0")

        assertEquals("en0", cache.get(enNoAvatar))
        assertEquals("en1", cache.get(enWithAvatar))
        assertEquals("ar0", cache.get(arNoAvatar))
    }
}
