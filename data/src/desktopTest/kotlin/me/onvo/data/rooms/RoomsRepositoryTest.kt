package me.onvo.data.rooms

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.rows
import me.onvo.data.games.GamesWorld
import me.onvo.data.games.LostAnswer
import me.onvo.data.games.Reply
import me.onvo.data.games.data
import me.onvo.data.games.fixture
import me.onvo.data.games.game
import me.onvo.data.games.ok
import me.onvo.data.games.refusal
import me.onvo.data.settings.KvStore
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.ProfileRoom
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomCheck
import me.onvo.domain.rooms.RoomProblem
import me.onvo.domain.session.SessionState

@OptIn(ExperimentalCoroutinesApi::class)
class RoomsRepositoryTest {
    private val room = "000045a4212cf8547bce"
    private val link = "link_a9ad44987306d40e062e4bd4163c64a6f46fd28b"

    private fun json(
        id: String = room,
        playing: Int = 2,
    ) = """{"id":"$id","name":"Room","capacity":8,"occupied":$playing,"playing":$playing}"""

    private fun entry(
        game: String,
        id: String = room,
        playing: Int = 2,
    ) = """{"game":"$game","version":1,"room":${json(id, playing)}}"""

    private fun id(number: Int) = number.toString(16).padStart(20, '0')

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun recordedRoomsAreRead() {
        val data = ApiJson.parseToJsonElement(fixture("rooms/directory").body).jsonObject["data"] as List<*>
        val entries = data.filterIsInstance<kotlinx.serialization.json.JsonObject>().rows { it.roomEntry() }
        assertEquals(data.size, entries.size)
        // Servers from before these fields let guests in and list the room.
        val old = JsonRow(ApiJson.parseToJsonElement(json()).jsonObject).room()
        assertTrue(old.allowGuests && old.listed && !old.locked)
        val roster = JsonRow(ApiJson.parseToJsonElement(fixture("rooms/control-view").body).jsonObject).row("data")?.roomRoster()
        assertEquals("d3380d679e0e1e95afb0", roster?.hostId)
        assertEquals(emptyList(), roster?.requests?.toList())
        assertTrue(roster?.members.orEmpty().any { it.guest })
    }

    @Test
    fun gamesOnOneScreenShareTheDirectory() = runTest {
        val world = GamesWorld(this)
        world.show(game("a"))
        world.server.on("GET games/rooms/directory") { data("[${entry("a", playing = 3)},${entry("a", id(2), 5)},{\"game\":\"b\"}]") }
        val seen = HashMap<String, LoadState<ImmutableList<Room>>>()
        val screen = listOf("a", "b").map { id -> backgroundScope.launch { world.rooms.live(id).collect { seen[id] = it } } }
        wait(1_000)
        assertEquals(
            "a,b",
            world.server.calls
                .single()
                .query["games"],
        )
        // Busier rooms first.
        assertEquals(listOf(5, 3), seen["a"]?.value?.map { it.playing })
        assertEquals(emptyList(), seen["b"]?.value?.toList())
        // The card of the game knows it too.
        assertEquals(2 to 8, world.games.peek("a")?.let { it.publicRooms to it.playersOnline })
        wait(16_000)
        assertEquals(3, world.server.calls.size)
        screen.forEach { it.cancel() }
        wait(60_000)
        assertEquals(3, world.server.calls.size)
    }

