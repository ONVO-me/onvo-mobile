package me.onvo.testkit.people

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowFailure
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.ProfileLink
import me.onvo.domain.people.ProfileUpdate
import me.onvo.domain.people.Relationships

/** People without a server. Replace the functions to answer something else, or to wait. */
class FakePeople(
    var known: List<Profile> = emptyList(),
) : PeopleRepository {
    private val loaded = MutableStateFlow<Map<String, Profile>>(emptyMap())
    val searches = mutableListOf<String>()

    var onLoad: suspend (String) -> AppResult<Profile, AppError> = { user ->
        find(user)?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Network.ClientError(404))
    }
    var onSearch: suspend (String) -> AppResult<List<Author>, AppError> = { query ->
        AppResult.success(known.map { it.author }.filter { query in it.username || query in it.name.lowercase() })
    }
    var onSuggested: suspend (similarTo: String?) -> AppResult<List<Author>, AppError> = { AppResult.success(known.map { it.author }) }
    var followers: (String) -> PageSource<Author> = { PageSource.fixed(known.map { it.author }) }
    var following: (String) -> PageSource<Author> = { PageSource.fixed(known.map { it.author }) }

    private fun find(user: String) = known.firstOrNull { it.id == user || it.username == user }

    override fun peek(user: String): Profile? = loaded.value[user]

    override fun observe(user: String): Flow<Profile?> = loaded.map { it[user] }

    override suspend fun load(user: String): AppResult<Profile, AppError> {
        val answer = onLoad(user)
        if (answer is AppResult.Success) loaded.update { it + (answer.value.id to answer.value) + (answer.value.username to answer.value) }
        return answer
    }

    override fun followers(userId: String): PageSource<Author> = followers.invoke(userId)

    override fun following(userId: String): PageSource<Author> = following.invoke(userId)

    override suspend fun suggested(
        limit: Int,
        similarTo: String?,
    ): AppResult<ImmutableList<Author>, AppError> = onSuggested(similarTo).immutable()

    override suspend fun search(
        query: String,
        limit: Int,
    ): AppResult<ImmutableList<Author>, AppError> {
        searches += query
        return onSearch(query).immutable()
    }

    override suspend fun update(
        me: String,
        update: ProfileUpdate,
    ) = load(me)

    override suspend fun setLinks(
        me: String,
        links: List<ProfileLink>,
    ) = load(me)

    override suspend fun setAvatar(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ) = load(me)

    override suspend fun removeAvatar(me: String) = load(me)

    override suspend fun setCover(
        me: String,
        picture: ByteArray,
        onProgress: (Float) -> Unit,
    ) = load(me)

    private fun <T> AppResult<List<T>, AppError>.immutable(): AppResult<ImmutableList<T>, AppError> = when (this) {
        is AppResult.Success -> AppResult.success(value.toImmutableList())
        is AppResult.Failure -> this
    }
}

/** Follows and blocks that show at once and are taken back when [refuses] is set. */
class FakeFollows : FollowsRepository {
    override val relationships = MutableStateFlow(Relationships())
    override val failures = MutableSharedFlow<FollowFailure>(extraBufferCapacity = 8)

    /** Every change that was sent, such as `follow 2` or `unblock 3`. */
    val sent = mutableListOf<String>()
    var refuses: AppError? = null

    /** Runs before the answer, to look at what shows meanwhile. */
    var onWay: suspend () -> Unit = {}

    override suspend fun setFollowing(
        person: Author,
        follow: Boolean,
    ): AppResult<FollowState, AppError> {
        val next =
            if (!follow) {
                FollowState.None
            } else if (person.isPrivate == true) {
                FollowState.Requested
            } else {
                FollowState.Following
            }
        return change("${if (follow) "follow" else "unfollow"} ${person.id}", next) {
            it.copy(follows = it.follows.put(person.id, next))
        }
    }

    override fun toggle(person: Author) = Unit

    override suspend fun setBlocked(
        userId: String,
        block: Boolean,
    ): EmptyResult<AppError> = change("${if (block) "block" else "unblock"} $userId", Unit) {
        it.copy(
            blocks = it.blocks.put(userId, block),
            follows = if (block) it.follows.put(userId, FollowState.None) else it.follows,
        )
    }

    override suspend fun loadBlocked() = Unit

    override fun requests(): PageSource<Author> = PageSource.fixed(emptyList())

    override suspend fun accept(userId: String): AppResult<Boolean, AppError> = change("accept $userId", true) { it }

    override suspend fun decline(userId: String): EmptyResult<AppError> = change("decline $userId", Unit) { it }

    override suspend fun removeFollower(userId: String): EmptyResult<AppError> =
        change("remove $userId", Unit) { it.copy(removedFollowers = it.removedFollowers.add(userId)) }

    private suspend fun <T> change(
        what: String,
        answer: T,
        show: (Relationships) -> Relationships,
    ): AppResult<T, AppError> {
        val before = relationships.value
        relationships.update(show)
        sent += what
        onWay()
        val error = refuses ?: return AppResult.success(answer)
        relationships.value = before
        return AppResult.failure(error)
    }
}
