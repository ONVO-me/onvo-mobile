package me.onvo.feature.auth

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.error.Refusal
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountLink
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.domain.account.PendingLogin
import me.onvo.domain.account.PendingRegistration
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.account.ResetProof
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.MemberPermissions
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.auth.system.SavedLogin
import me.onvo.feature.auth.system.SavedPasswords
import me.onvo.platform.storage.SecureStorage

class TestClock(var time: Instant = Instant.fromEpochSeconds(1_800_000_000)) : Clock {
    override fun now() = time

    operator fun plusAssign(duration: Duration) {
        time += duration
    }
}

class Drawer : SecureStorage {
    val values = mutableMapOf<String, String>()

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun getString(key: String) = values[key]

    override fun remove(key: String) {
        values.remove(key)
    }

    override fun clear() = values.clear()

    override fun contains(key: String) = key in values
}

/** Errors the way the data layer builds them. */
object Refusals {
    fun unauthorized(message: String = "", details: Map<String, Any?> = emptyMap()) =
        AppError.Auth.InvalidCredentials(refusal = Refusal(401, "unauthorized", message, details))

    fun conflict(message: String) = AppError.Network.Conflict(message, refusal = Refusal(409, "conflict", message))

    fun limited(wait: Duration? = null) =
        AppError.Network.RateLimited(wait?.inWholeSeconds, refusal = Refusal(429, "rate_limited", retryAfter = wait))

    val mailDown = AppError.Network.ServerError(503, refusal = Refusal(503, "service_unavailable"))
    val suspended = AppError.Auth.AccountLocked(refusal = Refusal(403, "suspended"))
    val offline = AppError.Network.NoConnection()
}

/** A scripted server. Every question is noted, and the next prepared answer is given. */
class FakeAuth(private val clock: Clock) : AuthRepository {
    val asked = mutableListOf<String>()
    val answers = ArrayDeque<AppResult<Any, AppError>>()

    /** While it is set, answers wait for it. */
    var gate: CompletableDeferred<Unit>? = null
    var saved: PendingRegistration? = null
    override var providers: List<SignInProvider> = listOf(SignInProvider.Google, SignInProvider.Twitter)

    fun answer(value: Any) = answers.addLast(AppResult.success(value))

    fun refuse(error: AppError) = answers.addLast(AppResult.failure(error))

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> ask(question: String): AppResult<T, AppError> {
        asked += question
        gate?.await()
        return (answers.removeFirstOrNull() ?: error("Nobody prepared an answer to: $question")) as AppResult<T, AppError>
    }

    override suspend fun exists(identifier: String): AppResult<Boolean, AppError> = ask("exists $identifier")

    override suspend fun signIn(identifier: String, password: String): EmptyResult<AppError> =
        ask("login $identifier $password")

    override suspend fun open(provider: SignInProvider): AppResult<PendingLogin, AppError> = ask("open ${provider.wire}")

    override suspend fun chooseUsername(login: PendingLogin, username: String): EmptyResult<AppError> = ask("choose $username")

    override suspend fun install(login: PendingLogin): EmptyResult<AppError> = ask("install")

    override suspend fun startRegistration(
        username: String,
        email: String,
        password: String,
        displayName: String?,
    ): AppResult<PendingRegistration, AppError> =
        ask<PendingRegistration>("register $username $email $displayName").also { if (it is AppResult.Success) saved = it.value }

    override suspend fun confirmRegistration(registration: PendingRegistration, code: String): EmptyResult<AppError> =
        ask<Unit>("confirm $code").also { if (it is AppResult.Success) saved = null }

    override suspend fun resendRegistrationCode(registration: PendingRegistration): EmptyResult<AppError> = ask("resend")

    override fun pendingRegistration() = saved

    override fun forgetRegistration() {
        saved = null
    }

    override suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError> = ask("reset $identifier")

    override suspend fun resetPassword(proof: ResetProof, newPassword: String): EmptyResult<AppError> =
        when (proof) {
            is ResetProof.Code -> ask("new password code ${proof.code} ${proof.identifier}")
            is ResetProof.Token -> ask("new password token")
        }

    override suspend fun verifyEmail(token: String): EmptyResult<AppError> = ask("verify")

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = ask("verification mail")

    override suspend fun signOut(everywhere: Boolean): AppResult<Boolean, AppError> = ask("sign out")

    override suspend fun approve(request: AuthorizeRequest): AppResult<String, AppError> = ask("approve")

    fun registration(minutes: Int = 30, email: String = "new@example.com") =
        PendingRegistration("token", email, clock.now() + minutes.minutes)
}

class FakeSession(state: SessionState = SessionState.Guest) : SessionStore {
    override val state = MutableStateFlow(state)
    override val ended = MutableStateFlow<LoginEnding?>(null)
    override val isRegionBlocked = MutableStateFlow(false)
    override val notice = MutableStateFlow<ServerNotice?>(null)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)
    var refreshes = 0
    var onRefresh: () -> Unit = {}

    override fun lookAround() {
        state.value = SessionState.Guest
    }

    override fun acknowledgeEnding() {
        ended.value = null
    }

    override fun dismissNotice(id: String) = Unit

    override suspend fun refresh(): EmptyResult<AppError> {
        refreshes += 1
        onRefresh()
        return AppResult.success(Unit)
    }

    override suspend fun checkRegion(): EmptyResult<AppError> = AppResult.success(Unit)

    companion object {
        fun member(isEmailVerified: Boolean = true, username: String = "maya") =
            SessionState.Member(
                Author(id = "7", username = username, displayName = "Maya Chen"),
                MemberPermissions(isEmailVerified = isEmailVerified),
            )
    }
}

class FakeAccount(details: AccountDetails? = null) : AccountRepository {
    override val account = MutableStateFlow<LoadState<AccountDetails>>(LoadState.Idle)
    var server = details
    var loads = 0

    override suspend fun load(force: Boolean): AppResult<AccountDetails, AppError> {
        loads += 1
        val details = server ?: return AppResult.failure(Refusals.offline)
        account.value = LoadState.Loaded(details)
        return AppResult.success(details)
    }

    private fun no(): Nothing = error("The sign-in does not change the account")

    override suspend fun checkUsername(username: String) = no()

    override suspend fun setUsername(username: String) = no()

    override suspend fun setEmail(email: String) = no()

    override suspend fun setPhone(phone: String) = no()

    override suspend fun setGender(gender: String) = no()

    override suspend fun setCountry(code: String) = no()

    override suspend fun updateProfile(changes: ProfileUpdate) = no()

    override suspend fun setLinks(links: List<AccountLink>) = no()

    override suspend fun changePassword(current: String, new: String) = no()

    override suspend fun close(how: AccountClosing) = no()
}

class FakePasswords(var login: SavedLogin? = null) : SavedPasswords {
    val offered = mutableListOf<String>()

    override suspend fun ask() = login

    override fun offer(identifier: String, password: String) {
        offered += "$identifier $password"
    }
}

class FakeLogin(override val newUsername: String? = null) : PendingLogin {
    override val provider = SignInProvider.Google
}