    @Test
    fun aLinkAndASingleGameUseTheirOwnList() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games/$link/rooms") { data("[${json()}]") }
        world.server.on("GET games/a/rooms") { fixture("rooms/by-game") }
        backgroundScope.launch { world.rooms.live(link).collect { } }
        backgroundScope.launch { world.rooms.live("a").collect { } }
        wait(1_000)
        assertEquals(
            setOf("GET games/$link/rooms", "GET games/a/rooms"),
            world.server.calls
                .map { it.route }
                .toSet(),
        )
        assertEquals(1, world.rooms.peek(link)?.size)
    }

    @Test
    fun aDirectoryThatIsCutOffIsNotTrusted() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games/rooms/directory") { data((1..100).joinToString(",", "[", "]") { entry("a", id(it)) }) }
        world.server.on("GET games/a/rooms") { data((1..120).joinToString(",", "[", "]") { json(id(it)) }) }
        world.server.on("GET games/b/rooms") { data("[${json(id(999))}]") }
        for (game in listOf("a", "b")) backgroundScope.launch { world.rooms.live(game).collect { } }
        wait(1_000)
        assertEquals(120 to 1, world.rooms.peek("a")?.size to world.rooms.peek("b")?.size)
    }

    @Test
    fun anOlderServerWithoutADirectoryStillWorks() = runTest {
        val world = GamesWorld(this)
        for (game in listOf("a", "b")) {
            world.server.on("GET games/$game/rooms") { data("[${json()}]") }
            backgroundScope.launch { world.rooms.live(game).collect { } }
        }
        wait(1_000)
        assertEquals(1 to 1, world.rooms.peek("a")?.size to world.rooms.peek("b")?.size)
    }

    @Test
    fun everybodySlowsDownWhenTheServerAsks() = runTest {
        val world = GamesWorld(this)
        var isBusy = false
        world.server.on("GET games/a/rooms") { if (isBusy) refusal(429, "rate_limited") else data("[${json()}]") }
        backgroundScope.launch { world.rooms.live("a").collect { } }
        wait(1_000)
        isBusy = true
        wait(8_000)
        val before = world.server.calls.size
        wait(14_000)
        assertEquals(before, world.server.calls.size)
        // The rooms on screen stay.
        assertEquals(1, world.rooms.peek("a")?.size)
        assertNull(world.rooms.directory(listOf("a"), isRefresh = true).ok())
        assertEquals(before, world.server.calls.size)
        isBusy = false
        wait(10_000)
        assertTrue(world.server.calls.size > before)
    }

    @Test
    fun aRoomThatLeftTheListIsMissing() = runTest {
        val world = GamesWorld(this)
        var rooms = "[${json()}]"
        world.server.on("GET games/a/rooms") { data(rooms) }
        val seen = mutableListOf<LoadState<Room>>()
        backgroundScope.launch { world.rooms.liveRoom("a", room).collect { seen += it } }
        wait(1_000)
        assertEquals(room, seen.last().value?.id)
        rooms = "[]"
        wait(8_000)
        assertTrue(assertIs<LoadState.Failed>(seen.last()).problem.isNotFound)
    }

    @Test
    fun aPrivateRoomIsAskedForWithItsOwnGrant() = runTest {
        val world = GamesWorld(this)
        var grants = 0
        world.server.on("POST play/a/account") { data("""{"token":"grant${++grants}"}""") }
        world.server.on("POST play/a/rooms/$room/info") { call ->
            if (call.authorization == "Bearer grant1" && grants == 1 && world.server.count("POST play/a/rooms/$room/info") > 2) {
                refusal(401, "unauthorized")
            } else {
                data(json().dropLast(1) + ""","claimOwner":true,"hostReturnAt":1766657000000}""")
            }
        }
        repeat(2) { assertTrue(assertIs<RoomCheck.Found>(world.rooms.check(game("a"), room)).details.claimsSeat) }
        assertEquals(1, grants)
        assertEquals(
            """{"version":1}""",
            world.server.calls
                .first()
                .body
                .toString(),
        )
        // The grant ran out.
        assertIs<RoomCheck.Found>(world.rooms.check(game("a"), room))
        assertEquals(2, grants)
    }

    @Test
    fun aGuestAsksAsAGuest() = runTest {
        val world = GamesWorld(this, member = null)
        world.server.on("POST play/a/guest") { data("""{"token":"g"}""") }
        world.server.on("POST play/a/rooms/$room/info") { refusal(403, "account_required") }
        world.rooms.check(game("a"), room)
        assertEquals(listOf("POST play/a/guest", "POST play/a/rooms/$room/info"), world.server.calls.map { it.route })
    }

    @Test
    fun onlyTheServiceCanSayThatARoomIsGone() = runTest {
        val world = GamesWorld(this)
        world.server.on("POST play/a/account") { data("""{"token":"g"}""") }

        fun answer(reply: () -> Reply) = world.server.on("POST play/a/rooms/$room/info") { reply() }

        suspend fun problem() = assertIs<RoomCheck.Failed>(world.rooms.check(game("a"), room)).problem
        answer { refusal(404, "unavailable") }
        assertEquals(RoomProblem.Gone, problem())
        answer { throw LostAnswer() }
        assertEquals(RoomProblem.Offline, problem())
        answer { refusal(503, "service_unavailable") }
        assertEquals(RoomProblem.Unreachable, problem())
        answer { refusal(429, "rate_limited") }
        assertEquals(RoomProblem.TooOften, problem())
        assertEquals(RoomProblem.Gone, assertIs<RoomCheck.Failed>(world.rooms.check(game("a"), "../x")).problem)
    }

    @Test
    fun aNewReleaseIsFollowedOnce() = runTest {
        val world = GamesWorld(this)
        world.server.on("POST play/a/account") { call ->
            if ("1" in
                call.body.toString()
            ) {
                refusal(409, "conflict")
            } else {
                data("""{"token":"g"}""")
            }
        }
        world.server.on("GET games/a") {
            data(
                me.onvo.data.games
                    .row("a")
                    .replace("\"version\":1", "\"version\":2"),
            )
        }
        world.server.on("POST play/a/rooms/$room/info") { data(json()) }
        assertIs<RoomCheck.Found>(world.rooms.check(game("a"), room))
    }

    @Test
    fun aProfileShowsItsRoomWhileItIsOpen() = runTest {
        val world = GamesWorld(this)
        var answer = fixture("users/room")
        world.server.on("GET users/53/room") { answer }
        val seen = mutableListOf<ProfileRoom?>()
        backgroundScope.launch { world.rooms.liveRoomOf("53").collect { seen += it } }
        wait(1_000)
        assertEquals("sunwake" to true, seen.last()?.let { it.game to it.hosting })
        answer = refusal(500, "internal_error")
        wait(15_000)
        assertEquals("sunwake", seen.last()?.game)
        answer = fixture("users/room-hidden")
        wait(15_000)
        assertNull(seen.last())
    }

    @Test
    fun aNewRoomIsRememberedAcrossRestartsForItsOwner() = runTest {
        val settings = KvStore(MapSettings())
        val world = GamesWorld(this, settings = settings)
        world.server.on("POST games/a/rooms") { fixture("rooms/write-prepare") }
        val options = RoomOptions(name = "Mine", capacity = 4, listed = false, code = "abcd", voice = null, direct = true)
        val prepared = world.rooms.prepare("a", options).ok()
        val sent =
            JsonRow(
                checkNotNull(
                    world.server.calls
                        .single()
                        .body,
                ),
            )
        assertEquals("Mine" to 4, sent.string("name") to sent.int("capacity"))
        assertEquals(true, sent.row("channels")?.flag("direct"))
        assertTrue("voice" !in sent && "anonymous" !in sent && "allowedCountries" !in sent)
        assertEquals("abcd", world.rooms.code(prepared.roomId))

        val restarted = GamesWorld(this, settings = settings)
        assertEquals(
            listOf(prepared.roomId),
            restarted.rooms.opened.value
                .map { it.id },
        )
        // The code is a secret of this run.
        assertNull(restarted.rooms.code(prepared.roomId))
        val other = GamesWorld(this, settings = settings, member = "8")
        assertTrue(
            other.rooms.opened.value
                .isEmpty(),
        )
        assertTrue(
            GamesWorld(this, settings = settings)
                .rooms.opened.value
                .isEmpty(),
        )
    }

    @Test
    fun anOlderServerOpensTheRoomWithoutTheNickname() = runTest {
        val world = GamesWorld(this)
        world.server.on("POST games/a/rooms") { call ->
            if ("guestName" in call.body.orEmpty()) refusal(422, "validation_failed") else fixture("rooms/write-prepare")
        }
        world.rooms.prepare("a", RoomOptions(name = "Mine", anonymous = true, guestName = "Sunfish")).ok()
        assertEquals(2, world.server.calls.size)
        assertEquals(
            "true",
            world.server.calls
                .last()
                .body
                ?.get("anonymous")
                .toString(),
        )
    }

    @Test
    fun signingOutForgetsTheOpenedRooms() = runTest {
        val settings = KvStore(MapSettings())
        val world = GamesWorld(this, settings = settings)
        world.server.on("POST games/a/rooms") { fixture("rooms/write-prepare") }
        world.rooms.prepare("a", RoomOptions(name = "Mine")).ok()
        // The app starts without knowing who it is. That is no sign-out.
        val starting = GamesWorld(this, settings = settings)
        starting.session.value = SessionState.Launching
        runCurrent()
        assertEquals(1, starting.rooms.opened.value.size)
        world.signIn(null)
        runCurrent()
        assertTrue(
            world.rooms.opened.value
                .isEmpty(),
        )
        assertNull(settings.getString("openedRooms"))
    }

    @Test
    fun closedRoomsLeaveTheListOnlyWhenThatIsCertain() = runTest {
        val world = GamesWorld(this)
        world.show(game("a"))
        world.server.on("POST play/a/account") { data("""{"token":"g"}""") }
        for (id in 1..3) {
            world.rooms.remember(
                me.onvo.domain.rooms
                    .OpenedRoom(id(id), "a", "Room $id", world.wallClock()),
            )
        }
        world.server.on("POST play/a/rooms/${id(1)}/info") { refusal(404, "unavailable") }
        world.server.on("POST play/a/rooms/${id(2)}/info") { refusal(503, "service_unavailable") }
        world.server.on("POST play/a/rooms/${id(3)}/info") { data(json(id(3))) }
        assertEquals(listOf(id(3), id(2)), world.rooms.checkOpened().map { it.id })
    }

    @Test
    fun endingARoomFromOutside() = runTest {
        val world = GamesWorld(this)
        world.show(game("a"))
        world.rooms.remember(
            me.onvo.domain.rooms
                .OpenedRoom(room, "a", "Mine", world.wallClock()),
        )
        world.server.on("POST play/a/account") { data("""{"token":"g"}""") }
        world.server.on("POST play/a/rooms/$room/info") { data(json()) }
        world.server.on("POST games/a/rooms/$room/control") { refusal(404, "unavailable") }
        // The room is there, but this login has no seat in it.
        assertIs<AppResult.Failure<*>>(world.rooms.end("a", room))
        assertEquals(1, world.rooms.opened.value.size)
        world.server.on("POST games/a/rooms/$room/control") { data("""{"ok":true}""") }
        world.rooms.end("a", room).ok()
        assertEquals(
            """{"action":{"type":"end"}}""",
            world.server.calls
                .last()
                .body
                .toString(),
        )
        assertTrue(
            world.rooms.opened.value
                .isEmpty(),
        )
    }
}
