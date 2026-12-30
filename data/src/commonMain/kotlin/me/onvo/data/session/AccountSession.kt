package me.onvo.data.session

import io.ktor.http.HttpMethod
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.live.LiveUpdatesImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

/**
 * Follows the login that `AuthRepository` and the HTTP client keep in the secure storage, and adds
 * what the server says about the account.
 */
internal class AccountSession(
    private val scope: CoroutineScope,
    private val api: Api,
    private val live: LiveUpdatesImpl,
    private val signals: SessionSignals,
    private val settings: KvStore,
    /** The ID of the account that is signed in now. */
    private val account: () -> String?,
    private val generations: StateFlow<Long> = SessionGeneration.state,
) : SessionStore,
    AccountBadges {
    private val _state = MutableStateFlow<SessionState>(SessionState.Launching)
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    override val ended: StateFlow<LoginEnding?> = signals.ended
    override val isRegionBlocked: StateFlow<Boolean> = signals.isRegionBlocked

    private val _notice = MutableStateFlow<ServerNotice?>(null)
    override val notice: StateFlow<ServerNotice?> = _notice.asStateFlow()
    private val dismissed = MutableStateFlow(persistentSetOf<String>())

    private val _guestAvatarUrl = MutableStateFlow(settings.getString(GUEST_AVATAR))
    override val guestAvatarUrl: StateFlow<String?> = _guestAvatarUrl.asStateFlow()

    private val _counts = MutableStateFlow(AccountCounts())
    override val counts: StateFlow<AccountCounts> = _counts.asStateFlow()

    /** Two sources know the numbers: the later news wins. See [CountsClock]. */
    private val clock = CountsClock()
    private val lock = Mutex()
    private val refreshLock = Mutex()
    private var inFlightRefresh: Pair<Long, CompletableDeferred<EmptyResult<AppError>>>? = null

    init {
        scope.launch { generations.collectLatest { follow() } }
        scope.launch { live.countUpdates.collect(::take) }
        scope.launch {
            // Without a connection for a while somebody has to ask.
            live.changes(AccountTopics.All).collect { if (it == AccountTopics.All && !live.isConnected.value) refresh() }
        }
    }

    // Coming and going

    /** Runs again for every login and every end of one. */
    private suspend fun follow() {
        val account = account()
        val shown = _state.value
        if ((shown as? SessionState.Member)?.id != account) {
            forget()
            // At the start it is not known yet whose answers they are, and they are of use.
            if (account == null || shown is SessionState.Member) api.forgetSaved()
        }
        if (account == null) {
            // Whoever did not ask to leave can go on looking around.
            if (ended.value != null) settings.putBoolean(GUEST, true)
            _state.value = if (settings.getBoolean(GUEST)) SessionState.Guest else SessionState.SignedOut
            return
        }
        signals.loginEnded(null)
        settings.remove(GUEST)
        if (shown is SessionState.Member) {
            if (shown.id != account) _state.value = SessionState.Launching
        }
        if (_state.value !is SessionState.Member) {
            // Its announcements were shown already.
            api.cached(statusRequest) { it.accountStatus() }?.takeIf { it.author.id == account }?.let {
                _state.value = SessionState.Member(it.author, it.permissions)
                _counts.value = it.counts
            }
        }
        if (_state.value !is SessionState.Member) {
            withTimeoutOrNull(FIRST_ANSWER) { refresh() }
            // Without a network the login is still good, and saved pages still open.
            if (account() == account) {
                _state.update { it as? SessionState.Member ?: SessionState.Member(Author(id = account, username = "")) }
            }
            if ((_state.value as? SessionState.Member)?.author?.username?.isNotEmpty() == true) return
        }
        refresh()
    }

    private suspend fun forget() = lock.withLock {
        clock.changed()
        _counts.value = AccountCounts()
        _notice.value = null
        dismissed.value = persistentSetOf()
    }

    override fun lookAround() {
        if (_state.compareAndSet(SessionState.SignedOut, SessionState.Guest)) settings.putBoolean(GUEST, true)
    }

    override fun lookAroundOnce() {
        _state.compareAndSet(SessionState.SignedOut, SessionState.Guest)
    }

    override fun acknowledgeEnding() = signals.loginEnded(null)

    // The status

    override suspend fun refresh(): EmptyResult<AppError> {
        val account = account() ?: return AppResult.success(Unit)
        val generation = generations.value
        var owner = false
        val deferred =
            refreshLock.withLock {
                val existing = inFlightRefresh
                if (existing != null && existing.first == generation && !existing.second.isCompleted) {
                    existing.second
                } else {
                    owner = true
                    CompletableDeferred<EmptyResult<AppError>>().also { inFlightRefresh = generation to it }
                }
            }
        if (!owner) return deferred.await()
        return try {
            val res = doRefresh(account, generation)
            deferred.complete(res)
            res
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            withContext(NonCancellable) {
                refreshLock.withLock {
                    if (inFlightRefresh?.second === deferred) inFlightRefresh = null
                }
            }
        }
    }

    private suspend fun doRefresh(
        account: String,
        generation: Long,
    ): EmptyResult<AppError> {
        val asked = lock.withLock { clock.asks() }
        val result = api.fresh(statusRequest) { it.accountStatus() }
        val status = (result as? AppResult.Success)?.value ?: return result.map { }
        lock.withLock {
            // The route also answers somebody else's token, or the account was changed meanwhile.
            if (generation != generations.value || account != account() || status.author.id != account) return@withLock
            _state.value = SessionState.Member(status.author, status.permissions)
            if (clock.accepts(asked)) _counts.value = status.counts
            _notice.value = status.notice?.takeIf { it.id !in dismissed.value }
            if (status.guestAvatarUrl != _guestAvatarUrl.value) {
                _guestAvatarUrl.value = status.guestAvatarUrl
                status.guestAvatarUrl?.let { settings.putString(GUEST_AVATAR, it) } ?: settings.remove(GUEST_AVATAR)
            }
        }
        return AppResult.success(Unit)
    }

    override suspend fun checkRegion(): EmptyResult<AppError> {
        val result = api.answer(ApiRequest.get("games", "limit" to 1, auth = Auth.None))
        val problem = (result as? AppResult.Failure)?.error
        // Any other answer means that the app was let in, whatever else went wrong.
        if (problem != null && (problem.isOffline || problem.status == null || problem is AppError.Network.RegionBlocked)) {
            return AppResult.failure(problem)
        }
        signals.regionBlocked(false)
        refresh()
        return AppResult.success(Unit)
    }

    override fun dismissNotice(id: String) {
        val notice = _notice.value?.takeIf { it.id == id } ?: return
        dismissed.update { it.add(id) }
        _notice.compareAndSet(notice, null)
        if (_state.value !is SessionState.Member) {
            val seen = guestSeenIds() + id
            settings.putString(GUEST_SEEN_WEBVIEWS, seen.joinToString(","))
            return
        }
        scope.launch {
            val route = if (notice is ServerNotice.WebPage) "webviews" else "dialogs"
            api.send(ApiRequest(HttpMethod.Post, "$route/$id/seen", isRepeatable = true))
        }
    }

    override suspend fun checkGuestNotice() {
        if (_state.value is SessionState.Member || _notice.value != null) return
        val done = guestSeenIds()
        val query = if (done.isEmpty()) emptyArray() else arrayOf("done" to done.joinToString(","))
        val result = api.get("webviews/next", *query, auth = Auth.None) { it.row("web_modal")?.webPage() }
        val page = (result as? AppResult.Success)?.value ?: return
        if (page.id !in dismissed.value && page.id !in done && _state.value !is SessionState.Member) {
            _notice.compareAndSet(null, page)
        }
    }

    private fun guestSeenIds(): List<String> = settings
        .getString(GUEST_SEEN_WEBVIEWS)
        ?.split(',')
        ?.filter(String::isNotBlank)
        .orEmpty()

    // The badges

    private suspend fun take(new: AccountCounts) = lock.withLock {
        clock.changed()
        if (_state.value is SessionState.Member) _counts.value = new
    }

    private fun change(edit: (AccountCounts) -> AccountCounts) {
        scope.launch {
            lock.withLock {
                val new = edit(_counts.value)
                if (new == _counts.value) return@withLock
                clock.changed()
                _counts.value = new
            }
        }
    }

    override fun notificationsSeen() = change { it.copy(unreadNotifications = 0) }

    override fun followRequestsAre(count: Int) = change { it.copy(followRequests = count.coerceAtLeast(0)) }

    override fun mayHaveChanged() {
        if (!live.isConnected.value) scope.launch { refresh() }
    }

    private companion object {
        /** Longer than this nobody looks at the logo of the app. */
        val FIRST_ANSWER = 4.seconds
        const val GUEST = "looksAround"
        const val GUEST_AVATAR = "guestAvatarUrl"
        const val GUEST_SEEN_WEBVIEWS = "guestSeenWebviews"
        val statusRequest = ApiRequest.get("auth/status", cached = true)
    }
}

/**
 * Decides between two sources of the same numbers. A status is asked for and takes its time, while
 * live counts, the taps of the person and other answers arrive in between. The later news wins.
 */
internal class CountsClock {
    private var turn = 0

    /** The turn of the numbers that are shown. */
    private var shown = 0

    /** Something newer than any running request is shown now. */
    fun changed() {
        shown = ++turn
    }

    /** Remember it when a request starts. */
    fun asks(): Int = ++turn

    /** Whether the answer to a request is newer than what is shown. */
    fun accepts(asked: Int): Boolean {
        if (asked < shown) return false
        shown = asked
        return true
    }
}
