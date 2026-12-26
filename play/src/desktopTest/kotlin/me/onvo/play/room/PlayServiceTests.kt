package me.onvo.play.room

import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomEvent
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomMedium
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomWait
import me.onvo.play.json.RawJSON
import me.onvo.play.network.GuestPass
import me.onvo.play.network.HTTPResponse
import me.onvo.play.network.OkHttpDialer
import me.onvo.play.network.PlayClient
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlayIdentity
import me.onvo.play.network.PlayTransport
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assume.assumeTrue

/**
 * Several players in rooms of a real play service. They run only when these are set:
 * - `ONVO_PLAY_API`: the base address of a local service, ending in `/v3`.
 * - `ONVO_PLAY_GAME`: a game with rooms for three or more.
 * - `ONVO_PLAY_MEMBERS`: `name=token` pairs separated by commas: `host`, `friend`, `third`, and `plus` for voice.
 */
class PlayServiceTests {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val seats = CopyOnWriteArrayList<RoomLink>()

    @AfterTest
    fun leaveEveryRoom() {
        runBlocking { seats.forEach { it.leave() } }
        scope.cancel()
    }

    private inner class LiveSeat(
        val room: RoomLink,
        val player: Player,
    ) {
        val log = CopyOnWriteArrayList<RoomEvent>()
        val hasEnded = CompletableDeferred<Unit>()
        val snapshots get() = log.filterIsInstance<RoomEvent.Snapshot>().map { it.room }

        init {
            seats += room
            scope.launch {
                room.events.collect { log += it }
                hasEnded.complete(Unit)
            }
        }

        suspend fun waitFor(
            what: String,
            condition: (RoomSnapshot) -> Boolean,
        ) = eventually(what) { condition(room.snapshot()) }

        suspend fun waitFor(event: RoomEvent) = eventually("$event in $log") { event in log }

        suspend fun seat() = room.snapshot().selfID
    }

