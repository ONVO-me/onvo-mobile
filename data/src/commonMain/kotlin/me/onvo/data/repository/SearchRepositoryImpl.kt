package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.feature.profile.SocialLink
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.SearchRepository

/**
 * onvo-new-api (`/v3`) implementation of [SearchRepository].
 *
 * Goes through the shared Ktor client (`<host>/v3/` base + Bearer). Success is the `{ data }`
 * [Envelope]; failures arrive with a real non-2xx status + `{ error:{code,message} }` mapped by
 * [toAppErrorOrNull].
 *
 * TODO(backend gap): onvo-new-api only ships USER search (`GET /v3/users/search`). There is no
 * hashtag / post / full-text search endpoint, so [searchUsers] is the only search surface that can
 * be migrated. If the domain later adds hashtag/post search, those query types have no `/v3` source
 * and must return empty results or a clean failure until the backend grows an endpoint.
 */
class SearchRepositoryImpl(
    private val http: HttpClient,
) : SearchRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    /**
     * People search → `GET /v3/users/search?q=` → `{ data: UserSummary[] }`. Prefix-matches username
     * and display_name, ranked by relevance then follower count; suspended/deleted accounts filtered
     * server-side. A blank query yields an empty list server-side, so we short-circuit it locally too.
     */
    override suspend fun searchUsers(query: String): AppResult<ImmutableList<User>, AppError> = try {
        val q = query.trim()
        if (q.isEmpty()) return AppResult.success(persistentListOf())
        val res =
            http.get {
                url(ApiV3.UsersSearch)
                parameter("q", q)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val users =
            json
                .decodeFromString<Envelope<List<UserSummaryV3Dto>>>(raw)
                .data
                .orEmpty()
                .map { it.toUser() }
                .filter { it.id.isNotBlank() }
        AppResult.success(users.toPersistentList())
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }
}

/**
 * onvo-new-api `UserSummary` — the search/suggested/follow-list row. Thin: id/username/display_name/
 * avatar/bio/is_verified plus the current viewer’s follow state.
 */
@Serializable
internal data class UserSummaryV3Dto(
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("follow_requested") val followRequested: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("is_verified") val isVerified: Boolean = false,
)

/** Map a thin [UserSummaryV3Dto] search row to the domain [User] (counts/links/flags default). */
internal fun UserSummaryV3Dto.toUser(): User = User(
    id = id,
    username = username.removePrefix("@"),
    fullName = displayName.orEmpty(),
    firstName = "",
    bio = bio.orEmpty(),
    avatarUrl = avatarUrl,
    coverUrl = null,
    isVerified = isVerified,
    hasPlus = false,
    postsCount = 0,
    followersCount = "0",
    followingCount = "0",
    socialLinks = persistentListOf<SocialLink>(),
    isBlocked = false,
    isMuted = false,
    isFollowing = isFollowing,
    followRequested = followRequested,
    isPrivate = isPrivate,
    isFollowedBy = false,
)
