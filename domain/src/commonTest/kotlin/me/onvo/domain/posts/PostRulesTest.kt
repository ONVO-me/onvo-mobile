package me.onvo.domain.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import me.onvo.domain.people.Author

class PostRulesTest {
    private val post = Post(id = "1", postId = "10", author = Author("7", "maya"), counts = Post.Counts(likes = 3))

    @Test
    fun aTapChangesTheLoadedNumberByOneAtMost() {
        val key = Engagements.Key("1", EngagementKind.Like)
        val liked = Engagements().with(key, true)
        assertEquals(4, liked.applyTo(post).counts.likes)
        // The server counts the like already.
        val fresh = post.copy(viewer = Post.Viewer(liked = true), counts = Post.Counts(likes = 4))
        assertSame(fresh, liked.applyTo(fresh))
        assertEquals(
            3,
            liked
                .with(key, false)
                .applyTo(fresh)
                .counts.likes,
        )
        assertEquals(
            0,
            liked
                .with(key, false)
                .applyTo(fresh.copy(counts = Post.Counts()))
                .counts.likes,
        )
    }

    @Test
    fun onlyTheAuthorEditsAndOnlyTheOwnerOfAThreadDeletesReplies() {
        val own = PostPermissions.of(post, me = "7")
        assertTrue(own.canEdit && own.canDelete)
        assertFalse(own.canReport || own.canBlock || own.canHide)
        val guest = PostPermissions.of(post, me = null)
        assertFalse(guest.canEdit || guest.canDelete)

        val reply = post.copy(id = "2", isComment = true, author = Author("8", "leo"))
        assertTrue(PostPermissions.of(reply, me = "8", threadOwner = "7").canEdit)
        assertFalse(PostPermissions.of(reply, me = "8", threadOwner = "7").canDelete)
        assertTrue(PostPermissions.of(reply, me = "7", threadOwner = "7").canDelete)
        val anonymous = post.copy(isAnonymous = true, author = null, isComment = true)
        assertFalse(PostPermissions.of(anonymous, me = "7").canBlock)
        assertTrue(PostPermissions.of(anonymous, me = "7", isOwnGuest = true).canEdit)
    }

    @Test
    fun aBlockedPersonLeavesNothingBehind() {
        val change = PostChange.RemovedAuthor("7")
        assertNull(post.after(change))
        assertNull(Post(id = "2", repostedBy = Author("7", "maya")).after(change))
        val quoting = Post(id = "3", quoteId = "1", quote = Post.Quote("1", "10", author = Author("7", "maya")))
        assertNull(quoting.after(change)?.quote)
        assertEquals(true, quoting.after(change)?.isQuoteGone)
    }

    @Test
    fun timePassesOnlyWhileTheFeedIsWatched() {
        val clock = TestTimeSource()
        val seen = mutableListOf<String>()
        val visits = FeedVisits(clock, { seen += it }) { id, time -> seen += "$id ${time.inWholeSeconds}" }
        visits.show(setOf("1"))
        assertTrue(seen.isEmpty())
        visits.isWatched = true
        clock += 3.seconds
        visits.show(setOf("1", "2"))
        visits.isWatched = false
        clock += 60.seconds
        visits.isWatched = true
        clock += 2.seconds
        visits.show(emptySet())
        assertEquals(listOf("1", "2", "1 3", "2 0", "1", "2", "1 2", "2 2"), seen)
        assertTrue(FeedVisits.isSeen(top = -900, height = 3_000, screen = 1_000))
        assertFalse(FeedVisits.isSeen(top = 900, height = 400, screen = 1_000))
    }
}
