package me.onvo.shared.posts.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import me.onvo.testkit.posts.SamplePosts

class PostTargetTest {
    private val samples = SamplePosts()

    private fun target(body: String) = PostTarget.of(samples.post(1, body = body))

    @Test
    fun `the last address of a text gets a card`() {
        val site = assertIs<PostTarget.Site>(target("See https://a.example/one and https://www.b.example/two?x=1."))
        assertEquals("b.example", site.link.site)
        assertNull(target("nothing here"))
        assertNull(target("https:// is not an address"))
    }

    @Test
    fun `something attached is enough`() {
        assertNull(PostTarget.of(samples.photo.copy(body = "https://a.example")))
        assertNull(PostTarget.of(samples.quote.copy(body = "https://a.example")))
    }
}
