package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

data class StoryPerson(val id: String, val username: String, val name: String, val avatar: String?)
data class StoryComment(
    val id: String,
    val author: StoryPerson?,
    val body: String,
    val likes: Int,
    val liked: Boolean,
    val replies: List<StoryComment>,
    val createdAt: String? = null,
)

interface StoryDiscussion {
    suspend fun comments(storyId: String): AppResult<List<StoryComment>, AppError>
    suspend fun comment(storyId: String, body: String, parent: String?, anonymous: Boolean): AppResult<StoryComment, AppError>
    suspend fun likeComment(id: String, like: Boolean): AppResult<Boolean, AppError>
    suspend fun editCaption(storyId: String, caption: String): EmptyResult<AppError>
    suspend fun likers(storyId: String): AppResult<List<StoryPerson>, AppError>
}

data class SenderRegion(
    val country: String?,
    val city: String?,
    val lat: Double? = null,
    val lng: Double? = null,
    val precise: Boolean = false,
)
interface QuestionActions {
    suspend fun muteGuest(alias: String, mute: Boolean): AppResult<Boolean, AppError>
    suspend fun unsend(id: String): EmptyResult<AppError>
    suspend fun region(id: String): AppResult<SenderRegion, AppError>
}
