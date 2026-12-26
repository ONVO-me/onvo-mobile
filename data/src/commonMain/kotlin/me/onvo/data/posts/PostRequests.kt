package me.onvo.data.posts

import io.ktor.http.HttpMethod
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostAudience
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.ThreadPage

/** One page of a post with its replies. A page around a [focus] has no following page. */
internal suspend fun Api.thread(
    postId: String,
    cursor: String? = null,
    focus: String? = null,
): AppResult<ThreadPage, AppError> {
    val request =
        if (focus == null) {
            ApiRequest.get("posts/$postId", "limit" to 30, "cursor" to cursor)
        } else {
            ApiRequest.get("posts/$postId", "limit" to 16, "focus_id" to focus)
        }
    return page({ request }) { it.post() }
        .load(null)
        .map { ThreadPage(it.items.toImmutableList(), it.next.takeIf { focus == null }) }
}

internal fun PostDraft.json(): JsonObject = jsonBody(
    "body" to body?.trim()?.takeIf { it.isNotEmpty() },
    *attachment.fields(),
    "category" to category?.slug,
    "visibility" to audience.takeIf { it != PostAudience.Public }?.wire,
)

internal fun PostAttachment?.fields(): Array<Pair<String, Any?>> = when (this) {
    null -> emptyArray()

    is PostAttachment.Photo ->
        arrayOf(
            "media_type" to if (isDrawing) "draw" else file.mime,
            "media_url" to file.url,
            "media_upload_id" to file.id,
        )

    is PostAttachment.Game -> arrayOf("media" to share.body())

    is PostAttachment.Catalog ->
        arrayOf("media" to jsonBody("type" to reference.type, "id" to reference.id, "kind" to reference.kind))
}

/** Creates or removes something that both can be done to again without harm. */
internal fun repeatable(
    path: String,
    body: JsonObject?,
    isOn: Boolean = true,
) = ApiRequest(if (isOn) HttpMethod.Post else HttpMethod.Delete, path, body = body, isRepeatable = true)
