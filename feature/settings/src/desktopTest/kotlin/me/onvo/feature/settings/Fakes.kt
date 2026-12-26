package me.onvo.feature.settings

import java.lang.reflect.Proxy
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.Device
import me.onvo.domain.account.DevicesRepository
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

/** An interface whose functions a test does not expect to be called. */
internal inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf(T::class.java),
) { _, method, _ -> error("Unexpected call of ${method.name}") } as T

internal val offline = AppResult.Failure(AppError.Network.NoConnection())
internal val done: EmptyResult<AppError> = AppResult.Success(Unit)

internal fun refused(status: Int) = AppResult.Failure(AppError.Network.ClientError(status))

/** One server for all pages of the settings. [answer] is what the next changes get. */
internal class FakeAccount(
    account: AccountDetails? = AccountDetails("u1", username = "mira", email = "mira@example.com", emailVerified = true, country = "SA"),
) : AccountRepository by unused() {
    override val account = MutableStateFlow<LoadState<AccountDetails>>(if (account == null) LoadState.Idle else LoadState.Loaded(account))
    val calls = mutableListOf<String>()
    var answer: EmptyResult<AppError> = done
    var isFree: AppResult<Boolean, AppError> = AppResult.Success(true)

    /** Holds a change back until the test lets it go. */
    var gate: CompletableDeferred<Unit>? = null

    private suspend fun change(
        call: String,
        edit: AccountDetails.() -> AccountDetails = { this },
    ): EmptyResult<AppError> {
        calls += call
        gate?.await()
        if (answer == done) account.value.value?.let { account.value = LoadState.Loaded(it.edit()) }
        return answer
    }

    override suspend fun load(force: Boolean): AppResult<AccountDetails, AppError> {
        calls += "load"
        return account.value.value?.let { AppResult.Success(it) } ?: offline
    }

    override suspend fun checkUsername(username: String): AppResult<Boolean, AppError> {
        calls += "check $username"
        return isFree
    }

    override suspend fun setUsername(username: String) = change("username $username") { copy(username = username) }

    override suspend fun setEmail(email: String) = change("email $email") { copy(email = email, emailVerified = false) }

    override suspend fun setPhone(phone: String) = change("phone $phone") { copy(phone = phone) }

    override suspend fun setGender(gender: String) = change("gender $gender") { copy(gender = gender) }

    override suspend fun setCountry(code: String) = change("country $code") { copy(country = code) }

    override suspend fun changePassword(
        current: String,
        new: String,
    ) = change("password")

    override suspend fun close(how: AccountClosing) = change("close ${how.wire}")
}

