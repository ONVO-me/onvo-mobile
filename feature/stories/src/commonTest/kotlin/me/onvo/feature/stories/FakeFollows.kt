package me.onvo.feature.stories

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowFailure
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.Relationships

class FakeFollows : FollowsRepository {
    override val relationships = MutableStateFlow(Relationships())
    override val failures = MutableSharedFlow<FollowFailure>()

    fun block(id: String) {
        relationships.value = relationships.value.copy(blocks = relationships.value.blocks.put(id, true))
    }

    override suspend fun setFollowing(
        person: Author,
        follow: Boolean,
    ): AppResult<FollowState, AppError> = AppResult.success(FollowState.Following)

    override fun toggle(person: Author) = Unit

    override suspend fun setBlocked(
        userId: String,
        block: Boolean,
    ): EmptyResult<AppError> {
        block(userId)
        return AppResult.success(Unit)
    }

    override suspend fun loadBlocked() = Unit

    override fun requests() = PageSource<Author> { AppResult.success(Page(emptyList(), null)) }

    override suspend fun accept(userId: String): AppResult<Boolean, AppError> = AppResult.success(true)

    override suspend fun decline(userId: String): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun removeFollower(userId: String): EmptyResult<AppError> = AppResult.success(Unit)
}
