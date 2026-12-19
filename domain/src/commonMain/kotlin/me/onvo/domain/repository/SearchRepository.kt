package me.onvo.domain.repository

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.profile.User

/** People search (`GET /v3/users/search`) and Discover suggestions (`GET /v3/users/suggested`). */
interface SearchRepository {
    suspend fun searchUsers(query: String): AppResult<ImmutableList<User>, AppError>

    suspend fun suggestedUsers(limit: Int = 12): AppResult<ImmutableList<User>, AppError> =
        AppResult.success(persistentListOf())
}
