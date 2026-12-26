package me.onvo.domain.repository

import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.profile.User

/**
 * RN parity (`screens/tabs/SearchScreen.jsx`): RN's only search surface hits
 * `https://api.onvo.me/v2/search?q=…` and renders nothing until the user
 * types — there is no "suggested users" endpoint or panel. The previous
 * `suggestedUsers()` method (along with its repo impl + ViewModel call) was
 * removed by task #115 in lockstep with `SearchRoot`'s panel removal.
 */
interface SearchRepository {
    suspend fun searchUsers(query: String): AppResult<ImmutableList<User>, AppError>
}
