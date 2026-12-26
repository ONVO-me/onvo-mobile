package me.onvo.data.people

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrNull
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.PostNews
import me.onvo.data.posts.repeatable
import me.onvo.data.session.untilAccountChanges
import me.onvo.data.session.withNumber
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowFailure
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.Relationships
import me.onvo.domain.posts.PostChange
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache

class FollowsRepositoryImpl(
    private val api: Api,
    private val appScope: AppCoroutineScope,
    private val news: PostNews,
) : FollowsRepository,
    SessionScopedCache {
    /** Counts changes, to tell older answers of the server from newer ones. */
    private data class Clock(
        val time: Int = 0,
        val changedAt: PersistentMap<String, Int> = persistentMapOf(),
    )

    private val shown = MutableStateFlow(Relationships())
    private val clock = MutableStateFlow(Clock())
    private val knowsBlocked = MutableStateFlow(false)
    private val refused = MutableSharedFlow<FollowFailure>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val relationships: StateFlow<Relationships> = shown.asStateFlow()
    override val failures: SharedFlow<FollowFailure> = refused.asSharedFlow()

    override suspend fun setFollowing(
        person: Author,
        follow: Boolean,
    ): AppResult<FollowState, AppError> {
        val before = shown.value.follows[person.id]
        val next =
            when {
                !follow -> FollowState.None
                person.isPrivate == true -> FollowState.Requested
                else -> FollowState.Following
            }
        return change(
            person.id,
            show = { it.copy(follows = it.follows.put(person.id, next)) },
            undo = { it.copy(follows = it.follows.with(person.id, before)) },
            settle = { all, state -> all.copy(follows = all.follows.put(person.id, state)) },
        ) {
            api.load(repeatable("follows", jsonBody("target" to person.id), isOn = follow)) {
                FollowState.of(following = it.flag("following", or = false), requested = it.flag("requested", or = false))
            }
        } ?: AppResult.success(shown.value.follow(person))
    }

    override fun toggle(person: Author) {
        appScope.scope.launch {
            val follow = shown.value.follow(person) == FollowState.None
            val answer = untilAccountChanges { setFollowing(person, follow) }
            if (answer is AppResult.Failure) refused.tryEmit(FollowFailure(person.id, answer.error))
        }
    }

    override suspend fun setBlocked(
        userId: String,
        block: Boolean,
    ): EmptyResult<AppError> = withNumber(userId) { number ->
        val (follow, blocked) = shown.value.let { it.follows[userId] to it.blocks[userId] }
        val answer =
            change(
                userId,
                show = {
                    it.copy(
                        blocks = it.blocks.put(userId, block),
                        follows = if (block) it.follows.put(userId, FollowState.None) else it.follows,
                    )
                },
                undo = { it.copy(blocks = it.blocks.with(userId, blocked), follows = it.follows.with(userId, follow)) },
            ) {
                api.send(repeatable("mutes", jsonBody("target_user_id" to number, "action" to if (block) "mute" else "unmute")))
            }
        if (answer is AppResult.Success && block) news.tell(PostChange.RemovedAuthor(userId))
        answer ?: AppResult.success(Unit)
    }

    override suspend fun loadBlocked() {
        if (knowsBlocked.value) return
        val moment = moment
        val login = SessionGeneration.current
        val users = api.list("settings/blocked") { it.id("target_user_id") }.getOrNull() ?: return
        if (login != SessionGeneration.current) return
        knowsBlocked.value = true
        val fresh = users.filter { isUntouched(it, moment) }
        shown.update { all -> all.copy(blocks = all.blocks.putAll(fresh.associateWith { true })) }
    }

    override fun requests(): PageSource<Author> =
        api.page({ ApiRequest.get("follow-requests", "cursor" to it, "limit" to 30) }) { it.author() }

    override suspend fun accept(userId: String): AppResult<Boolean, AppError> {
        val answer = review("follow-requests/approve", userId)
        val isTakenBack = (answer as? AppResult.Failure)?.error?.isNotFound == true
        return if (isTakenBack) AppResult.success(false) else answer.map { true }
    }

    override suspend fun decline(userId: String): EmptyResult<AppError> {
        val answer = review("follow-requests/decline", userId)
        val isGone = (answer as? AppResult.Failure)?.error?.isNotFound == true
        return if (isGone) AppResult.success(Unit) else answer
    }

    override suspend fun removeFollower(userId: String): EmptyResult<AppError> = change(
        userId,
        show = { it.copy(removedFollowers = it.removedFollowers.add(userId)) },
        undo = { it.copy(removedFollowers = it.removedFollowers.remove(userId)) },
    ) { review("followers/remove", userId) } ?: AppResult.success(Unit)

    /** These take a number only. The server refuses usernames. */
    private suspend fun review(
        path: String,
        userId: String,
    ): EmptyResult<AppError> = withNumber(userId) { api.post(path, jsonBody("target" to it)) }

    // What the server says

    /** Ask before a request, for [learn]. */
    internal val moment: Int get() = clock.value.time

    /** A profile that was just loaded knows better than what was tapped here before it was asked for. */
    internal fun learn(
        profile: Profile,
        since: Int,
    ) = shown.update { all ->
        if (all.isBusy(profile.id) || !isUntouched(profile.id, since)) return@update all
        all.copy(
            follows = all.follows.put(profile.id, profile.follow),
            blocks = all.blocks.put(profile.id, profile.isBlocked),
        )
    }

    private fun isUntouched(
        userId: String,
        since: Int,
    ): Boolean = (clock.value.changedAt[userId] ?: 0) <= since

    private fun touch(userId: String) = clock.update { Clock(it.time + 1, it.changedAt.put(userId, it.time + 1)) }

    /**
     * Shows a change at once, and takes it back when the server refuses. It goes on when the screen
     * that asked is left, so what is shown always follows the answer.
     *
     * Null when an earlier one for the same account is still on its way, or the account changed.
     */
    private suspend fun <T> change(
        userId: String,
        show: (Relationships) -> Relationships,
        undo: (Relationships) -> Relationships,
        settle: (Relationships, T) -> Relationships = { all, _ -> all },
        send: suspend () -> AppResult<T, AppError>,
    ): AppResult<T, AppError>? {
        var isFirst = false
        shown.update { all ->
            isFirst = !all.isBusy(userId)
            if (isFirst) show(all).let { it.copy(busy = it.busy.add(userId)) } else all
        }
        if (!isFirst) return null
        touch(userId)
        return appScope.scope
            .async {
                val answer = untilAccountChanges(send) ?: return@async null
                shown.update { all ->
                    val next =
                        when (answer) {
                            is AppResult.Success -> settle(all, answer.value)
                            is AppResult.Failure -> undo(all)
                        }
                    next.copy(busy = next.busy.remove(userId))
                }
                touch(userId)
                answer
            }.await()
    }

    private fun <V : Any> PersistentMap<String, V>.with(
        key: String,
        value: V?,
    ): PersistentMap<String, V> = if (value == null) remove(key) else put(key, value)

    override fun clearSession() {
        shown.value = Relationships()
        clock.value = Clock()
        knowsBlocked.value = false
    }
}
