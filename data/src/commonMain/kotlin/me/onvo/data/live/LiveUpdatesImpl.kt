package me.onvo.data.live

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.state.Backoff
import me.onvo.data.api.ApiRequest
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.live.LiveUpdates
import me.onvo.domain.session.SessionGeneration

/** One connection for the account that is signed in, while the app is in front. */
internal class LiveUpdatesImpl(
    /** Has to run one thing at a time: everything that changes here happens in it. */
    private val scope: CoroutineScope,
    transport: EventStreamTransport,
    /** Somebody is signed in. */
    private val hasLogin: () -> Boolean,
    generations: StateFlow<Long> = SessionGeneration.state,
    private val chance: () -> Double = { Random.nextDouble() },
) : LiveUpdates {
    private val stream = EventStream(transport, limit = EVENT_BYTES)
    private val connected = MutableStateFlow(false)
    private val latest = MutableStateFlow<AccountCounts?>(null)
    private val news = MutableSharedFlow<AccountCounts>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val mailboxes = MutableStateFlow(persistentListOf<Mailbox>())
    private val backoff = Backoff(chance = chance)

    private var isInFront = false
    private var connection: Job? = null
    private var polling: Job? = null

    override val isConnected: StateFlow<Boolean> = connected.asStateFlow()
    override val counts: StateFlow<AccountCounts?> = latest.asStateFlow()

    /** Every set of numbers that arrives, also one that repeats the last. */
    val countUpdates: SharedFlow<AccountCounts> = news.asSharedFlow()

    init {
        scope.launch {
            generations.drop(1).collect {
                // Nothing of the last account stays behind.
                disconnect()
                latest.value = null
                mailboxes.value.forEach(Mailbox::clear)
                if (isInFront) connectAnew()
            }
        }
    }

    override fun start() {
        scope.launch {
            isInFront = true
            if (connection == null) connectAnew()
        }
    }

    override fun stop() {
        scope.launch {
            isInFront = false
            disconnect()
        }
    }

    override fun retryNow() {
        scope.launch {
            if (connection == null || connected.value) return@launch
            connection?.cancel()
            connectAnew()
        }
    }

    override fun changes(of: AccountTopics): Flow<AccountTopics> = flow {
        val mailbox = Mailbox(of)
        mailboxes.update { it.add(mailbox) }
        try {
            emitAll(mailbox.updates(COLLECT, GAP))
        } finally {
            mailboxes.update { it.remove(mailbox) }
        }
    }

    private fun connectAnew() {
        if (!hasLogin()) return
        backoff.reset()
        poll()
        connection =
            scope.launch {
                while (true) {
                    val reader = AccountEventReader()
                    val end = stream.read(ApiRequest.get("events/stream"), UNTIL_READY) { reader.read(it)?.let(::receive) }
                    connected.value = false
                    val refusal = end as? EventStream.Ending.Refused
                    if (refusal?.status == 401) {
                        // Not a member, or the login is over. The session decides what happens next.
                        disconnect()
                        return@launch
                    }
                    // Whatever else went wrong, the next connection starts with a fresh read.
                    poll()
                    delay(backoff.next(atLeast = refusal?.retryAfter))
                }
            }
    }

    private fun disconnect() {
        connected.value = false
        polling?.cancel()
        polling = null
        val old = connection
        connection = null
        old?.cancel()
    }

    /** Returns how long the connection may be quiet from now on, when that changes. */
    private fun receive(event: AccountEvent): Duration? {
        when (event) {
            is AccountEvent.Ready -> {
                connected.value = true
                polling?.cancel()
                polling = null
                post(AccountTopics.All)
                return event.idle * 2 + 5.seconds
            }
            is AccountEvent.Changed -> {
                backoff.reset()
                post(event.topics)
            }
            is AccountEvent.Counts -> {
                latest.value = event.counts
                news.tryEmit(event.counts)
            }
            AccountEvent.Alive -> backoff.reset()
        }
        // `ready` and the first `counts` follow every connect. They prove nothing yet, and a server
        // that accepts and closes must not be asked again without a growing pause.
        return null
    }

    /** Without a connection screens still read again now and then, chats first. */
    private fun poll() {
        if (polling != null) return
        polling =
            scope.launch {
                var round = 0
                while (true) {
                    delay(polls[minOf(round, polls.lastIndex)] * (0.9 + 0.2 * chance()))
                    post(if (round < 2) AccountTopics.Chats else AccountTopics.All)
                    round += 1
                }
            }
    }

    private fun post(topics: AccountTopics) = mailboxes.value.forEach { it.post(topics) }

    private companion object {
        /** Changes come in groups. This collects them before a screen reads again. */
        val COLLECT = 100.milliseconds

        /** The shortest pause between two updates of one listener. */
        val GAP = 550.milliseconds
        val UNTIL_READY = 12.seconds
        val polls = listOf(5, 10, 15, 30).map { it.seconds }

        /** One event is a few bytes. Something larger is not from our server. */
        const val EVENT_BYTES = 2048
    }
}
