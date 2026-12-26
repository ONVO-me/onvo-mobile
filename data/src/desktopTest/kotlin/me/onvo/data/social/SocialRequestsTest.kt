package me.onvo.data.social

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.data.media.UploadsRepositoryImpl
import me.onvo.data.notifications.NotificationsRepositoryImpl
import me.onvo.data.people.FollowsRepositoryImpl
import me.onvo.data.people.PeopleRepositoryImpl
import me.onvo.data.posts.EngagementRepositoryImpl
import me.onvo.data.posts.PostNews
import me.onvo.data.posts.PostsRepositoryImpl
import me.onvo.data.posts.RepliesRepositoryImpl
import me.onvo.data.reports.ReportsRepositoryImpl
import me.onvo.data.stories.StoriesRepositoryImpl
import me.onvo.domain.games.GameShare
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.people.Author
import me.onvo.domain.people.LinkType
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileSkin
import me.onvo.domain.people.ProfileUpdate
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.reports.ReportReason
import me.onvo.domain.reports.ReportTarget
import me.onvo.domain.stories.StoryParcel
import me.onvo.platform.picture.pictureEncoder

/** Every write goes out exactly as the server recorded it from the reference client. */
class SocialRequestsTest {
    private class Parts(
        val server: FakeServer,
    ) {
        val news = PostNews()
        val engagement = EngagementRepositoryImpl(server.api, server.app, news)
        val posts = PostsRepositoryImpl(server.api, server.app, engagement, news)
        val replies = RepliesRepositoryImpl(server.api, server.app, news, me = { null })
        val follows = FollowsRepositoryImpl(server.api, server.app, news)
        val uploads = UploadsRepositoryImpl(server.api, server.http, server.app, pictureEncoder())
        val people = PeopleRepositoryImpl(server.api, follows, uploads)
        val stories = StoriesRepositoryImpl(server.api, server.app, uploads)
        val notifications = NotificationsRepositoryImpl(server.api)
        val reports = ReportsRepositoryImpl(server.api)
    }

    private val post = Post(id = "363", postId = "272")
    private val me = Author("3", "leo")

    private fun check(
        name: String,
        send: suspend Parts.() -> Unit,
    ) = runTest {
        val wanted = FakeServer.recorded(name)
        val line = wanted.getValue("method").jsonPrimitive.content + " " + wanted.getValue("path").jsonPrimitive.content
        val server = FakeServer(this).on(line, FakeServer.EMPTY)
        Parts(server).send()
        testScheduler.advanceTimeBy(2_000)
        runCurrent()
        val sent = server.seen.firstOrNull { it.line == line }
        assertEquals(line, sent?.line, "$name sent ${server.lines}")
        val body = wanted["body"]
        if (body != null) assertEquals(body, sent?.body, name)
    }

    @Test
    fun likesSavesAndReposts() {
        check("posts/write-like") { engagement.toggle(EngagementKind.Like, post) }
        check("posts/write-unlike") { engagement.toggle(EngagementKind.Like, post.copy(viewer = Post.Viewer(liked = true))) }
        check("posts/write-bookmark") { engagement.toggle(EngagementKind.Save, post) }
        check("posts/write-unbookmark") { engagement.toggle(EngagementKind.Save, post.copy(viewer = Post.Viewer(bookmarked = true))) }
        check("posts/write-repost") { engagement.toggle(EngagementKind.Repost, post) }
        check("posts/write-unrepost") { engagement.toggle(EngagementKind.Repost, post.copy(viewer = Post.Viewer(reposted = true))) }
        check("feed/write-events") { engagement.dwell("363", 2400) }
    }

