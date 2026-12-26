package me.onvo.data.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import me.onvo.domain.live.AccountTopics

@OptIn(ExperimentalCoroutinesApi::class)
class LiveUpdatesTest {
    private val ready = "event:ready\ndata:30\nid:0\n\n"

    private inner class Setup(
        private val test: TestScope,
        val transport: ScriptedTransport,
    ) {
        var hasLogin = true
        val generations = MutableStateFlow(0L)
        val live = LiveUpdatesImpl(test.backgroundScope, transport, { hasLogin }, generations, chance = { 0.5 })

        fun start(isReady: Boolean = true) {
            live.start()
            test.runCurrent()
            if (isReady) send(ready)
        }

        fun send(text: String) {
            transport.send(text)
            test.runCurrent()
        }

        fun hear(topics: AccountTopics): List<AccountTopics> {
            val heard = mutableListOf<AccountTopics>()
            test.backgroundScope.launch { live.changes(topics).collect(heard::add) }
            test.runCurrent()
            return heard
        }
    }

    private fun check(
        transport: ScriptedTransport = ScriptedTransport(),
        test: suspend TestScope.(Setup) -> Unit,
    ) = runTest { test(Setup(this, transport)) }

    @Test
    fun aConnectionAndItsTopics() = check { setup ->
        val chats = setup.hear(AccountTopics.Chats)
        val inbox = setup.hear(AccountTopics.Questions)
        setup.live.start()
        setup.start()
        assertEquals(1, setup.transport.opened)
        assertTrue(setup.live.isConnected.value)
        advanceTimeBy(1.seconds)
        assertEquals(listOf(AccountTopics.Chats), chats, "reads again after connecting")
        assertEquals(listOf(AccountTopics.Questions), inbox)

        setup.send("event:change\ndata:2\nid:1\n\nevent:change\ndata:1\nid:2\n\nevent:counts\ndata:[3,1,0,0,0,0]\nid:3\n\n")
        assertEquals(
            3,
            setup.live.counts.value
                ?.unreadMessages,
        )
        advanceTimeBy(1.seconds)
        assertEquals(listOf(AccountTopics.Chats, AccountTopics.Chats), chats, "one update for both")
        assertEquals(1, inbox.size)

        setup.live.stop()
        runCurrent()
        assertEquals(1, setup.transport.closed)
        assertFalse(setup.live.isConnected.value)
        assertEquals(
            3,
            setup.live.counts.value
                ?.unreadMessages,
            "the last known numbers stay",
        )
    }

    @Test
    fun updatesAreNotTooClose() = check { setup ->
        val heard = setup.hear(AccountTopics.Chats)
        setup.start()
        advanceTimeBy(101.milliseconds)
        assertEquals(1, heard.size)
        setup.send("event:change\ndata:1\nid:1\n\n")
        advanceTimeBy(600.milliseconds)
        assertEquals(1, heard.size)
        advanceTimeBy(60.milliseconds)
        assertEquals(2, heard.size)
    }

    /** While somebody still loads, everything new waits and comes as one update. */
    @Test
    fun aBusyListenerGetsOneUpdate() = check { setup ->
        val heard = mutableListOf<AccountTopics>()
        backgroundScope.launch {
            setup.live.changes(AccountTopics.All).collect {
                heard += it
                kotlinx.coroutines.delay(5.seconds)
            }
        }
        setup.start()
        advanceTimeBy(1.seconds)
        repeat(3) {
            setup.send("event:change\ndata:${1 shl it}\nid:${it + 1}\n\n")
            advanceTimeBy(1.seconds)
        }
        assertEquals(1, heard.size)
        advanceTimeBy(5.seconds)
        assertEquals(listOf(AccountTopics.All, AccountTopics.Chats + AccountTopics.Notifications), heard)
    }

    @Test
    fun aGapStartsAgain() = check { setup ->
        val heard = setup.hear(AccountTopics.Groups)
        setup.start()
        advanceTimeBy(1.seconds)
        setup.send("event:change\ndata:4\nid:5\n\n")
        assertFalse(setup.live.isConnected.value)
        advanceTimeBy(3.seconds)
        assertEquals(2, setup.transport.opened)
        setup.send(ready)
        advanceTimeBy(1.seconds)
        assertEquals(2, heard.size)
    }

