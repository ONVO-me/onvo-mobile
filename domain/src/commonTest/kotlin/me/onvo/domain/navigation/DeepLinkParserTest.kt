package me.onvo.domain.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeepLinkParserTest {
    @Test
    fun parsePush_reply_like_repost_and_bookmark_route_to_thread() {
        for (type in listOf("reply", "like", "repost", "bookmark")) {
            val link =
                DeepLinkParser.parsePush(
                    mapOf(
                        "type" to type,
                        "post_id" to "9",
                        "message_id" to "22",
                        "recipient_id" to "7",
                    ),
                )
            assertEquals(
                DeepLink(
                    target = DeepLinkTarget.Thread(postId = "9", messageId = "22"),
                    recipientId = "7",
                ),
                link,
            )
        }
    }

    @Test
    fun parsePush_falls_back_from_post_id_to_target_id_and_notifications_when_missing() {
        val withTargetId =
            DeepLinkParser.parsePush(
                mapOf("type" to "like", "target_id" to "42"),
            )
        assertEquals(
            DeepLink(target = DeepLinkTarget.Thread(postId = "42", messageId = null)),
            withTargetId,
        )

        val missingTarget = DeepLinkParser.parsePush(mapOf("type" to "bookmark"))
        assertEquals(DeepLink(target = DeepLinkTarget.Notifications), missingTarget)
    }

    @Test
    fun parsePush_follow_prefers_actor_id_then_actor_username_then_notifications() {
        val byId =
            DeepLinkParser.parsePush(
                mapOf("type" to "follow", "actor_id" to "7", "actor_username" to "sam"),
            )
        assertEquals(DeepLink(DeepLinkTarget.Profile("7")), byId)

        val byUsername =
            DeepLinkParser.parsePush(
                mapOf("type" to "follow", "actor_username" to "sam"),
            )
        assertEquals(DeepLink(DeepLinkTarget.Profile("sam")), byUsername)

        val empty = DeepLinkParser.parsePush(mapOf("type" to "follow"))
        assertEquals(DeepLink(DeepLinkTarget.Notifications), empty)
    }

    @Test
    fun parsePush_message_distinguishes_dm_and_question() {
        val dm =
            DeepLinkParser.parsePush(
                mapOf(
                    "type" to "message",
                    "kind" to "dm",
                    "actor_id" to "15",
                    "actor_username" to "nora",
                    "recipient_id" to "2",
                ),
            )
        assertEquals(
            DeepLink(DeepLinkTarget.Dm(userId = "15", username = "nora"), recipientId = "2"),
            dm,
        )

        val question =
            DeepLinkParser.parsePush(
                mapOf("type" to "message", "target_id" to "37"),
            )
        assertEquals(DeepLink(DeepLinkTarget.Question(messageId = "37")), question)

        assertNull(DeepLinkParser.parsePush(mapOf("type" to "message", "kind" to "dm")))
        assertNull(DeepLinkParser.parsePush(mapOf("type" to "message")))
    }

    @Test
    fun parsePush_story_types_and_unknown_type() {
        for (type in listOf("story_like", "story_view", "story_comment")) {
            val link = DeepLinkParser.parsePush(mapOf("type" to type, "target_id" to "88"))
            assertEquals(DeepLink(DeepLinkTarget.Story("88")), link)
        }
        assertEquals(
            DeepLink(DeepLinkTarget.Notifications),
            DeepLinkParser.parsePush(mapOf("type" to "story_like")),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Notifications),
            DeepLinkParser.parsePush(mapOf("type" to "system_announcement")),
        )
        assertNull(DeepLinkParser.parsePush(emptyMap()))
        assertNull(DeepLinkParser.parsePush(mapOf("type" to "   ")))
    }

    @Test
    fun shouldDeliver_and_routeFor_drop_mismatched_recipient_or_signed_out() {
        val scoped = DeepLink(DeepLinkTarget.Thread("9"), recipientId = "42")
        assertTrue(DeepLinkParser.shouldDeliver(scoped, currentUserId = "42"))
        assertFalse(DeepLinkParser.shouldDeliver(scoped, currentUserId = "99"))
        assertFalse(DeepLinkParser.shouldDeliver(scoped, currentUserId = null))

        val unscoped = DeepLink(DeepLinkTarget.Thread("9"), recipientId = null)
        assertTrue(DeepLinkParser.shouldDeliver(unscoped, currentUserId = "42"))
        assertTrue(DeepLinkParser.shouldDeliver(unscoped, currentUserId = null))

        val payload = mapOf("type" to "bookmark", "post_id" to "9", "recipient_id" to "42")
        assertEquals(DeepLinkTarget.Thread("9"), DeepLinkParser.routeFor(payload, "42"))
        assertNull(DeepLinkParser.routeFor(payload, "7"))
        assertNull(DeepLinkParser.routeFor(payload, null))
    }

    @Test
    fun parseUrl_custom_onvo_scheme_routes_all_targets_and_ignores_oauth() {
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("9", "22")),
            DeepLinkParser.parseUrl("onvo://thread/9?message_id=22"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("9", "22")),
            DeepLinkParser.parseUrl("onvo://p/9?messageId=22"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Profile("sam")),
            DeepLinkParser.parseUrl("onvo://profile/@sam"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Category("technology")),
            DeepLinkParser.parseUrl("onvo://category/technology"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Question("37")),
            DeepLinkParser.parseUrl("onvo://question/37"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Dm("15", "nora")),
            DeepLinkParser.parseUrl("onvo://dm/15?username=nora"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Story("88")),
            DeepLinkParser.parseUrl("onvo://story/88"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Bookmarks),
            DeepLinkParser.parseUrl("onvo://bookmarks"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Notifications),
            DeepLinkParser.parseUrl("onvo://notifications"),
        )
        assertNull(DeepLinkParser.parseUrl("onvo://oauth/google/callback?nonce=abc&ott=xyz"))
    }

    @Test
    fun parseUrl_web_links_match_onvo_me_shapes_and_reject_reserved_and_foreign_hosts() {
        assertEquals(
            DeepLink(DeepLinkTarget.Profile("sam")),
            DeepLinkParser.parseUrl("https://onvo.me/sam"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Profile("sam")),
            DeepLinkParser.parseUrl("https://www.onvo.me/@sam#bio"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("101", null)),
            DeepLinkParser.parseUrl("https://onvo.me/sam/msg/101"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("101", "202")),
            DeepLinkParser.parseUrl("https://onvo.me/thread/101?message_id=202"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("101", null)),
            DeepLinkParser.parseUrl("https://onvo.me/p/101"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Thread("101", null)),
            DeepLinkParser.parseUrl("https://onvo.me/timeline/101"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Category("sports")),
            DeepLinkParser.parseUrl("https://onvo.me/discover/sports"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Dm("15", "")),
            DeepLinkParser.parseUrl("https://onvo.me/inbox/messages/15"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Question("37")),
            DeepLinkParser.parseUrl("https://onvo.me/inbox/37"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Bookmarks),
            DeepLinkParser.parseUrl("https://onvo.me/bookmarks"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Notifications),
            DeepLinkParser.parseUrl("https://onvo.me/notifications"),
        )
        assertEquals(
            DeepLink(DeepLinkTarget.Story("55")),
            DeepLinkParser.parseUrl("https://onvo.me/story/55"),
        )

        // Reserved web paths, root, and foreign hosts return null.
        assertNull(DeepLinkParser.parseUrl("https://onvo.me/"))
        assertNull(DeepLinkParser.parseUrl("https://onvo.me/login"))
        assertNull(DeepLinkParser.parseUrl("https://onvo.me/settings"))
        assertNull(DeepLinkParser.parseUrl("https://onvo.me/privacy"))
        assertNull(DeepLinkParser.parseUrl("https://api.onvo.me/v3/posts"))
        assertNull(DeepLinkParser.parseUrl("https://example.com/sam"))
        assertNull(DeepLinkParser.parseUrl("not-a-url"))
    }

    @Test
    fun pendingDeepLinks_offer_and_consume_updates_state() {
        val holder = PendingDeepLinks()
        assertNull(holder.pending.value)

        val link = DeepLink(DeepLinkTarget.Bookmarks)
        holder.offer(link)
        assertEquals(link, holder.pending.value)

        holder.consume()
        assertNull(holder.pending.value)
    }
}