    @Test
    fun posts() {
        check("posts/write-create") { posts.create(PostDraft("First light on the ferry. Nobody talks, everybody smiles. ")) }
        check("posts/write-create-game") {
            posts.create(PostDraft("Took me three evenings to get the last tram home.", PostAttachment.Game(GameShare("night-line"))))
        }
        check("posts/write-create-game-room") {
            val share = GameShare("slipstream", GameShareKind.Room, room = "000045a4212cf8547bce")
            posts.create(PostDraft("We are on the track now.", PostAttachment.Game(share)))
        }
        check("posts/write-quote") { posts.quote("363", "This is why I moved here.") }
        check("posts/write-edit") {
            posts.edit("363", "First light on the ferry. Nobody talks, everybody smiles. (Bring a scarf.)")
        }
        check("posts/write-delete") { posts.delete(Post(id = "372", postId = "280")) }
        check("posts/write-hide") { posts.setHidden("272", true) }
        check("posts/write-unhide") { posts.setHidden("272", false) }
        check("posts/write-share") { posts.shareLink("363") }
        check("posts/write-view") { posts.opened("272") }
    }

    @Test
    fun photoOfAPost() {
        val wanted = FakeServer.recorded("posts/write-create-photo").getValue("body") as Map<*, *>

        fun text(key: String) = (wanted[key] as kotlinx.serialization.json.JsonPrimitive).content
        val file = UploadedFile(text("media_upload_id"), text("media_url"), text("media_type"), persistentMapOf())
        check("posts/write-create-photo") { posts.create(PostDraft(text("body"), PostAttachment.Photo(file))) }
    }

    @Test
    fun replies() {
        check("posts/write-reply") { replies.send(post, "The 6:10 one is the best.", me) }
        check("posts/write-reply-anonymous") { replies.send(post, "I was on that boat.", Author.Guest) }
        check("posts/write-reply-nested") {
            replies.send(post, " Agreed, the coffee is still hot.", me, target = Post(id = "368", postId = "272", isComment = true))
        }
    }

    @Test
    fun people() {
        check("settings/write-block-user") { follows.setBlocked("15", true) }
        check("follows/write-approve") { follows.accept("5") }
        check("follows/write-decline") { follows.decline("5") }
        check("follows/write-remove-follower") { follows.removeFollower("5") }
        check("settings/write-profile") { people.update("3", ProfileUpdate(skin = ProfileSkin.Gamer, showCountry = true)) }
        check("settings/write-profile-text") {
            people.update("3", ProfileUpdate(displayName = "Isla Murphy", bio = "Making quiet games about loud cities."))
        }
        check("settings/write-profile-header") {
            val file = "f6941f14-458d-4ea9-b8ae-18cf43652461"
            people.update("3", ProfileUpdate(header = ProfileHeader.Image, headerUploadId = file))
        }
        check("settings/write-links") { people.setLinks("3", listOf(ProfileLink("1", LinkType.GitHub, "https://github.com/isla"))) }
    }

    @Test
    fun stories() {
        check("stories/write-create-game") {
            val share = GameShare("high-wire", GameShareKind.Invite)
            stories.publish(StoryParcel(StoryParcel.Content.Game(share, "Who can cross without falling?")), "3")
        }
        check("stories/write-caption") { stories.setCaption("15", "Above the clouds, below the noise") }
        check("stories/write-delete") { stories.delete("15") }
        check("stories/write-comment-anonymous") { stories.comment("15", "Where is this?", isAnonymous = true) }
        check("stories/write-comment-like") { stories.setCommentLiked("11", true) }
        check("stories/write-comment-unlike") { stories.setCommentLiked("11", false) }
    }

    @Test
    fun notificationsAndReports() {
        check("notifications/write-read") { notifications.read("43") }
        check("notifications/write-read-all") { notifications.readAll() }
        check("notifications/write-delete") { notifications.remove("32") }
        check("notifications/write-mute") { notifications.setMuted("275", true) }
        check("reports/write-message") { reports.submit(ReportTarget.Message, "26", ReportReason.Spam, " Fixture ") }
        check("reports/write-message-again") { reports.submit(ReportTarget.Message, "26", ReportReason.Spam, " ") }
    }
}