    @Test
    fun silenceEndsAConnection() = check { setup ->
        setup.start()
        advanceTimeBy(60.seconds)
        assertTrue(setup.live.isConnected.value)
        setup.send(":0\n\n")
        advanceTimeBy(60.seconds)
        assertTrue(setup.live.isConnected.value, "a sign of life starts the time again")
        advanceTimeBy(6.seconds)
        assertFalse(setup.live.isConnected.value)
    }

    @Test
    fun aServerThatNeverGetsReady() = check { setup ->
        setup.start(isReady = false)
        advanceTimeBy(15.seconds)
        assertEquals(2, setup.transport.opened)
        assertEquals(1, setup.transport.closed)
    }

    @Test
    fun theEndOfALogin() = check(ScriptedTransport(EventStreamHead(401, "application/json"))) { setup ->
        val heard = setup.hear(AccountTopics.All)
        setup.start(isReady = false)
        advanceTimeBy(10.minutes)
        assertEquals(1, setup.transport.opened, "nobody to ask for")
        assertEquals(emptyList(), heard, "nothing to read either")
        setup.generations.value += 1
        runCurrent()
        assertEquals(2, setup.transport.opened, "the next login connects by itself")
    }

    @Test
    fun nothingOfAnAccountStays() = check { setup ->
        val heard = setup.hear(AccountTopics.All)
        setup.start()
        setup.send("event:counts\ndata:[3,1,0,0,0,0]\nid:1\n\n")
        setup.hasLogin = false
        setup.generations.value += 1
        runCurrent()
        assertNull(setup.live.counts.value)
        assertFalse(setup.live.isConnected.value)
        assertEquals(1, setup.transport.closed)
        advanceTimeBy(5.minutes)
        assertEquals(emptyList(), heard)
        assertEquals(1, setup.transport.opened)
    }

    @Test
    fun guestsHaveNoConnection() = check { setup ->
        setup.hasLogin = false
        setup.live.start()
        advanceTimeBy(5.minutes)
        assertEquals(0, setup.transport.opened)
    }

    /** The first counts come with every connection, so they must not make the pauses short again. */
    @Test
    fun aServerThatClosesIsNotHammered() = check { setup ->
        setup.live.start()
        runCurrent()
        for (number in 1..5) {
            setup.send(ready + "event:counts\ndata:[1,0,0,0,0,0]\nid:1\n\n")
            setup.transport.close()
            runCurrent()
            assertFalse(setup.live.isConnected.value)
            val pause = (1 shl number).seconds + 100.milliseconds
            advanceTimeBy(pause - 1.milliseconds)
            assertEquals(number, setup.transport.opened)
            advanceTimeBy(2.milliseconds)
            assertEquals(number + 1, setup.transport.opened)
        }
    }

    @Test
    fun theServerAsksToWait() = check(ScriptedTransport(EventStreamHead(429, null, 90.seconds))) { setup ->
        setup.start(isReady = false)
        advanceTimeBy(80.seconds)
        assertEquals(1, setup.transport.opened)
        setup.live.retryNow()
        runCurrent()
        assertEquals(2, setup.transport.opened, "the network is back")
    }

    @Test
    fun readsFromTimeToTimeWithoutAConnection() = check { setup ->
        setup.transport.failure = IOException("offline")
        val chats = setup.hear(AccountTopics.Chats)
        val bell = setup.hear(AccountTopics.Notifications)
        setup.start(isReady = false)
        advanceTimeBy(16.seconds)
        assertEquals(2, chats.size)
        assertEquals(0, bell.size)
        advanceTimeBy(16.seconds)
        assertEquals(1, bell.size)
    }

    /** The HTTP client reports an account that changed as a cancellation. */
    @Test
    fun aCancelledRequestIsNotTheEnd() = check { setup ->
        setup.transport.failure = CancellationException("Account changed")
        setup.start(isReady = false)
        setup.transport.failure = null
        advanceTimeBy(5.seconds)
        assertEquals(2, setup.transport.opened)
    }
}
