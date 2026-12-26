package me.onvo.feature.notifications

import java.lang.reflect.Proxy
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.DevicesRepository
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.OutboxEntry
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.chats.OutboxState
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.NotificationChange
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.notifications.NotificationsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.notifications.push.AlertPlan
import me.onvo.feature.notifications.push.AlertShade
import me.onvo.feature.notifications.push.PushHolder
import me.onvo.platform.push.PushTokenProvider

/** Stands in for the parts of an interface that a test does not touch. */
internal inline fun <reified T : Any> unused(): T = Proxy.newProxyInstance(
    T::class.java.classLoader,
    arrayOf(T::class.java),
) { _, method, _ -> error("${method.name} is not expected here") } as T

internal val offline: AppResult.Failure<AppError> = AppResult.Failure(AppError.Network.NoConnection())
internal val done: AppResult.Success<Unit> = AppResult.Success(Unit)

internal val viewer = Author(id = "1", username = "isla", displayName = "Isla")
internal val maya = Author(id = "7", username = "maya", displayName = "Maya Lin")
internal val leo = Author(id = "8", username = "leo", displayName = "Leo")

internal val start: Instant = Instant.parse("2026-12-24T18:00:00Z")

internal fun notice(
    id: String,
    kind: AppNotification.Kind = AppNotification.Kind.Like,
    state: AppNotification.State = AppNotification.State.Unread,
    actors: List<Author> = listOf(maya),
    count: Int = actors.size,
    destination: AppNotification.Destination? = AppNotification.Destination.Post("20"),
    at: Instant = start,
) = AppNotification(
    id = id,
    kind = kind,
    state = state,
    actors = actors.toImmutableList(),
    actorCount = count,
    destination = destination,
    targetId = "20",
    preview = "Night train to Porto",
    createdAt = at,
)

internal class FakeSession(
    state: SessionState = SessionState.Member(viewer),
) : SessionStore by unused() {
    override val state = MutableStateFlow(state)
    override val guestAvatarUrl = MutableStateFlow<String?>(null)
}

internal class FakeLive : LiveUpdates by unused() {
    val news = MutableSharedFlow<AccountTopics>(extraBufferCapacity = 8)
    override val isConnected = MutableStateFlow(true)
    override val counts = MutableStateFlow<AccountCounts?>(null)

    override fun changes(of: AccountTopics): Flow<AccountTopics> = news.filter { !(it and of).isEmpty }
}

internal class FakeBadges(
    followRequests: Int = 0,
) : AccountBadges {
    override val counts = MutableStateFlow(AccountCounts(followRequests = followRequests))
    var seen = 0
    var changes = 0

    override fun notificationsSeen() {
        seen++
    }

    override fun followRequestsAre(count: Int) {
        counts.value = counts.value.copy(followRequests = count)
    }

    override fun mayHaveChanged() {
        changes++
    }
}

/** Answers with [rows], [size] of them at a time. A cursor is the number of rows before it. */
internal class FakeNotices(
    var rows: List<AppNotification> = emptyList(),
    private val size: Int = 30,
) : NotificationsRepository by unused() {
    var failure: AppResult.Failure<AppError>? = null
    var loads = 0
    val calls = mutableListOf<String>()
    override val changes = MutableSharedFlow<NotificationChange>(extraBufferCapacity = 8)

    override fun pages(filter: NotificationFilter) = PageSource { cursor ->
        loads++
        val start = cursor?.toInt() ?: 0
        failure ?: AppResult.Success(Page(rows.drop(start).take(size), (start + size).takeIf { it < rows.size }?.toString()))
    }

    override suspend fun read(id: String) = call("read $id")

    override suspend fun readAll() = call("read all")

    override suspend fun remove(id: String) = call("remove $id")

    override suspend fun setMuted(
        targetId: String,
        muted: Boolean,
    ) = call("mute $targetId $muted")

    private fun call(name: String): EmptyResult<AppError> {
        calls += name
        return failure ?: done
    }
}

