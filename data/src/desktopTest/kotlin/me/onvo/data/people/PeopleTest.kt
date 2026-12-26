package me.onvo.data.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.media.UploadsRepositoryImpl
import me.onvo.data.posts.PostNews
import me.onvo.data.social.Answer
import me.onvo.data.social.FakeServer
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowFailure
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileSkin
import me.onvo.domain.posts.PostChange
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.picture.pictureEncoder

class PeopleTest {
    private class Parts(
        test: TestScope,
    ) {
        val server = FakeServer(test)
        val news = PostNews()
        val follows = FollowsRepositoryImpl(server.api, server.app, news)
        val people = PeopleRepositoryImpl(server.api, follows, UploadsRepositoryImpl(server.api, server.http, server.app, pictureEncoder()))
        val failures = mutableListOf<FollowFailure>()
        val changes = mutableListOf<PostChange>()

        init {
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) { follows.failures.toList(failures) }
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) { news.changes.toList(changes) }
        }

        fun follow(person: Author) = follows.relationships.value.follow(person)
    }

    private val open = Author("5", "open")
    private val private = Author("61", "theo", isPrivate = true)
    private val following = """{"data":{"following":true,"requested":false}}"""

    @Test
    fun readsRecordedProfiles() = runTest {
        val parts = Parts(this)
        parts.server.fixture("GET /users/maya", "users/profile-plus").fixture("GET /users/theo", "users/profile-private-requested")
        parts.server.fixture("GET /users/skin", "users/profile-gaming-skin").fixture("GET /users/header", "users/profile-header-image")
        val maya = checkNotNull(parts.people.load("@maya").getOrNull())
        assertEquals(14, maya.counts.followers)
        assertEquals(FollowState.Following, maya.follow)
        assertEquals("2", maya.storyId)
        assertTrue(maya.links.any { it.type == LinkType.Spotify })
        assertEquals("plus", maya.author.membershipBadge)
        assertEquals(maya, parts.people.peek("MAYA"))
        assertEquals(maya, parts.people.peek("2"))
        assertEquals(
            FollowState.Requested,
            parts.people
                .load("theo")
                .getOrNull()
                ?.follow,
        )
        assertEquals(
            ProfileSkin.Gamer,
            parts.people
                .load("skin")
                .getOrNull()
                ?.skin,
        )
        assertEquals(
            ProfileHeader.Image,
            parts.people
                .load("header")
                .getOrNull()
                ?.header,
        )
    }

    @Test
    fun readsEveryListOfPeople() = runTest {
        val parts = Parts(this)
        parts.server.fixture("GET /users/follows/followers", "users/followers").fixture("GET /users/follows/following", "users/following")
        parts.server.fixture("GET /follow-requests", "follows/requests").fixture("GET /users/suggested", "users/suggested")
        val followers =
            checkNotNull(
                parts.people
                    .followers("2")
                    .load(null)
                    .getOrNull(),
            )
        assertEquals(20, followers.items.size)
        assertEquals("eyJpZCI6MzN9", followers.next)
        assertTrue(
            checkNotNull(
                parts.people
                    .following("2")
                    .load(null)
                    .getOrNull(),
            ).items.isNotEmpty(),
        )
        assertEquals(
            4,
            parts.follows
                .requests()
                .load(null)
                .getOrNull()
                ?.items
                ?.size,
        )
        assertEquals(
            10,
            parts.people
                .suggested()
                .getOrNull()
                ?.size,
        )
    }

    @Test
    fun aFollowShowsAtOnceAndFollowsTheAnswer() = runTest {
        val parts = Parts(this)
        // The account was public a moment ago.
        parts.server.on("POST /follows", """{"data":{"following":false,"requested":true}}""")
        parts.follows.toggle(open)
        runCurrent()
        assertEquals(FollowState.Requested, parts.follow(open))
        parts.follows.toggle(private)
        assertEquals(FollowState.None, parts.follow(private))
        runCurrent()
        assertEquals(FollowState.Requested, parts.follow(private))
    }

    @Test
    fun aRefusedFollowIsTakenBackAndNamed() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /follows", FakeServer.error("forbidden"), 403)
        parts.follows.toggle(open)
        runCurrent()
        assertEquals(FollowState.None, parts.follow(open))
        assertEquals("5", parts.failures.single().userId)
    }

    @Test
    fun aSecondTapWaitsForTheFirst() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("POST /follows") {
            gate.await()
            Answer(following)
        }
        val first = async { parts.follows.setFollowing(open, true) }
        runCurrent()
        assertEquals(FollowState.Following, parts.follow(open))
        parts.follows.setFollowing(open, false)
        gate.complete(Unit)
        assertEquals(FollowState.Following, first.await().getOrNull())
        assertEquals(listOf("POST /follows"), parts.server.lines)
    }

    @Test
    fun aFollowOfTheLastAccountIsForgotten() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("POST /follows") {
            gate.await()
            Answer(FakeServer.error("forbidden"), 403)
        }
        parts.follows.toggle(open)
        runCurrent()
        SessionGeneration.advance()
        parts.follows.clearSession()
        gate.complete(Unit)
        runCurrent()
        assertEquals(FollowState.None, parts.follow(open))
        assertTrue(
            parts.follows.relationships.value.busy
                .isEmpty(),
        )
        assertTrue(parts.failures.isEmpty())
    }

    @Test
    fun aProfileAskedForBeforeATapDoesNotUndoIt() = runTest {
        val parts = Parts(this)
        val gate = CompletableDeferred<Unit>()
        parts.server.on("GET /users/member3") {
            gate.await()
            Answer(FakeServer.fixture("users/profile-blocked").replace("\"is_muted\": true", "\"is_muted\": false"))
        }
        parts.server.on("POST /follows", following)
        val loading = async { parts.people.load("member3") }
        runCurrent()
        parts.follows.setFollowing(Author("15", "member3"), true)
        gate.complete(Unit)
        assertEquals(FollowState.Following, loading.await().getOrNull()?.follow)
    }

    @Test
    fun blockingEndsTheFollowAndTakesTheirPostsAway() = runTest {
        val parts = Parts(this)
        parts.server
            .on(
                "POST /follows",
                following,
            ).on("POST /mutes", FakeServer.EMPTY)
            .on("POST /mutes", FakeServer.error("internal_error"), 500)
        parts.follows.setFollowing(open, true)
        assertIs<AppResult.Success<Unit>>(parts.follows.setBlocked("5", true))
        assertTrue(
            parts.follows.relationships.value
                .isBlocked("5"),
        )
        assertEquals(FollowState.None, parts.follow(open))
        assertEquals<List<PostChange>>(listOf(PostChange.RemovedAuthor("5")), parts.changes)
        assertIs<AppResult.Failure<AppError>>(parts.follows.setBlocked("5", false))
        assertTrue(
            parts.follows.relationships.value
                .isBlocked("5"),
        )
    }

    @Test
    fun aRequestThatWasTakenBackIsNoError() = runTest {
        val parts = Parts(this)
        parts.server.on("POST /follow-requests/approve", FakeServer.error("not_found"), 404)
        parts.server.on("POST /follow-requests/decline", FakeServer.error("not_found"), 404)
        assertFalse(checkNotNull(parts.follows.accept("5").getOrNull()))
        assertIs<AppResult.Success<Unit>>(parts.follows.decline("5"))
    }

    @Test
    fun searchNeedsTwoCharacters() = runTest {
        val parts = Parts(this)
        parts.server.fixture("GET /users/search", "users/search")
        assertEquals(
            0,
            parts.people
                .search(" @m ")
                .getOrNull()
                ?.size,
        )
        assertTrue(parts.server.seen.isEmpty())
        assertTrue(checkNotNull(parts.people.search("@ma").getOrNull()).isNotEmpty())
        assertEquals(
            "ma",
            parts.server.seen
                .single()
                .query["q"],
        )
    }
}
