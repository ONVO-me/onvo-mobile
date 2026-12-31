package me.onvo.domain.account

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState

/**
 * The own account: its name, its addresses, its password and its public profile.
 *
 * Changes wait for the server and show when it took them. They never overtake each other.
 */
interface AccountRepository {
    val account: StateFlow<LoadState<AccountDetails>>

    /** Reads the account together with the preferences. Without [force] a fresh copy is enough. */
    suspend fun load(force: Boolean = false): AppResult<AccountDetails, AppError>

    /** Only the personal details editor reads a birth date. Always online and never cached. */
    suspend fun loadPersonalDetails(): AppResult<AccountDetails, AppError>

    /** Whether the name is free. The own name counts as free. */
    suspend fun checkUsername(username: String): AppResult<Boolean, AppError>

    /** [AppError.Auth.UsernameAlreadyTaken] when somebody else has it. */
    suspend fun setUsername(username: String): EmptyResult<AppError>

    /** The new address counts at once and stays unconfirmed until the link in the mail is opened. */
    suspend fun setEmail(email: String): EmptyResult<AppError>

    suspend fun setPhone(phone: String): EmptyResult<AppError>

    /** An empty text takes it back. */
    suspend fun setGender(gender: String): EmptyResult<AppError>

    suspend fun setCountry(code: String): EmptyResult<AppError>

    suspend fun updateProfile(changes: ProfileUpdate): EmptyResult<AppError>

    /** Saves the public page look (`POST /v3/settings/profile` with `profile_skin`). */
    suspend fun setSkin(skin: String): EmptyResult<AppError> = updateProfile(ProfileUpdate(skin = skin))

    /** Replaces all links. */
    suspend fun setLinks(links: List<AccountLink>): EmptyResult<AppError>

    /**
     * Ends all other sessions. [AppError.Auth.InvalidCredentials] when [current] is wrong or the
     * account has no password yet.
     */
    suspend fun changePassword(
        current: String,
        new: String,
    ): EmptyResult<AppError>

    /** Ends every login of the account, this one included. */
    suspend fun close(how: AccountClosing): EmptyResult<AppError>
}

enum class AccountClosing(
    val wire: String,
) {
    /** Hides the profile. Signing in again brings it back. */
    Deactivate("deactivate"),
    Delete("delete"),
}