    private suspend fun eventually(
        what: String,
        condition: suspend () -> Boolean,
    ) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out waiting for $what" }
            delay(5)
        }
    }

    /** A member with a real network. */
    private class Player(
        private val name: String,
        token: String,
    ) {
        private val sockets = CopyOnWriteArrayList<Socket>()

        val client =
            PlayClient(
                game = PlayGame(id = setting("ONVO_PLAY_GAME"), title = "Live", online = true),
                api = setting("ONVO_PLAY_API"),
                sessionID = name,
                identity = Member(name, token),
                environment = PlayEnvironment(transport, OkHttpDialer(OkHttpClient.Builder().socketFactory(Recording()).build())),
            )

        /** Ends the connection without a word, like a network that is gone. */
        fun cut() = sockets.last().close()

        private inner class Recording : SocketFactory() {
            override fun createSocket(): Socket = Socket().also { sockets += it }

            override fun createSocket(
                host: String,
                port: Int,
            ): Socket = error("Not used")

            override fun createSocket(
                host: String,
                port: Int,
                localHost: InetAddress,
                localPort: Int,
            ): Socket = error("Not used")

            override fun createSocket(
                host: InetAddress,
                port: Int,
            ): Socket = error("Not used")

            override fun createSocket(
                address: InetAddress,
                port: Int,
                localAddress: InetAddress,
                localPort: Int,
            ): Socket = error("Not used")
        }
    }

    private class Member(
        private val name: String,
        private val token: String,
    ) : PlayIdentity {
        override val guestPass = GuestPass(load = { null }, save = {})

        override suspend fun sessionID() = name

        override suspend fun accessToken() = token

        override suspend fun refreshAccessToken(): String? = null
    }

    private suspend fun create(
        name: String,
        options: RoomOptions,
    ): LiveSeat = player(name).let { LiveSeat(it.client.create(options), it) }

    private suspend fun join(
        name: String,
        room: String,
        options: RoomJoinOptions = RoomJoinOptions(),
        progress: (RoomWait) -> Unit = {},
    ): LiveSeat = player(name).let { LiveSeat(it.client.join(room, options, progress), it) }

    private suspend fun table(): Triple<LiveSeat, LiveSeat, LiveSeat> {
        val host = create("host", RoomOptions(name = "Android tests", listed = false, channels = RoomChannels(direct = true)))
        val friend = join("friend", host.room.id)
        val third = join("third", host.room.id)
        host.waitFor("three players") { it.connectedPlayers == 3 }
        return Triple(host, friend, third)
    }

    private fun live(test: suspend () -> Unit) {
        assumeTrue("No local play service is set", System.getenv("ONVO_PLAY_API") != null)
        runBlocking { withTimeout(60_000) { test() } }
    }

    @Test
    fun eventsSignalsAndChatReachEverySeat() = live {
        val (host, friend, third) = table()
        val payload = RawJSON.trusted("""{"z":1,"a":[0.1,"é😀\ud83d"],"b":null}""")
        host.room.send("play", payload)
        for (seat in listOf(friend, third)) seat.waitFor(RoomEvent.Event(host.seat(), "play", payload, isPrivate = false))
        friend.room.send("play", RawJSON.of(1), third.seat())
        third.waitFor(RoomEvent.Event(friend.seat(), "play", RawJSON.of(1), isPrivate = true))

        // Paced movement in 32 bits, and signals that keep every digit.
        host.room.sync("sync.pose", RawJSON.trusted("""{"x":0.1,"on":true}"""))
        friend.waitFor(RoomEvent.Signal(host.seat(), "sync.pose", RawJSON.trusted("""{"x":0.10000000149011612,"on":true}""")))
        friend.room.signal("exact", RawJSON.trusted("""{"x":0.1}"""))
        third.waitFor(RoomEvent.Signal(friend.seat(), "exact", RawJSON.trusted("""{"x":0.1}""")))
        for (x in 1..60) {
            friend.room.sync("sync.pose", RawJSON.trusted("""{"x":$x.25,"on":false}"""))
            host.room.sync("sync.pose", RawJSON.trusted("""{"x":$x.5,"on":false}"""))
            delay(4)
        }
        third.waitFor(RoomEvent.Signal(friend.seat(), "sync.pose", RawJSON.trusted("""{"x":60.25,"on":false}""")))
        third.waitFor(RoomEvent.Signal(host.seat(), "sync.pose", RawJSON.trusted("""{"x":60.5,"on":false}""")))

        friend.room.chat("Hello \"room\" 😀", RoomChatTarget.Room)
        third.room.chat("Only for you", RoomChatTarget.Direct(host.seat()))

        fun LiveSeat.messages() = log.filterIsInstance<RoomEvent.Chat>().map { it.message }

        fun RoomChatMessage.isPrivate() = text == "Only for you"
        eventually("the chat") { host.messages().any { it.isPrivate() } && host.messages().any { it.text == "Hello \"room\" 😀" } }
        assertEquals(RoomChatTarget.Direct(host.seat()), host.messages().first { it.isPrivate() }.target)
        assertTrue(friend.messages().none { it.isPrivate() })
    }

    @Test
    fun theStateBelongsToTheHost() = live {
        val (host, friend, _) = table()
        val state = RawJSON.objectOf("z" to RawJSON.of(1), "a" to RawJSON.of("é".repeat(4000)))
        host.room.setState(state)
        friend.waitFor("the state") { it.state == state && it.version > 0 }
        assertRefused("host_only") { friend.room.setState(RawJSON.Null) }
        assertRefused("stale_version") { host.room.setState(RawJSON.Null, expecting = 0) }
        host.room.perform(RoomCommand.Transfer(friend.seat()))
        friend.waitFor("being the host") { it.isHost }
        assertRefused("host_only") { host.room.perform(RoomCommand.Lock(true)) }
    }

    @Test
    fun moderation() = live {
        val (host, friend, third) = table()
        host.room.perform(RoomCommand.Mute(friend.seat(), true, RoomMedium.Text))
        friend.waitFor("the mute") { it.me?.textMuted == true && !it.audience.canChat }
        assertRefused("chat_disabled") { friend.room.chat("hello?", RoomChatTarget.Room) }
        host.room.perform(RoomCommand.Moderator(friend.seat(), true, listOf(RoomPermission.Kick)))
        friend.waitFor("the permission") { it.can(RoomPermission.Kick) && !it.can(RoomPermission.Ban) }
        friend.room.perform(RoomCommand.Kick(third.seat()))
        third.hasEnded.await()
        assertEquals("kicked", third.snapshots.last().reason)
        host.room.perform(RoomCommand.Ban(friend.seat()))
        friend.hasEnded.await()
        assertEquals("banned", friend.snapshots.last().reason)
        assertRefused("unavailable") { join("friend", host.room.id) }
        host.room.perform(RoomCommand.End)
        host.hasEnded.await()
        assertEquals("ended", host.snapshots.last().reason)
    }

    @Test
    fun theHostDecidesWhoComesIn() = live {
        val host = create("host", RoomOptions(name = "Android approval", listed = false, requiresApproval = true))
        for (isApproved in listOf(false, true)) {
            val waits = CopyOnWriteArrayList<RoomWait>()
            val entry = scope.async { runCatching { join("friend", host.room.id) { waits += it } } }
            host.waitFor("a request") { it.requests.isNotEmpty() }
            eventually("the notice to wait") { waits.any { it is RoomWait.Approval && it.expiresAt > System.currentTimeMillis() } }
            val request =
                host.room
                    .snapshot()
                    .requests
                    .first()
            host.room.perform(RoomCommand.Decide(request.id, isApproved))
            if (!isApproved) {
                assertRefused("declined") { entry.await().getOrThrow() }
                continue
            }
            val seat = entry.await().getOrThrow()
            seat.waitFor("the seat") { it.connectedPlayers == 2 }
            seat.room.leave()
            seat.hasEnded.await()
            assertEquals("left", seat.snapshots.last().reason)
            host.waitFor("an empty seat") { it.connectedPlayers == 1 }
        }
    }

    @Test
    fun aLostConnectionResumesTheSameSeat() = live {
        val (host, friend, third) = table()
        val seat = friend.seat()
        repeat(3) { round ->
            listOf(host, friend).forEach { it.player.cut() }
            for (lost in listOf(host, friend)) {
                eventually("the seat to come back, round $round") {
                    lost.snapshots.count { it.status == RoomSnapshot.Status.Reconnecting } == round + 1 &&
                        lost.snapshots.last().status == RoomSnapshot.Status.Connected
                }
            }
        }
        assertEquals(seat, friend.seat())
        host.waitFor("everybody") { it.connectedPlayers == 3 && it.isHost }
        friend.room.sync("sync.pose", RawJSON.trusted("""{"x":2}"""))
        third.waitFor(RoomEvent.Signal(seat, "sync.pose", RawJSON.trusted("""{"x":2}""")))
        third.room.send("play", RawJSON.of("still here"))
        host.waitFor(RoomEvent.Event(third.seat(), "play", RawJSON.of("still here"), isPrivate = false))

        // A healthy connection answers the check and stays.
        val before = third.log.size
        third.room.reconnectNow()
        assertTrue(third.log.drop(before).none { it is RoomEvent.Snapshot && it.room.status != RoomSnapshot.Status.Connected })
    }

    @Test
    fun groupsKeepToThemselves() = live {
        val (host, friend, third) = table()
        val teams = listOf(RoomGroup("red", "Red"), RoomGroup("blue", "Blue"))
        host.room.perform(RoomCommand.Channels(RoomChannels(teams, RoomChannels.Chat.Both, RoomChannels.Voice.Choice)))
        for ((member, team) in listOf(host to "red", third to "red", friend to "blue")) {
            host.room.perform(RoomCommand.Assign(member.seat(), team))
        }
        host.waitFor("the team") { it.audience.group?.id == "red" && it.audience.scope != null }
        host.room.send("play", RawJSON.of("plan"), "@group")
        third.waitFor(RoomEvent.Event(host.seat(), "play", RawJSON.of("plan"), isPrivate = true))
        host.room.sync("sync.pose", RawJSON.trusted("""{"x":3}"""), toGroup = true)
        third.waitFor(RoomEvent.Signal(host.seat(), "sync.pose", RawJSON.trusted("""{"x":3}""")))
        // The friend got everything the server sent before this, and none of it was for red.
        host.room.send("play", RawJSON.of("all"))
        friend.waitFor(RoomEvent.Event(host.seat(), "play", RawJSON.of("all"), isPrivate = false))
        assertTrue(friend.log.none { it is RoomEvent.Signal || (it is RoomEvent.Event && it.data != RawJSON.of("all")) })
    }

    @Test
    fun voiceNeedsAHostWithAPlan() = live {
        val plus = create("plus", RoomOptions(name = "Android voice", listed = false, voice = true))
        val access = plus.room.voiceAccess()
        assertTrue(access.url.startsWith("ws"))
        assertTrue(access.token.isNotEmpty())
        val free = create("friend", RoomOptions(name = "Android tests", listed = false))
        assertRefused("voice_disabled") { free.room.voiceAccess() }
        assertNull(free.room.snapshot().reason)
    }

    private companion object {
        /** The service limits new grants, so a player keeps its grant for the whole run. */
        val players = ConcurrentHashMap<String, Player>()

        fun setting(name: String): String = checkNotNull(System.getenv(name)) { "$name is not set" }

        fun player(name: String): Player = players.getOrPut(name) {
            val tokens = setting("ONVO_PLAY_MEMBERS").split(',').associate { it.substringBefore('=') to it.substringAfter('=') }
            Player(name, checkNotNull(tokens[name]) { "No token for $name" })
        }

        private val http = OkHttpClient()

        /** Only what these tests need. */
        val transport =
            PlayTransport { request ->
                val call =
                    Request
                        .Builder()
                        .url(request.url)
                        .method(request.method, request.body?.toRequestBody("application/json".toMediaType()))
                        .apply { request.headers.forEach { (name, value) -> header(name, value) } }
                        .build()
                http.newCall(call).execute().use { HTTPResponse(it.code, it.body.string()) }
            }
    }
}
