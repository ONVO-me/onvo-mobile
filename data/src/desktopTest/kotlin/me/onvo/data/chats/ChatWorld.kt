package me.onvo.data.chats

import java.lang.reflect.Proxy
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.session.accountOf
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.people.Relationships
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore

/** Everything that a test does not arrange fails loudly. */
internal inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> error("Not arranged: ${method.name}") } as T

internal class FakeSession : SessionStore by unused<SessionStore>() {
    override val state = MutableStateFlow<SessionState>(SessionState.Launching)
    override val ended = MutableStateFlow<LoginEnding?>(null)
}

internal class FakeLive : LiveUpdates by unused<LiveUpdates>() {
    override val isConnected = MutableStateFlow(false)
    override val counts: StateFlow<AccountCounts?> = MutableStateFlow(null)
    val news = MutableSharedFlow<AccountTopics>(extraBufferCapacity = 16)

    override fun changes(of: AccountTopics): Flow<AccountTopics> = news.filter { !(it and of).isEmpty }
}

internal class FakePeople : PeopleRepository by unused<PeopleRepository>() {
    var profile: Profile? = null

    override fun peek(user: String): Profile? = null

    override suspend fun load(user: String): AppResult<Profile, AppError> =
        profile?.let { AppResult.success(it) } ?: AppResult.failure(AppError.Network.NoConnection())
}

internal class FakeFollows : FollowsRepository by unused<FollowsRepository>() {
    override val relationships = MutableStateFlow(Relationships())
}

/** One device with one server, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatWorld(
    private val test: TestScope,
) {
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    private val job = Job()
    private val start = Instant.parse("2026-12-24T12:00:00Z")
    val now: Instant get() = start + test.testScheduler.currentTime.milliseconds
    val server = ChatServer(dispatcher) { now }
    val session = FakeSession()
    val live = FakeLive()
    val people = FakePeople()
    val follows = FakeFollows()
    private val folder = Path(SystemTemporaryDirectory, "onvo-chats-${Random.nextLong()}")
    val direct = ChatID.Direct("2")
    val group = ChatID.Group("7")

    /** Starts the app, or starts it again after its process has ended. */
    var app = launch()
        private set

    class App(
        val scope: CoroutineScope,
        val chats: ChatsRepositoryImpl,
    ) {
        val groups = GroupsRepositoryImpl(chats)
        val outbox: ChatOutbox get() = chats.outbox
    }

    private fun launch(): App {
        val scope = CoroutineScope(dispatcher + Job(job))
        val chats =
            ChatsRepositoryImpl(
                api = server.http.api,
                session = session,
                token = accountOf(server.http.storage),
                live = live,
                people = people,
                follows = follows,
                folder = folder,
                io = dispatcher,
                scope = scope,
                now = { now },
            )
        return App(scope, chats)
    }

    fun restart(): App {
        app.scope.cancel()
        app = launch()
        test.runCurrent()
        return app
    }

    fun signIn(account: String = "1") {
        server.http.signIn(account)
        SessionGeneration.advance()
        session.state.value = SessionState.Member(Author(account, "user$account"))
        test.runCurrent()
    }

    fun signOut(ending: LoginEnding? = null) {
        session.ended.value = ending
        server.http.storage.clear()
        SessionGeneration.advance()
        test.runCurrent()
        session.state.value = SessionState.SignedOut
        test.runCurrent()
    }

    fun pass(time: Duration) {
        test.advanceTimeBy(time)
        test.runCurrent()
    }

    fun states(chat: ChatID = direct): List<OutboxMessage.State> = app.outbox.state.value
        .entries(chat)
        .map { it.message.state }

    fun write(
        text: String,
        chat: ChatID = direct,
    ) = OutboxMessage.to(chat, text, createdAt = now)

    fun close() = job.cancel()

    companion object {
        fun test(work: suspend ChatWorld.() -> Unit) = runTest {
            val world = ChatWorld(this)
            try {
                world.signIn()
                world.work()
            } finally {
                world.close()
            }
        }
    }
}
