package me.onvo.feature.notifications.list

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrNull
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.State
import me.onvo.domain.notifications.NotificationChange
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.notifications.NotificationsRepository
import me.onvo.domain.notifications.SystemAlerts
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.feature.notifications.AlertMessage
import me.onvo.feature.notifications.LateChanges
import me.onvo.feature.notifications.requests.FollowRequests
import me.onvo.feature.notifications.requests.message
import me.onvo.mvi.MviViewModel

/** What the screen needs to know about the rest of the account. */
internal class NoticeSurroundings(
    val session: SessionStore,
    val live: LiveUpdates,
    val badges: AccountBadges,
    val alerts: SystemAlerts,
    val preferences: PreferencesRepository,
    val people: PeopleRepository,
)

internal class NotificationsViewModel(
    private val notices: NotificationsRepository,
    private val around: NoticeSurroundings,
    private val late: LateChanges,
    private val prompts: PushPrompts,
    private val requestsOf: (CoroutineScope) -> FollowRequests,
    private val clock: Clock = Clock.System,
    private val time: TimeSource = TimeSource.Monotonic,
    /** The time zone of the device when null. */
    private val zone: String? = null,
) : MviViewModel<NotificationsState, NotificationsIntent, NotificationsEffect>(NotificationsState()) {
    private var lists: NoticeLists? = null
    private var requests: FollowRequests? = null
    private var member: CoroutineScope? = null
    private var isVisible = false
    private var isAtTop = true
    private var lastChange: TimeMark? = null

    init {
        viewModelScope.launch {
            around.session.state
                .map { state -> if (state == SessionState.Launching) null else state.member?.id.orEmpty() }
                .distinctUntilChanged()
                .collectLatest { id ->
                    when {
                        id == null -> update { NotificationsState() }
                        id.isEmpty() -> update { NotificationsState(viewer = Viewer.Guest) }
                        else -> coroutineScope { attend() }
                    }
                }
        }
    }

    /** Everything belongs to one login and ends with it. */
    private suspend fun CoroutineScope.attend() {
        val lists = NoticeLists(notices, this)
        val requests = requestsOf(this)
        this@NotificationsViewModel.lists = lists
        this@NotificationsViewModel.requests = requests
        member = this
        update { NotificationsState(viewer = Viewer.Member, push = prompts.current()) }
        launch { requests.state.collect { update { copy(requests = it) } } }
        launch { late.hidden.collect { showRows() } }
        launch {
            around.preferences.preferences.collect { known ->
                val shown = known.shown?.notifications
                val off = NotificationPreference.entries.filterTo(mutableSetOf()) { shown?.get(it) == false }
                update { copy(switches = NoticeSwitches(off, isLoaded = shown != null)) }
                showRows()
            }
        }
        launch { around.preferences.loadPreferences() }
        launch { notices.changes.collect(lists::apply) }
        requests.start()
        open(NotificationFilter.All)
        launch { around.live.changes(AccountTopics.Notifications).collect { changed() } }
        try {
            awaitCancellation()
        } finally {
            this@NotificationsViewModel.lists = null
            this@NotificationsViewModel.requests = null
            member = null
        }
    }

    override fun onIntent(intent: NotificationsIntent) {
        when (intent) {
            is NotificationsIntent.Visible -> appear(intent.isVisible)
            is NotificationsIntent.Choose -> choose(intent.filter)
            is NotificationsIntent.AtTop -> isAtTop = intent.isAtTop
            NotificationsIntent.Refresh -> refresh()
            NotificationsIntent.ShowUpdates -> refreshQuietly()
            NotificationsIntent.Retry -> list()?.load()
            is NotificationsIntent.Seen -> seen(intent.notice)
            NotificationsIntent.LoadMore -> list()?.loadMore()
            is NotificationsIntent.Open -> open(intent.notice)
            is NotificationsIntent.MarkRead -> markRead(intent.notice)
            NotificationsIntent.MarkAllRead -> changing { it.markAllRead() }
            is NotificationsIntent.Remove -> remove(intent.notice)
            is NotificationsIntent.UndoRemove -> if (!late.undo(key(intent.notice))) say(AlertMessage.TooLate)
            is NotificationsIntent.MuteSource -> mute(intent.notice)
            is NotificationsIntent.Set -> set(intent.key, intent.isOn, message = null)
            is NotificationsIntent.TurnOff -> set(intent.key, false, AlertMessage.KindOff)
            is NotificationsIntent.Approve ->
                member?.launch { requests?.approve(intent.person)?.message(intent.person)?.let(::say) }
            is NotificationsIntent.Decline -> {
                requests?.decline(intent.person) { say(AlertMessage.Failed) }
                say(AlertMessage.Declined(intent.person))
            }
            is NotificationsIntent.UndoDecline -> if (requests?.undo(intent.person) == false) say(AlertMessage.TooLate)
            NotificationsIntent.AllowPush ->
                viewModelScope.launch {
                    prompts.allow()
                    update { copy(push = prompts.current()) }
                }
            NotificationsIntent.HidePush -> {
                prompts.hide()
                update { copy(push = PushPrompt.None) }
            }
        }
    }

    private fun list(filter: NotificationFilter = state.value.filter) = lists?.get(filter)

    private fun say(message: AlertMessage) = send(NotificationsEffect.Say(message))

    // Reading

    private fun appear(isVisible: Boolean) {
        this.isVisible = isVisible
        if (!isVisible || state.value.viewer != Viewer.Member) return
        // Somebody may come back from the settings of the system, or on the next day.
        update { copy(push = prompts.current()) }
        showRows()
        markSeen()
    }

    private fun markSeen() {
        around.badges.notificationsSeen()
        around.alerts.activitySeen()
    }

    private fun open(filter: NotificationFilter) {
        val list = list(filter) ?: return
        member?.launch { list.state.collect { showRows(filter) } }
        list.load()
        if (isVisible) markSeen()
    }

    private fun choose(filter: NotificationFilter) {
        if (filter == state.value.filter || lists == null) return
        val isNew = filter !in state.value.pages
        update {
            copy(
                filter = filter,
                hasUpdates = false,
                pages = if (isNew) pages.toPersistentMap().put(filter, NoticePage()) else pages,
            )
        }
        if (isNew) open(filter) else list()?.load()
    }

    private fun refresh() {
        val list = list() ?: return
        member?.launch {
            update { copy(isRefreshing = true, hasUpdates = false) }
            requests?.refresh()
            list.refresh().join()
            update { copy(isRefreshing = false) }
        }
    }

    private fun refreshQuietly() {
        update { copy(hasUpdates = false) }
        list()?.refresh()
        if (isVisible) markSeen()
    }

    /** The account changed on the server. */
    private fun changed() {
        val unseen =
            around.live.counts.value
                ?.unreadNotifications ?: 0
        // The server also reports what this screen has just done itself.
        if (unseen == 0 && lastChange?.let { it.elapsedNow() < OWN } == true) return
        val list = list() ?: return
        if (list.state.value.phase != PagedPhase.Loaded) return
        if (isAtTop && list.items.size <= PAGE) {
            refreshQuietly()
        } else if (unseen > 0) {
            update { copy(hasUpdates = true) }
            if (isVisible) markSeen()
        }
    }

    private fun showRows() = state.value.pages.keys
        .forEach(::showRows)

    private fun showRows(filter: NotificationFilter) {
        val list = list(filter) ?: return
        val page = list.state.value
        val hidden = late.hidden.value
        val switches = state.value.switches
        val rows = page.items.filter { switches.shows(it) && key(it) !in hidden }
        // Hidden kinds can fill a whole page. Another one is worth two tries.
        val looksFurther =
            rows.isEmpty() && page.items.isNotEmpty() && page.items.size < PAGE * 3 && page.hasMore && page.moreError == null
        val shown = NoticePage(NoticeSection.of(rows, clock.now(), zone), page, looksFurther)
        update { copy(pages = pages.toPersistentMap().put(filter, shown)) }
        if (looksFurther && !page.isLoadingMore) list.loadMore()
        if (rows.any { it.kind == AppNotification.Kind.Follow }) learnFollows(rows)
    }

    private fun seen(notice: AppNotification) {
        val list = list() ?: return
        // The last rows of a page can be hidden, and nothing would ask for more after them.
        val isLast =
            state.value.page.sections
                .lastOrNull()
                ?.rows
                ?.lastOrNull()
                ?.id == notice.id
        list.loadMore(after = if (isLast) list.items.lastOrNull() ?: notice else notice)
    }

    private val asked = mutableSetOf<String>()

    /**
     * A row does not say whether the viewer follows back. The list of followers does, with the
     * newest first, so one call answers it for the rows on screen.
     */
    private fun learnFollows(rows: List<AppNotification>) {
        val people = rows.filter { it.kind == AppNotification.Kind.Follow }.mapNotNull { it.onlyPerson?.id }
        if (people.all { it in asked }) return
        asked += people
        val me = around.session.me?.id ?: return
        member?.launch {
            val followers =
                around.people
                    .followers(me)
                    .load(null)
                    .getOrNull()
                    ?.items
                    .orEmpty()
            update { copy(follows = (follows + followers.associate { it.id to it.follow }).toImmutableMap()) }
        }
    }

    // Changes

    private fun open(notice: AppNotification) {
        markRead(notice)
        notice.target(around.session.me?.username)?.let { send(NotificationsEffect.Go(it)) }
    }

    private fun markRead(notice: AppNotification) {
        if (notice.state != State.Read) changing { it.markRead(notice.id) }
    }

    private fun changing(change: suspend (NoticeLists) -> EmptyResult<AppError>) {
        val lists = lists ?: return
        lastChange = time.markNow()
        member?.launch { if (change(lists) is AppResult.Failure) say(AlertMessage.Failed) }
    }

    private fun remove(notice: AppNotification) {
        val lists = lists ?: return
        lastChange = time.markNow()
        late.make(key(notice)) {
            if (notices.remove(notice.id) is AppResult.Failure) {
                say(AlertMessage.Failed)
            } else {
                lists.apply(NotificationChange.Removed(notice.id))
            }
        }
        say(AlertMessage.Removed(notice))
    }

    private fun mute(notice: AppNotification) {
        val post = notice.mutablePost ?: return
        member?.launch {
            val isDone = notices.setMuted(post, true) is AppResult.Success
            say(if (isDone) AlertMessage.SourceMuted else AlertMessage.Failed)
        }
    }

    private fun set(
        key: NotificationPreference,
        isOn: Boolean,
        message: AlertMessage?,
    ) {
        member?.launch {
            val isDone = around.preferences.set(key, isOn) is AppResult.Success
            if (!isDone) say(AlertMessage.Failed) else message?.let(::say)
        }
    }

    private fun key(notice: AppNotification) = "notice:${notice.id}"

    private companion object {
        const val PAGE = 30
        val OWN = 5.seconds
    }
}