internal class FakePreferences(
    preferences: AccountPreferences? = AccountPreferences(),
) : PreferencesRepository by unused() {
    override val preferences = MutableStateFlow(PreferencesState(preferences))
    override val schedules = MutableStateFlow<LoadState<List<DailySchedule>>>(LoadState.Loaded(emptyList()))
    override val blockedAccounts = MutableStateFlow<LoadState<List<BlockedAccount>>>(LoadState.Loaded(emptyList()))
    override val blockedWords = MutableStateFlow<LoadState<List<String>>>(LoadState.Loaded(emptyList()))
    val calls = mutableListOf<String>()
    var answer: EmptyResult<AppError> = done
    var gate: CompletableDeferred<Unit>? = null
    private var ids = 0

    private suspend fun change(
        call: String,
        edit: () -> Unit,
    ): EmptyResult<AppError> {
        calls += call
        gate?.await()
        if (answer == done) edit()
        return answer
    }

    override suspend fun loadPreferences(force: Boolean) = done

    override suspend fun loadSchedules() = done

    override suspend fun loadBlockedAccounts() = done

    override suspend fun loadBlockedWords() = done

    override suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ): EmptyResult<AppError> {
        val result =
            change("set ${key.wire} $value") {
                preferences.value = preferences.value.copy(shown = preferences.value.shown?.with(key, value))
            }
        (result as? AppResult.Failure)?.let { preferences.value = preferences.value.copy(failures = persistentMapOf(key to it.error)) }
        return result
    }

    override suspend fun setCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ) = change("countries ${rule.mode.wire} ${rule.cleaned.countries.joinToString("+")}") {
        preferences.value = preferences.value.copy(shown = preferences.value.shown?.withCountries(channel, rule.cleaned))
    }

    override suspend fun setPrivate(isPrivate: Boolean) = change("private $isPrivate") {
        preferences.value =
            preferences.value.copy(shown = preferences.value.shown?.copy(isPrivate = isPrivate))
    }

    override suspend fun setLanguage(language: String) {
        calls += "language $language"
    }

    override suspend fun addSchedule(
        kind: DailySchedule.Kind,
        hours: ClockHours,
    ): AppResult<DailySchedule, AppError> {
        val schedule = DailySchedule("s${++ids}", kind, hours.start, hours.end)
        return when (
            val result =
                change("add ${hours.start.wire}-${hours.end.wire}") {
                    schedules.value =
                        LoadState.Loaded(schedules.value.value.orEmpty() + schedule)
                }
        ) {
            is AppResult.Success -> AppResult.Success(schedule)
            is AppResult.Failure -> result
        }
    }

    override suspend fun removeSchedule(id: String) = change("remove $id") {
        schedules.value =
            LoadState.Loaded(
                schedules.value.value
                    .orEmpty()
                    .filter { it.id != id },
            )
    }

    override suspend fun unblock(id: String) = change("unblock $id") {
        blockedAccounts.value =
            LoadState.Loaded(
                blockedAccounts.value.value
                    .orEmpty()
                    .filter { it.id != id },
            )
    }

    override suspend fun setBlockedWords(words: List<String>) = change("words ${words.joinToString("+")}") {
        blockedWords.value =
            LoadState.Loaded(words)
    }
}

internal class FakeAuth : AuthRepository by unused() {
    var answer: EmptyResult<AppError> = done
    var signOutAnswer: AppResult<Boolean, AppError> = AppResult.Success(true)
    val calls = mutableListOf<String>()

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> {
        calls += "mail"
        return answer
    }

    override suspend fun signOut(everywhere: Boolean): AppResult<Boolean, AppError> {
        calls += "signOut $everywhere"
        return signOutAnswer
    }
}

internal class FakeSession(
    state: SessionState = SessionState.SignedOut,
) : SessionStore by unused() {
    override val state = MutableStateFlow(state)
    var refreshes = 0

    override suspend fun refresh(): EmptyResult<AppError> {
        refreshes++
        return done
    }
}

internal class FakeDevices(
    vararg devices: Device,
) : DevicesRepository by unused() {
    override val devices = MutableStateFlow<LoadState<List<Device>>>(LoadState.Loaded(devices.toList()))
    var answer: EmptyResult<AppError> = done

    override suspend fun load() = done

    override suspend fun revoke(id: String): EmptyResult<AppError> {
        if (answer == done) {
            devices.value =
                LoadState.Loaded(
                    devices.value.value
                        .orEmpty()
                        .filter { it.id != id },
                )
        }
        return answer
    }
}

internal class FakeAgents(
    vararg agents: AgentAccess,
) : AgentsRepository by unused() {
    override val connections = MutableStateFlow<LoadState<List<AgentAccess>>>(LoadState.Loaded(agents.toList()))
}

internal class FakePlay(
    room: String? = null,
) : PlayCenter by unused() {
    override val nowPlaying = MutableStateFlow(room?.let { NowPlaying("game", "Mosslight", null, roomId = it) })
    var isClosed = false

    override fun close() {
        isClosed = true
    }
}

internal class FixedClock(
    private val at: Instant = Instant.parse("2026-12-24T12:00:00Z"),
) : Clock {
    override fun now(): Instant = at
}