internal class FakePreferences(
    vararg off: NotificationPreference,
) : PreferencesRepository by unused() {
    var failure: AppResult.Failure<AppError>? = null
    override val preferences = MutableStateFlow(shownWithout(off.toSet()))

    override suspend fun loadPreferences(force: Boolean): EmptyResult<AppError> = done

    override suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ): EmptyResult<AppError> {
        failure?.let { return it }
        val shown = checkNotNull(preferences.value.shown)
        preferences.value =
            preferences.value.copy(shown = shown.copy(notifications = shown.notifications.with(key as NotificationPreference, value)))
        return done
    }

    private fun shownWithout(off: Set<NotificationPreference>): PreferencesState {
        val none = AccountPreferences()
        val switches = off.fold(none.notifications) { all, key -> all.with(key, false) }
        return PreferencesState(shown = none.copy(notifications = switches))
    }
}

internal class FakeFollows(
    var asking: List<Author> = emptyList(),
) : FollowsRepository by unused() {
    var accept: AppResult<Boolean, AppError> = AppResult.Success(true)
    var decline: EmptyResult<AppError> = done
    val calls = mutableListOf<String>()

    override fun requests() = PageSource<Author> { AppResult.Success(Page(asking)) }

    override suspend fun accept(userId: String): AppResult<Boolean, AppError> {
        calls += "accept $userId"
        return accept
    }

    override suspend fun decline(userId: String): EmptyResult<AppError> {
        calls += "decline $userId"
        return decline
    }
}

internal class FakePeople(
    private val followers: List<Author> = emptyList(),
    private val found: List<Author> = emptyList(),
) : PeopleRepository by unused() {
    var searches = 0

    override fun peek(user: String): Profile? = null

    override fun followers(userId: String) = PageSource<Author> { AppResult.Success(Page(followers)) }

    override suspend fun search(
        query: String,
        limit: Int,
    ) = AppResult.Success(found.toImmutableList()).also { searches++ }
}

internal class FakeOutbox(
    private val ending: OutboxMessage.State? = null,
) : ChatOutbox by unused() {
    override val state = MutableStateFlow(OutboxState())
    val sent = mutableListOf<OutboxMessage>()

    override suspend fun ready() = Unit

    override fun enqueue(
        message: OutboxMessage,
        after: Instant?,
    ) {
        sent += message
        if (ending != null) state.value = OutboxState(entries = listOf(OutboxEntry(message.copy(state = ending))))
    }
}

internal class FakeChats(
    scope: CoroutineScope,
    var directRows: List<DirectChat> = emptyList(),
    var groupRows: List<GroupChat> = emptyList(),
    override val outbox: FakeOutbox = FakeOutbox(),
) : ChatsRepository by unused() {
    val read = mutableListOf<ChatID>()
    var isOffline = false
    override val direct = PagedList(scope, PageSource<DirectChat> { answer(directRows) }) { it.id }
    override val groups = PagedList(scope, PageSource<GroupChat> { answer(groupRows) }) { it.id }

    private fun <T> answer(rows: List<T>): AppResult<Page<T>, AppError> = if (isOffline) offline else AppResult.Success(Page(rows))

    override suspend fun markRead(chat: ChatID): EmptyResult<AppError> {
        read += chat
        return done
    }
}

internal class FakeDevices : DevicesRepository by unused() {
    val tokens = mutableListOf<String?>()
    var failures = 0

    override suspend fun register(pushToken: String?): EmptyResult<AppError> {
        tokens += pushToken
        return if (failures-- > 0) offline else done
    }
}

internal class FakeTokens(
    override val isConfigured: Boolean = true,
) : PushTokenProvider {
    val token = MutableStateFlow<String?>("token-1")
    var forgotten = 0
    var isOffline = false

    override suspend fun currentToken() = token.value

    override fun tokenStream() = token

    override suspend fun forget(): Boolean {
        if (isOffline) return false
        forgotten++
        return true
    }
}

internal class FakeHolder(
    override var account: String? = null,
) : PushHolder

internal class FakeShade : AlertShade {
    val plans = linkedMapOf<String, AlertPlan>()
    val answers = mutableListOf<Pair<String?, Boolean>>()
    var prepared = 0
    var cleared = 0

    override fun prepare() {
        prepared++
    }

    override suspend fun show(plan: AlertPlan) {
        plans[plan.tag] = plan
    }

    override fun answered(
        tag: String,
        text: String?,
        isSent: Boolean,
    ) {
        answers += text to isSent
    }

    override fun shown() = plans.mapValues { it.value.talk?.messageId }

    override fun cancel(tags: Collection<String>) {
        plans -= tags.toSet()
    }

    override fun clear() {
        plans.clear()
        cleared++
    }
}
