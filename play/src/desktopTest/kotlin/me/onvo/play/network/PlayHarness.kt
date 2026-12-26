package me.onvo.play.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.play.contract.PlayGame
import me.onvo.play.network.ScriptedTransport.Companion.data

/** Where an app keeps the pass of its guest. */
class PassBox(
    @Volatile var text: String? = null,
) {
    fun pass(now: () -> Long = System::currentTimeMillis) = GuestPass(load = { text }, save = { text = it }, now = now)
}

class TestIdentity(
    @Volatile var session: String? = "s1",
    @Volatile var token: String? = "account-1",
    private val refreshed: String? = "account-2",
    override val guestPass: GuestPass = PassBox().pass(),
) : PlayIdentity {
    @Volatile var refreshes = 0

    override suspend fun sessionID() = session

    override suspend fun accessToken() = token

    override suspend fun refreshAccessToken(): String? {
        refreshes += 1
        token = refreshed
        return refreshed
    }
}

/** A clock that only moves when a test says so. */
class HandClock : PlayTime {
    @Volatile private var time = 1000.seconds

    fun advance(duration: Duration) {
        time += duration
    }

    override fun now() = time

    override suspend fun sleep(duration: Duration) {
        val end = time + duration
        while (time < end) delay(1.milliseconds)
    }

    override fun random() = 0.0
}

/** A client whose network and clock belong to the test. It has no sockets. */
class PlayHarness(
    session: String? = "s1",
    val identity: TestIdentity = TestIdentity(session),
    version: Int? = 4,
    preview: Boolean = false,
) {
    val transport = ScriptedTransport()
    val time = HandClock()
    val client =
        PlayClient(
            game = PlayGame(id = "test", version = version, title = "Test", online = true, isPreview = preview),
            api = "https://test.invalid/v3",
            sessionID = session,
            identity = identity,
            environment = PlayEnvironment(transport, { _, _ -> error("No sockets here") }, time),
        )

    init {
        transport.on("account", data("""{"token":"grant"}""", 201))
        transport.on("guest", data("""{"token":"guest-grant"}""", 201))
        transport.on("rooms", data("[]"))
    }
}

/** Gives every coroutine that could do something wrong the chance to do it. */
suspend fun settle() = delay(30.milliseconds)
