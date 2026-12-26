package me.onvo.domain.people

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * Profiles and lists of people. Everywhere a `user` is asked for, a user id or a username works.
 * Profiles that come out of here already carry what [FollowsRepository] knows.
 */
interface PeopleRepository {
    /** What is known without asking the server. */
    fun peek(user: String): Profile?

    fun observe(user: String): Flow<Profile?>

    /** Asks the server and updates every [observe]. */
    suspend fun load(user: String): AppResult<Profile, AppError>

    fun followers(userId: String): PageSource<Author>

    fun following(userId: String): PageSource<Author>

    /** People to follow. [similarTo] is the id of a profile that the others should resemble. */
    suspend fun suggested(
        limit: Int = 10,
        similarTo: String? = null,
    ): AppResult<ImmutableList<Author>, AppError>

    /** Best match first. An empty query, also one that is only an "@", finds nobody. */
    suspend fun search(
        query: String,
        limit: Int = PeopleSearch.LIMIT,
    ): AppResult<ImmutableList<Author>, AppError>

    /**
     * Changes the own profile and answers with it as the server stored it. After this and the calls
     * below ask `SessionStore.refresh()` for the new name and picture of the own account.
     */
    suspend fun update(
        me: String,
        update: ProfileUpdate,
    ): AppResult<Profile, AppError>

    /** Replaces all links of the own profile. */
    suspend fun setLinks(
        me: String,
        links: List<ProfileLink>,
    ): AppResult<Profile, AppError>

    /** Uploads a cropped picture and makes it the avatar. */
    suspend fun setAvatar(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit = {},
    ): AppResult<Profile, AppError>

    suspend fun removeAvatar(me: String): AppResult<Profile, AppError>

    /** Uploads a cropped picture and shows it at the top of the profile. */
    suspend fun setCover(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit = {},
    ): AppResult<Profile, AppError>
}

/** Following and blocking, shown at once on every screen and taken back when the server refuses. */
interface FollowsRepository {
    val relationships: StateFlow<Relationships>

    /** A [toggle] that was taken back. The open screen says so in a toast. */
    val failures: SharedFlow<FollowFailure>

    /**
     * Follows, asks to follow a private account, or takes either back.
     * A refusal with 403 means that one of the two blocked the other. Never say which.
     * While an earlier change is on its way this answers with what is shown.
     */
    suspend fun setFollowing(
        person: Author,
        follow: Boolean,
    ): AppResult<FollowState, AppError>

    /** The same for a button that does not wait. */
    fun toggle(person: Author)

    /** Ends the follow in both directions. Unblocking does not bring it back. */
    suspend fun setBlocked(
        userId: String,
        block: Boolean,
    ): EmptyResult<AppError>

    /** Learns who is blocked, because search returns blocked people without saying so. */
    suspend fun loadBlocked()

    /** People who ask to follow the viewer. */
    fun requests(): PageSource<Author>

    /** False when they took the request back before. */
    suspend fun accept(userId: String): AppResult<Boolean, AppError>

    suspend fun decline(userId: String): EmptyResult<AppError>

    /** Takes away somebody who follows already. */
    suspend fun removeFollower(userId: String): EmptyResult<AppError>
}

data class FollowFailure(
    val userId: String,
    val error: AppError,
)
