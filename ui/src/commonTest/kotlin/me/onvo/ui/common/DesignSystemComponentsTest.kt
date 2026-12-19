package me.onvo.ui.common

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.domain.feature.profile.SocialLinkKind
import me.onvo.ui.image.resolveOnvoImageUrl

class DesignSystemComponentsTest {
    @Test fun resolveOnvoImageUrlHandlesRelativeAbsoluteAndBlank() {
        assertNull(resolveOnvoImageUrl(null))
        assertNull(resolveOnvoImageUrl("   "))
        assertEquals("https://cdn.onvo.me/a.jpg", resolveOnvoImageUrl("https://cdn.onvo.me/a.jpg"))
        assertEquals("https://onvo.me/media/p.jpg", resolveOnvoImageUrl("/media/p.jpg"))
        assertEquals("https://onvo.me/media/p.jpg", resolveOnvoImageUrl("media/p.jpg"))
    }

    @Test fun socialBrandCoversAllSixteenIosProviders() {
        val iosBrands =
            listOf(
                SocialLinkKind.Instagram,
                SocialLinkKind.Twitter,
                SocialLinkKind.TikTok,
                SocialLinkKind.YouTube,
                SocialLinkKind.Spotify,
                SocialLinkKind.GitHub,
                SocialLinkKind.LinkedIn,
                SocialLinkKind.Facebook,
                SocialLinkKind.SoundCloud,
                SocialLinkKind.Pinterest,
                SocialLinkKind.Snapchat,
                SocialLinkKind.Reddit,
                SocialLinkKind.WhatsApp,
                SocialLinkKind.Behance,
                SocialLinkKind.Anghami,
                SocialLinkKind.Email,
            )
        iosBrands.forEach { kind ->
            assertNotNull(SocialBrand.drawableResource(kind), "Missing drawable for $kind")
        }
    }

    @Test fun cropRectCentersAndClampsWithinSourceBounds() {
        // Landscape 2000x1000 cropped to square 300x300 at 1x zoom -> center 1000x1000
        val square = computeCropRect(2000, 1000, 300f, 300f, scale = 1f, offsetPx = Offset.Zero)
        assertEquals(500, square.left)
        assertEquals(0, square.top)
        assertEquals(1000, square.width)
        assertEquals(1000, square.height)

        // Zoomed 2x + extreme pan stays strictly inside [0..sourceWidth, 0..sourceHeight]
        val zoomed = computeCropRect(1080, 1920, 360f, 450f, scale = 2f, offsetPx = Offset(5000f, -5000f))
        assertTrue(zoomed.left >= 0 && zoomed.top >= 0)
        assertTrue(zoomed.right <= 1080 && zoomed.bottom <= 1920)
        assertEquals(540, zoomed.width)
    }

    @Test fun toastCenterSeparatesBannersFromErrors() {
        ToastCenter.dismissBanner()
        ToastCenter.dismissError()

        ToastCenter.success("Saved")
        assertEquals("Saved", ToastCenter.currentBanner.value?.message)
        assertEquals(ToastStyle.Success, ToastCenter.currentBanner.value?.style)
        assertNull(ToastCenter.currentError.value)

        ToastCenter.error("Failed")
        assertEquals("Failed", ToastCenter.currentError.value?.message)
        assertEquals(ToastStyle.Error, ToastCenter.currentError.value?.style)

        ToastCenter.dismissBanner()
        ToastCenter.dismissError()
        assertNull(ToastCenter.currentBanner.value)
        assertNull(ToastCenter.currentError.value)
    }
}
