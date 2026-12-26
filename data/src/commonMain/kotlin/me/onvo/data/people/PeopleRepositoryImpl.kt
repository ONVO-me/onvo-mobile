package me.onvo.data.people

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.flatMap
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.session.forThisAccount
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.PeopleSearch
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileHeader
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileUpdate
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache

class PeopleRepositoryImpl(
    private val api: Api,
    private val follows: FollowsRepositoryImpl,
    private val uploads: UploadsRepository,
) : PeopleRepository,
    SessionScopedCache {
    /** Profiles by id, those used last at the end. */
    private val known = MutableStateFlow<PersistentMap<String, Profile>>(persistentMapOf())

    override fun peek(user: String): Profile? = known.value.find(user)?.let(follows.relationships.value::applyTo)

    override fun observe(user: String): Flow<Profile?> = combine(known, follows.relationships) { profiles, mine ->
        profiles.find(user)?.let(mine::applyTo)
    }.distinctUntilChanged()

    private fun Map<String, Profile>.find(user: String): Profile? {
        val name = user.trimStart('@')
        return get(name) ?: values.firstOrNull { it.username.equals(name, ignoreCase = true) }
    }

    override suspend fun load(user: String): AppResult<Profile, AppError> {
        val request = ApiRequest.get("users/${user.trimStart('@')}", cached = true)
        val login = SessionGeneration.current
        // The profile of the last visit, until the server has answered.
        if (peek(user) == null) api.cached(request) { it.profile() }?.let { keep(it, login) }
        val since = follows.moment
        return when (val answer = forThisAccount { api.fresh(request) { it.profile() } }) {
            is AppResult.Success -> {
                keep(answer.value, login)
                follows.learn(answer.value, since)
                AppResult.success(follows.relationships.value.applyTo(answer.value))
            }

            is AppResult.Failure -> peek(user)?.takeIf { answer.error.isOffline }?.let { AppResult.success(it) } ?: answer
        }
    }

    private fun keep(
        profile: Profile,
        login: Long,
    ) {
        if (login != SessionGeneration.current) return
        known.update { profiles ->
            profiles.mutate { all ->
                all.remove(profile.id)
                all[profile.id] = profile
                while (all.size > REMEMBERED) all.remove(all.keys.first())
            }
        }
    }

    // Lists

    override fun followers(userId: String): PageSource<Author> = people("users/follows/followers", userId)

    override fun following(userId: String): PageSource<Author> = people("users/follows/following", userId)

    private fun people(
        path: String,
        userId: String,
    ): PageSource<Author> = api.page({ ApiRequest.get(path, "user_id" to userId, "cursor" to it, "limit" to 30) }) { it.author() }

    override suspend fun suggested(
        limit: Int,
        similarTo: String?,
    ): AppResult<ImmutableList<Author>, AppError> = api
        .list("users/suggested", "limit" to limit.coerceIn(1, 30), "similar_to" to similarTo) { it.author() }
        .map { it.toImmutableList() }

    override suspend fun search(
        query: String,
        limit: Int,
    ): AppResult<ImmutableList<Author>, AppError> {
        val text = PeopleSearch.query(query)
        // The server refuses a single character.
        if (text.length < 2) return AppResult.success(persistentListOf())
        return api.list("users/search", "q" to text, "limit" to limit.coerceIn(1, PeopleSearch.LIMIT)) { it.author() }.map { people ->
            val mine = follows.relationships.value
            PeopleSearch.ranked(people, text) { mine.follow(it) == FollowState.Following }.toImmutableList()
        }
    }

    // The own profile

    override suspend fun update(
        me: String,
        update: ProfileUpdate,
    ): AppResult<Profile, AppError> = if (update.isEmpty) load(me) else saved(me, api.post("settings/profile", update.json()))

    override suspend fun setLinks(
        me: String,
        links: List<ProfileLink>,
    ): AppResult<Profile, AppError> {
        val rows = links.take(ProfileLink.MAX_COUNT).map { jsonBody("type" to it.type.wire, "url" to it.url, "title" to it.title) }
        return saved(me, api.post("settings/links", jsonBody("links" to rows)))
    }

    override suspend fun setAvatar(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ): AppResult<Profile, AppError> = uploads
        .upload(picture, UploadKind.Avatar, onProgress)
        .flatMap { update(me, ProfileUpdate(avatarUploadId = it.id)) }

    override suspend fun removeAvatar(me: String): AppResult<Profile, AppError> = update(me, ProfileUpdate(clearAvatar = true))

    override suspend fun setCover(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ): AppResult<Profile, AppError> = uploads
        .upload(picture, UploadKind.Header, onProgress)
        .flatMap { update(me, ProfileUpdate(header = ProfileHeader.Image, headerUploadId = it.id)) }

    /** The change is stored. When it can not be read back at once, the profile as it is known has to do. */
    private suspend fun saved(
        me: String,
        answer: EmptyResult<AppError>,
    ): AppResult<Profile, AppError> = answer.flatMap {
        val fresh = load(me)
        peek(me)?.takeIf { fresh is AppResult.Failure }?.let { AppResult.success(it) } ?: fresh
    }

    override fun clearSession() {
        known.value = persistentMapOf()
    }

    private companion object {
        const val REMEMBERED = 100
    }
}

private fun ProfileUpdate.json() = jsonBody(
    "display_name" to displayName,
    "given_name" to givenName,
    "bio" to bio,
    "country" to country,
    "avatar_upload_id" to avatarUploadId,
    "clear_avatar" to clearAvatar,
    "preferred_categories" to preferredCategories?.take(ProfileUpdate.MAX_INTERESTS),
    "profile_skin" to skin?.wire,
    "profile_header" to header?.wire,
    "header_upload_id" to headerUploadId,
    "small_avatar" to smallAvatar,
    "show_country" to showCountry,
    "show_room" to showRoom,
)
