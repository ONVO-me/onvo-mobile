package me.onvo.presentation.feature.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.LoginCandidate
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserPermissions
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.repository.AuthRepository

internal class FakeAuthRepository : AuthRepository {
    override val authState: StateFlow<AuthState> = MutableStateFlow(AuthState.Anonymous)

    val loginCalls = mutableListOf<AuthStrategy>()
    val signupCalls = mutableListOf<SignupPayload>()
    var appleCalls = 0
    val requestResetCalls = mutableListOf<String>()
    val submitResetCalls = mutableListOf<Triple<String, String, String>>()

    var loginResult: AppResult<CurrentUser, AppError> = AppResult.Success(sampleCurrentUser())
    var appleResult: AppResult<CurrentUser, AppError> = AppResult.Success(sampleCurrentUser())
    var signupResult: AppResult<CurrentUser, AppError> = AppResult.Success(sampleCurrentUser())
    var requestResetResult: EmptyResult<AppError> = AppResult.Success(Unit)
    var submitResetResult: EmptyResult<AppError> = AppResult.Success(Unit)

    /** Optional gate to pause in-flight calls and assert loading states. */
    var pendingGate: CompletableDeferred<Unit>? = null

    override suspend fun isUserRegistered(identifier: String): AppResult<Boolean, AppError> = AppResult.Success(true)

    override suspend fun lookupIdentifier(identifier: String): AppResult<LoginCandidate, AppError> =
        AppResult.Success(
            LoginCandidate(
                id = "u1",
                username = identifier,
                fullname = "Test User",
                avatarUrl = null,
                email = null,
                phone = null,
            ),
        )

    override suspend fun login(strategy: AuthStrategy): AppResult<CurrentUser, AppError> {
        loginCalls += strategy
        pendingGate?.await()
        return loginResult
    }

    override suspend fun loginWithApple(): AppResult<CurrentUser, AppError> {
        appleCalls += 1
        pendingGate?.await()
        return appleResult
    }

    override suspend fun signup(payload: SignupPayload): AppResult<CurrentUser, AppError> {
        signupCalls += payload
        pendingGate?.await()
        return signupResult
    }

    override suspend fun logout(): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError> {
        requestResetCalls += identifier
        pendingGate?.await()
        return requestResetResult
    }

    override suspend fun submitResetCode(code: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun changePassword(newPassword: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun submitPasswordReset(
        identifier: String,
        code: String,
        newPassword: String,
    ): EmptyResult<AppError> {
        submitResetCalls += Triple(identifier, code, newPassword)
        pendingGate?.await()
        return submitResetResult
    }

    companion object {
        fun sampleCurrentUser(): CurrentUser =
            CurrentUser(
                user = User.EMPTY.copy(id = "u1", username = "alice", fullName = "Alice"),
                email = "alice@example.com",
                phone = null,
                permissions =
                    UserPermissions(
                        canPostStory = true,
                        canSendAnonymousReply = true,
                        canExtendMedia = false,
                        isPlusSubscriber = false,
                    ),
                settings =
                    UserSettings(
                        onlyRegisteredCanMessage = false,
                        onlyVerifiedCanMessage = false,
                        filterProfanity = true,
                        countryFilter = null,
                        hideStoryViews = false,
                        notifyOnNewQuestion = true,
                        notifyOnFollower = true,
                        notifyOnReply = true,
                        notifyOnRecommendation = true,
                        notifyOnStoryLike = true,
                        notifyOnStoryView = true,
                    ),
            )
    }
}
