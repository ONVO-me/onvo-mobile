package me.onvo.data.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.onvo.core.paging.PagedPhase
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.social.Answer
import me.onvo.data.social.FakeServer
import me.onvo.data.social.feedJson
import me.onvo.data.social.postJson
import me.onvo.data.social.threadJson
import me.onvo.domain.posts.EngagementFailure
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostList
import me.onvo.domain.session.SessionGeneration

class EngagementTest {
    private class Parts(
        test: TestScope,
    ) {
        val server = FakeServer(test)
        val news = PostNews()
        val engagement = EngagementRepositoryImpl(server.api, server.app, news)
        val posts = PostsRepositoryImpl(server.api, server.app, engagement, news)
        val failures = mutableListOf<EngagementFailure>()
        val changes = mutableListOf<PostChange>()

        init {
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) { engagement.failures.toList(failures) }
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) { news.changes.toList(changes) }
        }

        fun likes(post: Post) = engagement.engagements.value.count(EngagementKind.Like, post)

        fun isLiked(post: Post) = engagement.engagements.value.isOn(EngagementKind.Like, post)
    }

    private val post = Post(id = "1", postId = "10", counts = Post.Counts(likes = 3))

    @Test
    fun showsATapAtOnceAndSendsTheLastOne() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("POST /likes") {
            gate.await()
            Answer(FakeServer.EMPTY)
        }
        parts.server.on("DELETE /likes", FakeServer.EMPTY)
        parts.engagement.toggle(EngagementKind.Like, post)
        assertEquals(4, parts.likes(post))
        runCurrent()
        repeat(3) { parts.engagement.toggle(EngagementKind.Like, post) }
        assertFalse(parts.isLiked(post))
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("POST /likes", "DELETE /likes"), parts.server.lines)
        assertEquals(3, parts.likes(post))
    }

    @Test
    fun takesARefusedTapBack() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /likes", FakeServer.error("internal_error"), 500)
        parts.engagement.toggle(EngagementKind.Like, post)
        runCurrent()
        assertFalse(parts.isLiked(post))
        assertEquals(EngagementKind.Like, parts.failures.single().kind)
        assertTrue(parts.changes.isEmpty())
    }

    @Test
    fun aPostThatIsGoneLeavesEveryList() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /bookmarks", FakeServer.error("not_found"), 404)
        parts.engagement.toggle(EngagementKind.Save, post)
        runCurrent()
        assertEquals<List<PostChange>>(listOf(PostChange.Removed("10")), parts.changes)
    }

    @Test
    fun nothingOfALoginReachesTheNextOne() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("POST /likes") {
            gate.await()
            Answer(FakeServer.error("internal_error"), 500)
        }
        parts.engagement.toggle(EngagementKind.Like, post)
        runCurrent()
        SessionGeneration.advance()
        parts.engagement.clearSession()
        assertFalse(parts.isLiked(post))
        // The next person taps the same post while the old request is still on its way.
        parts.server.on("DELETE /likes", FakeServer.EMPTY)
        val theirs = post.copy(viewer = Post.Viewer(liked = true))
        parts.engagement.toggle(EngagementKind.Like, theirs)
        gate.complete(Unit)
        runCurrent()
        assertFalse(parts.isLiked(theirs))
        assertTrue(parts.failures.isEmpty())
        assertEquals(1, parts.server.count("DELETE /likes"))
    }

    @Test
    fun aPageOfTheLastLoginIsNotKept() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("GET /feed/following") {
            gate.await()
            Answer(feedJson(postJson(1, 10)))
        }
        val asked = launch { parts.posts.following().load(null) }
        runCurrent()
        SessionGeneration.advance()
        parts.posts.clearSession()
        gate.complete(Unit)
        asked.join()
        assertTrue(asked.isCancelled)
        assertEquals(null, parts.posts.peek("10"))
    }

    @Test
    fun aNewerPageWinsOverAnOldTap() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /likes", FakeServer.EMPTY)
        // Taken back on another device.
        parts.server.on("GET /posts/10", threadJson(postJson(1, post = 10, liked = false)))
        parts.engagement.toggle(EngagementKind.Like, post)
        runCurrent()
        assertTrue(parts.isLiked(post))
        val fresh = checkNotNull(parts.posts.load("10").getOrNull())
        assertFalse(parts.isLiked(fresh))
    }

    @Test
    fun everyListFollowsATapAndAnEdit() = runTest {
        val parts = Parts(this)
        parts.server
            .on("GET /feed/following", feedJson(postJson(1, 10), postJson(2, 20), next = "a"))
            // The feed moved on, so the second page repeats a post.
            .on("GET /feed/following", feedJson(postJson(2, 20), postJson(3, 30)))
            .on("POST /likes", FakeServer.EMPTY)
            .on("PATCH /messages/2", FakeServer.EMPTY)
            .on("DELETE /messages", FakeServer.EMPTY)
        val list = PostList(backgroundScope, parts.posts.following(), parts.posts, parts.engagement)
        list.load()
        runCurrent()
        list.loadMore()
        runCurrent()
        assertEquals(PagedPhase.Loaded, list.state.value.phase)
        assertEquals(
            listOf("1", "2", "3"),
            list.state.value.items
                .map { it.id },
        )

        parts.engagement.toggle(EngagementKind.Like, list.state.value.items[0])
        runCurrent()
        assertEquals(
            4,
            list.state.value.items[0]
                .counts.likes,
        )
        assertEquals(
            4,
            parts.posts
                .peek("10")
                ?.counts
                ?.likes,
        )

        parts.posts.edit("2", " New words ")
        runCurrent()
        assertEquals(
            "New words",
            list.state.value.items[1]
                .body,
        )

        parts.posts.delete(list.state.value.items[1])
        runCurrent()
        assertEquals(
            listOf("1", "3"),
            list.state.value.items
                .map { it.id },
        )
        assertEquals(null, parts.posts.peek("20"))
    }

    @Test
    fun aPostTheServerDidNotDeleteStays() = runTest {
        val parts = Parts(this)
        parts.server.on("DELETE /messages", """{"data":{"affected":0}}""")
        val answer = parts.posts.delete(post)
        assertTrue(answer is AppResult.Failure)
        assertEquals(listOf<PostChange>(PostChange.ThreadChanged("10")), parts.changes)
    }

    @Test
    fun reportsWhatWasSeenTogetherAndOnce() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /feed/events", FakeServer.EMPTY)
        parts.engagement.impression("1")
        parts.engagement.impression("1")
        parts.engagement.dwell("1", 900)
        parts.engagement.dwell("1", 900_000)
        advanceTimeBy(1_600)
        runCurrent()
        val events = parts.events(0)
        assertEquals(listOf("impression", "dwell"), events.map { it.text("type") })
        assertEquals("600000", events[1].text("dwell_ms"))
        parts.engagement.impression("1")
        parts.engagement.flush()
        runCurrent()
        assertEquals(1, parts.server.seen.size)
    }

    @Test
    fun aLostReportMayBeObservedAgain() = runTest {
        val parts = Parts(this)
        parts.server.offline("POST /feed/events").on("POST /feed/events", FakeServer.EMPTY)
        repeat(2) {
            parts.engagement.impression("1")
            parts.engagement.flush()
            advanceTimeBy(1_600)
            runCurrent()
        }
        assertTrue(parts.server.count("POST /feed/events") >= 2)
    }

    private fun Parts.events(index: Int): List<JsonObject> = checkNotNull(server.seen[index].body)
        .jsonObject
        .getValue("events")
        .jsonArray
        .map { it.jsonObject }

    private fun JsonObject.text(key: String) = (get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content
}
