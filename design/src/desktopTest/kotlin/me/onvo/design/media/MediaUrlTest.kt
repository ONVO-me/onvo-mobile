package me.onvo.design.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.runBlocking

class MediaUrlTest {
    private val cover = "https://cdn.example/a/game_full/x.webp?v=2"

    private fun phone(
        width: Int,
        height: Int,
    ) = ImageTarget(width * 3, height * 3)

    @Test
    fun `addresses resolve against the web origin`() {
        val origin = "https://onvo.example"
        assertEquals("https://onvo.example/mark.svg", MediaUrl.resolve("/mark.svg", origin))
        assertEquals("https://cdn.example/a.png", MediaUrl.resolve(" https://cdn.example/a.png ", origin))
        assertEquals("https://cdn.example/a.png", MediaUrl.resolve("//cdn.example/a.png", origin))
        assertNotNull(MediaUrl.resolve("data:image/png;base64,AAAA", origin))
        val refused =
            listOf(null, "", "  ", "javascript:alert(1)", "file:///etc/hosts", "content://media/1", "https://", "java\nscript:alert(1)")
        for (raw in refused) assertNull(MediaUrl.resolve(raw, origin), raw)
        assertNull(MediaUrl.resolve("/mark.svg", ""), "without an origin a relative address leads nowhere")
    }

    @Test
    fun `the smallest stored size that is sharp is used`() {
        assertEquals("https://cdn.example/a/game_thumb/x.webp?v=2", MediaUrl.rendition(cover, phone(120, 68)))
        assertEquals("https://cdn.example/a/game_card/x.webp?v=2", MediaUrl.rendition(cover, phone(180, 101)))
        assertEquals(cover, MediaUrl.rendition(cover, phone(390, 219)))
        assertEquals(cover, MediaUrl.rendition(cover, ImageTarget.Detail))
    }

    @Test
    fun `other addresses stay as they are`() {
        val others =
            listOf(
                "https://cdn.example/a/story_thumb/x.webp",
                "https://other.example/x.png",
                "https://game_full/x.png",
                "data:image/png;base64,AAAA/game_full/x",
            )
        for (url in others) {
            assertEquals(url, MediaUrl.rendition(url, ImageTarget.Detail))
            assertEquals(url, MediaUrl.identity(url))
            assertNull(MediaUrl.preview(url))
        }
    }

    @Test
    fun `all sizes of a picture have one identity`() {
        val small = MediaUrl.rendition(cover, phone(120, 68))
        assertNotEquals(cover, small)
        assertEquals(MediaUrl.identity(cover), MediaUrl.identity(small))
        assertEquals(small, MediaUrl.preview(cover))
    }

    @Test
    fun `a filled frame needs more than a fitted one`() {
        assertFalse(ImageTarget(128, 128).isCovered(256, 100))
        assertTrue(ImageTarget(128, 128, fills = false).isCovered(256, 100))
        assertTrue(ImageTarget(128, 128).isCovered(120, 120), "a tenth larger is not visible")
    }
}

class ImageFailuresTest {
    private val clock = TestTimeSource()
    private val failures = ImageFailures(clock)
    private val url = "https://cdn.example/x.png"

    @Test
    fun `a missing picture rests for minutes`() = runBlocking {
        failures.record(ImageFailure.Lasting, url)
        assertNull(failures.retryDelay(url))
        clock += 599.seconds
        assertTrue(failures.isResting(url))
        clock += 2.seconds
        assertFalse(failures.isResting(url))
    }

    @Test
    fun `a passing problem is tried again a few times`() = runBlocking {
        failures.record(ImageFailure.Passing, url)
        assertEquals(4.seconds, failures.retryDelay(url))
        failures.record(ImageFailure.Passing, url)
        assertEquals(15.seconds, failures.retryDelay(url))
        failures.record(ImageFailure.Passing, url)
        assertNull(failures.retryDelay(url), "the view gives up")
        failures.forget(url)
        assertFalse(failures.isResting(url))
    }

    @Test
    fun `cancelled and offline loads are not failures`() = runBlocking {
        failures.record(ImageFailure.Neutral, url)
        assertFalse(failures.isResting(url))
        assertNull(failures.retryDelay(url))
    }
}
