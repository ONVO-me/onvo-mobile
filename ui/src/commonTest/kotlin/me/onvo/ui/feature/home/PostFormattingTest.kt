package me.onvo.ui.feature.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.feed.ViewerActions

class PostFormattingTest {
    @Test
    fun compact_counts_format_under_thousands_and_millions() {
        assertEquals("0", formatCompactCount(0))
        assertEquals("999", formatCompactCount(999))
        assertEquals("1K", formatCompactCount(1_000))
        assertEquals("1.2K", formatCompactCount(1_234))
        assertEquals("100K", formatCompactCount(100_500))
        assertEquals("1M", formatCompactCount(1_000_000))
        assertEquals("2.5M", formatCompactCount(2_540_000))
    }

    @Test
    fun visibility_and_repost_permissions_match_ios_rules() {
        val publicRoot = samplePost(visibility = PostVisibility.Public, isRoot = true)
        val followersRoot = samplePost(visibility = PostVisibility.Followers, isRoot = true)
        val privateRoot = samplePost(visibility = PostVisibility.Private, isRoot = true)
        val publicReply = samplePost(visibility = PostVisibility.Public, isRoot = false)

        assertTrue(publicRoot.isPublic)
        assertTrue(publicRoot.canRepost)
        assertFalse(followersRoot.isPublic)
        assertFalse(followersRoot.canRepost)
        assertFalse(privateRoot.isPublic)
        assertFalse(privateRoot.canRepost)
        assertTrue(publicReply.isPublic)
        assertFalse(publicReply.canRepost)
    }

    @Test
    fun display_name_and_body_text_handle_blanks() {
        val named = samplePost(fullname = "Nora", username = "nora", text = "Hello")
        val noFullname = samplePost(fullname = "  ", username = "nora", text = "   ")

        assertEquals("Nora", named.displayName)
        assertEquals("Hello", named.bodyText())
        assertEquals("nora", noFullname.displayName)
        assertNull(noFullname.bodyText())
    }

    private fun samplePost(
        fullname: String? = "User",
        username: String = "user",
        text: String = "body",
        visibility: PostVisibility = PostVisibility.Public,
        isRoot: Boolean = true,
    ): Post = Post(
        id = "1",
        authorId = "a1",
        authorUsername = username,
        authorFullname = fullname,
        authorAvatarUrl = null,
        authorIsVerified = false,
        createdAt = Instant.fromEpochMilliseconds(0),
        content = PostContent.Text(text),
        replyToId = null,
        originalPostId = null,
        engagement = PostEngagement(0, 0, 0, 0, 0),
        viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
        visibility = visibility,
        isRoot = isRoot,
    )
}
