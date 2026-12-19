package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.domain.repository.*

class StoryDiscussionImpl(private val client: HttpClient) : StoryDiscussion {
    override suspend fun comments(storyId: String) =
        client.v3<List<Comment>>("stories/$storyId/comments").map { rows -> rows.map { it.domain() } }

    override suspend fun comment(storyId: String, body: String, parent: String?, anonymous: Boolean): AppResult<StoryComment, AppError> {
        val parentId = parent?.toLongOrNull()?.takeIf { it > 0 }
        if (parent != null && parentId == null) return AppResult.failure(AppError.Network.ClientError(422, "Invalid parent"))
        return client.v3<Comment>("stories/$storyId/comments", HttpMethod.Post, buildJsonObject {
            put("body", body.trim())
            put("is_anonymous", anonymous)
            if (parentId != null) put("parent_comment_id", parentId)
        }).map { it.domain() }
    }

    override suspend fun likeComment(id: String, like: Boolean) =
        client.v3<Reaction>("stories/comments/$id/likes", if (like) HttpMethod.Post else HttpMethod.Delete)
            .map { it.liked }

    override suspend fun editCaption(storyId: String, caption: String) =
        client.ack("stories/$storyId", HttpMethod.Patch, buildJsonObject { put("caption", caption.trim()) })

    override suspend fun likers(storyId: String) =
        client.v3<List<Person>>("stories/$storyId/likers").map { people -> people.map { it.domain() } }

    @Serializable private data class Reaction(val liked: Boolean)
    @Serializable private data class Person(
        val id: String, val username: String? = null,
        @SerialName("display_name") val name: String? = null,
        @SerialName("avatar_url") val avatar: String? = null,
    ) {
        fun domain() = StoryPerson(id, username.orEmpty(), name?.takeIf(String::isNotBlank) ?: username.orEmpty(), avatar)
    }
    @Serializable private data class Comment(
        val id: String,
        val author: Person? = null,
        val body: String,
        @SerialName("is_anonymous") val anonymous: Boolean,
        val likes: Int,
        val liked: Boolean,
        val replies: List<Comment> = emptyList(),
        @SerialName("created_at") val createdAt: String? = null,
    ) {
        fun domain(): StoryComment = StoryComment(
            id = id,
            author = author?.takeUnless { anonymous || it.id.isEmpty() }?.domain(),
            body = body,
            likes = likes,
            liked = liked,
            replies = replies.map { it.domain() },
            createdAt = createdAt,
        )
    }
}

class QuestionActionsImpl(private val client: HttpClient) : QuestionActions {
    @Serializable private data class Muted(val muted: Boolean)
    override suspend fun muteGuest(alias: String, mute: Boolean) =
        client.v3<Muted>("mutes", HttpMethod.Post, buildJsonObject {
            put("target_vuse", alias)
            put("action", if (mute) "mute" else "unmute")
        }).map { it.muted }
    override suspend fun unsend(id: String) = client.ack("messages/$id/unsend", HttpMethod.Post)
    override suspend fun region(id: String) = client.v3<Location>("messages/$id/sender-location")
        .map { SenderRegion(it.country, it.city, it.lat, it.lng, it.precise) }

    @Serializable private data class Location(
        val country: String? = null,
        val city: String? = null,
        val lat: Double? = null,
        val lng: Double? = null,
        val precise: Boolean = false,
    )
}
