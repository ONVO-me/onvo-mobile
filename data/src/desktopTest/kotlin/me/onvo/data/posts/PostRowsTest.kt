package me.onvo.data.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import me.onvo.core.result.getOrNull
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.social.FakeServer
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.posts.PostThread

class PostRowsTest {
    private fun read(json: String): Post = JsonRow(ApiJson.parseToJsonElement(json).jsonObject).post()

    private suspend fun FakeServer.recordedThread(name: String): List<Post> {
        fixture("GET /posts/1", "posts/$name")
        return checkNotNull(api.thread("1").getOrNull()).messages
    }

    @Test
    fun readsARecordedFeed() = runTest {
        val server = FakeServer(this).fixture("GET /feed/home", "feed/home")
        val page = checkNotNull(repository(server).home().load(null).getOrNull())
        assertEquals(20, page.items.size)
        assertTrue(page.next != null)
        val first = page.items.first()
        assertEquals("17", first.id)
        assertEquals("5", first.postId)
        assertEquals(905, first.counts.likes)
        assertEquals("16", first.question?.id)
        assertFalse(first.isComment)
        assertTrue(page.items.all { it.author != null && it.createdAt.toEpochMilliseconds() > 0 })
    }

    @Test
    fun readsEveryKindOfMedia() = runTest {
        val photo = checkNotNull(PostThread.of(FakeServer(this).recordedThread("thread-photo")))
        assertIs<PostMedia.Image>(photo.post.media)
        assertEquals(listOf("12"), photo.replies.map { it.id })

        val invite = PostThread.of(FakeServer(this).recordedThread("thread-game-invite"))?.post?.game
        assertEquals("mosslight", invite?.id)
        assertEquals(GameShareKind.Invite, invite?.kind)

        val movie =
            read("""{"id":1,"media":{"type":"movie","id":27205,"title":"Inception","meta":{"kind":"tv","rate":"8.4","year":"2010"}}}""")
        assertEquals(PostMedia.Movie("27205", "Inception", isSeries = true, rating = 8.4, year = 2010), movie.media)
        val song =
            read(
                """{"id":1,"media":{"type":"song","id":"x","title":"T","subtitle":"A","meta":{"previewUrl":"https://p","duration":1000}}}""",
            )
        assertEquals(PostMedia.Song("x", "T", artist = "A", previewUrl = "https://p", durationMs = 1000), song.media)
        assertEquals(PostMedia.Drawing("u"), read("""{"id":1,"media_type":"draw","media_url":"u"}""").media)
        assertEquals(PostMedia.Image("u.gif", isAnimated = true), read("""{"id":1,"media_type":"image/gif","media_url":"u.gif"}""").media)
        assertEquals(PostMedia.Video("u"), read("""{"id":1,"media_type":"video/mp4","media_url":"u"}""").media)
        assertEquals(PostMedia.Unknown("poll"), read("""{"id":1,"media":{"type":"poll","id":"1"}}""").media)
        // A picture the server lost still has its place.
        assertEquals(PostMedia.Image(""), read("""{"id":1,"media_type":"image/jpeg","media_url":null}""").media)
        assertNull(read("""{"id":1,"media_type":null,"media_url":null,"media":null}""").media)
    }

    @Test
    fun aFieldOfAnotherShapeCostsOnlyItself() {
        val post =
            read("""{"id":7,"counts":"many","viewer":{"liked":1},"author":{"username":"x"},"category":"new","visibility":"circle"}""")
        assertEquals("7", post.id)
        assertEquals(0, post.counts.likes)
        assertTrue(post.viewer.liked)
        assertNull(post.author)
        assertNull(post.category)
        assertEquals(PostAudience.Private, post.audience)
    }

    @Test
    fun neverNamesAnAnonymousWriter() {
        val asked = read("""{"id":1,"question":{"id":2,"author":{"id":9,"username":"secret"}}}""")
        assertEquals(Author.Guest, asked.question?.writer)
        val reply = read("""{"id":1,"is_anonymous":true,"author":{"id":9,"username":"secret"}}""")
        assertEquals(Author.Guest, reply.writer)
        assertTrue(reply.isGuestAuthor)
    }

    @Test
    fun tellsGuestsApartOnlyWhereTheServerAllowsIt() {
        fun guest(hint: String) = read("""{"id":"1","is_anonymous":true,"sender_hint":$hint}""").guestId
        assertEquals("g4f2a1", guest("""{"state":"revealed","id":"g4f2a1","country":null}"""))
        assertEquals(null, guest("""{"state":"locked","id":"g4f2a1"}"""))
        assertEquals(null, guest("null"))
    }

    @Test
    fun aQuoteThatIsGoneKeepsItsPlace() = runTest {
        val quote = PostThread.of(FakeServer(this).recordedThread("thread-quote"))?.post
        assertFalse(checkNotNull(quote).isQuoteGone)
        assertTrue(read("""{"id":1,"quote_message_id":"5","quote":null}""").isQuoteGone)
    }

    @Test
    fun readsPeopleBehindTheNumbers() = runTest {
        val server = FakeServer(this).fixture("GET /posts/1/likers", "posts/likers").fixture("GET /posts/1/reposters", "posts/reposters")
        val posts = repository(server)
        assertEquals(8, posts.likers("1").getOrNull()?.size)
        val reposters = checkNotNull(posts.reposters("1").getOrNull())
        assertEquals(reposters.size, reposters.map { it.id }.toSet().size)
        server.fixture("GET /og", "posts/link-preview")
        assertTrue(checkNotNull(posts.linkPreview("1").getOrNull()).title.isNotEmpty())
    }

    private fun repository(server: FakeServer): PostsRepositoryImpl {
        val news = PostNews()
        return PostsRepositoryImpl(server.api, server.app, EngagementRepositoryImpl(server.api, server.app, news), news)
    }
}
