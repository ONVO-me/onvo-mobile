package me.onvo.shared.posts.desk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.core.text.Strings
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostPermissions
import me.onvo.navigation.PublicAddress
import me.onvo.testkit.posts.SamplePosts

class PostMenuTest {
    private val samples = SamplePosts()
    private val address = PublicAddress("https://onvo.test")

    private class Commands(
        private val me: String?,
    ) : PostCommands by SilentPostCommands {
        override fun permissions(
            post: Post,
            threadOwner: String?,
        ) = PostPermissions.of(post, me, threadOwner = threadOwner)
    }

    private fun titles(
        post: Post,
        me: String?,
        owner: Author? = null,
    ) = Commands(me).menu(post, "en", owner).map { it.title }

    private fun say(vararg keys: String) = keys.map { Strings.text(it, "en") }

    @Test
    fun `somebody else can be blocked and reported`() {
        val post = samples.post(1)
        val expected =
            say(
                "postMenu.addReply",
                "postMenu.quote",
                "post.share",
                "postMenu.copyLink",
                "feed.menu.copyText",
                "postMenu.viewInteractions",
                "postMenu.hide",
                "postMenu.report",
            ) + Strings.text("postMenu.block", "en", mapOf("username" to "kaito"))
        assertEquals(expected, titles(post, me = "p-1"))
    }

    @Test
    fun `an own post can be changed and is not reported`() {
        val mine = titles(samples.post(1, samples.me), me = "p-1")
        assertTrue(mine.containsAll(say("postMenu.edit", "postMenu.delete")))
        assertTrue(say("postMenu.report", "postMenu.hide").none { it in mine })
    }

    @Test
    fun `only the owner of a thread deletes a reply`() {
        val reply = samples.reply(21, "1", samples.me)
        val delete = say("feed.menu.deleteReply").single()
        assertTrue(delete !in titles(reply, "p-1", samples.person("p-2")))
        assertTrue(delete in titles(reply, "p-1", samples.me))
    }

    @Test
    fun `a post for a few is neither shared nor linked to`() {
        val post = samples.post(1).copy(audience = PostAudience.Followers)
        val shown = titles(post, "p-1")
        assertTrue(say("post.share", "postMenu.copyLink", "postMenu.quote").none { it in shown })
    }

    @Test
    fun `addresses name the author unless nobody may know`() {
        assertEquals("https://onvo.test/kaito/msg/1", address.of(samples.post(1)))
        val guest = samples.guest.copy(author = samples.person("p-2"))
        assertEquals("https://onvo.test/thread/16", address.of(guest))
        val reply = samples.reply(21, "1", samples.person("p-3"))
        assertEquals("https://onvo.test/kaito/msg/1#reply-21", address.of(reply, samples.person("p-2")))
        assertEquals("https://onvo.test/thread/1#reply-21", address.of(reply))
        assertNull(address.of(samples.post(1).copy(postId = null)))
    }

    @Test
    fun `the picture of an anonymous post names nobody`() {
        val item = address.shareItem(samples.post(1).copy(isAnonymous = true))
        assertEquals(true, item?.author?.isGuest)
        assertEquals("anon", item?.author?.username)
    }
}
