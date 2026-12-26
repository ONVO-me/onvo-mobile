package me.onvo.data.social

import io.ktor.client.HttpClient
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.api.Api
import me.onvo.data.api.ResponseCache
import me.onvo.data.media.UploadsRepositoryImpl
import me.onvo.data.notifications.NotificationsRepositoryImpl
import me.onvo.data.people.FollowsRepositoryImpl
import me.onvo.data.people.PeopleRepositoryImpl
import me.onvo.data.posts.EngagementRepositoryImpl
import me.onvo.data.posts.PostNews
import me.onvo.data.posts.PostsRepositoryImpl
import me.onvo.data.posts.RepliesRepositoryImpl
import me.onvo.data.stories.StoriesRepositoryImpl
import me.onvo.domain.media.UploadKind
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.stories.StoryFrame
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.platform.picture.pictureEncoder

/**
 * The same repositories against the real server of the test stack. It takes what it made away again.
 *
 *     gw :data:desktopTest --tests '*SocialLiveTest' -Ponvo.liveTests=true
 */
class SocialLiveTest {
    private class Parts(
        http: HttpClient,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val app = AppCoroutineScope(scope)
        val api = Api(http, ResponseCache(folder = null, io = Dispatchers.IO, account = { null }))
        val news = PostNews()
        val engagement = EngagementRepositoryImpl(api, app, news)
        val posts = PostsRepositoryImpl(api, app, engagement, news)
        val replies = RepliesRepositoryImpl(api, app, news, me = { null })
        val follows = FollowsRepositoryImpl(api, app, news)
        val uploads = UploadsRepositoryImpl(api, http, app, pictureEncoder(), allowsLocal = true)
        val people = PeopleRepositoryImpl(api, follows, uploads)
        val stories = StoriesRepositoryImpl(api, app, uploads)
        val notifications = NotificationsRepositoryImpl(api)
    }

    private fun live(
        user: String,
        test: suspend Parts.() -> Unit,
    ) {
        if (!LiveOnvoApi.enabled) return
        runBlocking {
            val parts = Parts(LiveOnvoApi.clientLoggedInAs(user, LiveOnvoApi.DEV_PASSWORD))
            try {
                parts.test()
            } finally {
                parts.scope.cancel()
            }
        }
    }

    private fun <T> AppResult<T, AppError>.ok(what: String): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> fail("$what: $error")
    }

    private suspend fun <T> PageSource<T>.first(what: String): List<T> = load(null).ok(what).items

    private fun picture(): ByteArray {
        val image = BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = Color(0x35, 0x52, 0x8A)
            fillRect(0, 0, 1080, 1920)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test
    fun readsEverything() = live("maya") {
        val home = posts.home()
        val first = home.load(null).ok("home")
        assertTrue(first.items.isNotEmpty())
        val second = home.load(assertNotNull(first.next)).ok("home, page 2").items
        assertTrue(second.none { row -> first.items.any { it.id == row.id } })
        listOf(posts.following() to "following", posts.latest() to "latest", posts.bookmarks() to "bookmarks").forEach { (list, name) ->
            assertTrue(list.first(name).all { it.id.isNotEmpty() })
        }
        val post = first.items.first()
        assertEquals(post.id, posts.load(assertNotNull(post.postId)).ok("thread").id)
        posts.likers(post.id).ok("likers")
        posts.reposters(post.id).ok("reposters")

        val profile = people.load("maya").ok("profile")
        posts.byUser(profile.id).first("own posts")
        posts.answers(profile.id).first("answers")
        posts.comments(profile.id).first("comments")
        people.followers(profile.id).first("followers")
        people.following(profile.id).first("following")
        people.suggested().ok("suggested")
        assertEquals(
            "leo",
            people
                .search("leo")
                .ok("search")
                .first()
                .username,
        )
        follows.requests().first("requests")

        stories.refresh()
        assertTrue(stories.tray.value.isLoaded, "${stories.tray.value.error}")
        stories.tray.value.stories.firstOrNull()?.let {
            stories.open(it.id).ok("story")
            stories.comments(it.id).ok("story comments")
        }
        assertTrue(notifications.pages().first("notifications").all { it.id.isNotEmpty() })
    }

    @Test
    fun publishesAPhotoAndAnswersIt() = live("jae") {
        val file = uploads.upload(picture(), UploadKind.MessageMedia).ok("upload")
        val post = posts.create(PostDraft("A blue wall", PostAttachment.Photo(file))).ok("create")
        try {
            assertIs<PostMedia.Image>(post.media)
            engagement.toggle(EngagementKind.Like, post)
            withTimeout(5_000) {
                while (posts
                        .load(post.postId ?: "")
                        .ok("thread")
                        .viewer.liked
                        .not()
                ) {
                    delay(200)
                }
            }

            replies.send(post, "Very blue", Author("0", "jae"))
            withTimeout(10_000) { replies.pending(post.postId ?: "").first { it.isEmpty() } }
            val thread = posts.thread(assertNotNull(post.postId)).ok("thread")
            assertEquals(listOf("Very blue"), thread.messages.filter(Post::isComment).map { it.body })
            posts.edit(post.id, "A very blue wall").ok("edit")
            assertEquals("A very blue wall", posts.peek(assertNotNull(post.postId))?.body)
        } finally {
            posts.delete(post).ok("delete")
        }
        assertIs<AppResult.Failure<AppError>>(posts.load(assertNotNull(post.postId)))
    }

    @Test
    fun publishesAStory() = live("eli") {
        val me = people.load("eli").ok("profile").id
        val parcel = StoryParcel(StoryParcel.Content.Pictures(persistentListOf(StoryFrame("1", "Blue") { picture() })))
        val result = stories.publish(parcel, me)
        val id = assertIs<StoryPublishResult.Published>(result, "$result").ids.single()
        try {
            val story = assertNotNull(stories.peek(id))
            assertEquals("Blue", story.caption)
            assertNotNull(story.imageUrl)
            stories.setCaption(id, "Bluer").ok("caption")
            assertEquals(
                "Bluer",
                stories
                    .open(id)
                    .ok("open")
                    .story.caption,
            )
            assertTrue(stories.viewers(id).ok("viewers").isEmpty())
        } finally {
            stories.delete(id).ok("delete")
        }
    }
}
