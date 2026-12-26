package me.onvo.data.games

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.Offsets
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.data.api.JsonRow
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GameReportTarget
import me.onvo.domain.games.ReleaseNotice

@OptIn(ExperimentalCoroutinesApi::class)
class GamesRepositoryTest {
    private val link = "link_a9ad44987306d40e062e4bd4163c64a6f46fd28b"

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun cardsThatAppearTogetherShareOneRequest() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { call ->
            rows(
                *call.query
                    .getValue("games")
                    .split(",")
                    .filter {
                        it != "gone"
                    }.map { row(it) }
                    .toTypedArray(),
            )
        }
        val seen = HashMap<String, LoadState<Game>>()
        for (id in listOf("a", "b", "gone", "a")) backgroundScope.launch { world.games.card(id).collect { seen[id] = it } }
        wait(200)
        assertEquals(
            "a,b,gone",
            world.server.calls
                .single()
                .query["games"],
        )
        assertEquals("a", seen["a"]?.value?.id)
        assertTrue(assertIs<LoadState.Failed>(seen["gone"]).problem.isNotFound)
        assertEquals(
            setOf("gone"),
            world.games.unavailable.value
                .toSet(),
        )
        // Young answers are not asked for again, good or bad.
        world.games.loadCards(listOf("a", "b", "gone"))
        assertEquals(1, world.server.calls.size)
        wait(61_000)
        world.games.loadCards(listOf("a", "b"))
        assertEquals(2, world.server.calls.size)
    }

    @Test
    fun moreCardsThanOneRequestTakes() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { call ->
            rows(
                *call.query
                    .getValue("games")
                    .split(",")
                    .map { row(it) }
                    .toTypedArray(),
            )
        }
        world.games.loadCards((1..30).map { "game$it" })
        assertEquals(
            listOf(24, 6),
            world.server.calls.map {
                it.query
                    .getValue("games")
                    .split(",")
                    .size
            },
        )
    }

    @Test
    fun aRowThatCanNotBeReadIsNoMissingGame() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { rows(row("a"), """{"game":"b"}""") }
        world.games.loadCards(listOf("a", "b"))
        assertEquals(
            emptySet(),
            world.games.unavailable.value
                .toSet(),
        )
        assertIs<LoadState.Failed>(world.games.card("b").first { it is LoadState.Failed })
    }

    @Test
    fun anOlderServerIsAskedOneByOne() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { refusal(422, "validation_failed") }
        for (id in listOf("a", "b", "c")) world.server.on("GET games/$id") { data(row(id)) }
        world.games.loadCards(listOf("a", "b"))
        assertEquals("b", world.games.peek("b")?.id)
        world.games.loadCards(listOf("a", "b", "c"))
        assertEquals("c", world.games.peek("c")?.id)
        assertEquals(1, world.server.count("GET games"))
    }

    @Test
    fun aPrivateLinkHasItsOwnRouteAndLeavesNothingOnDisk() = runTest {
        val folder = Files.createTempDirectory("answers")
        val world = GamesWorld(this, Path(folder.toString()))
        world.server.on("GET games/$link/live") { fixture("games/live-link") }
        world.server.on("GET games/reef") { data(row("reef")) }
        assertEquals(
            "Reef Relay",
            world.games
                .load(link)
                .ok()
                .title,
        )
        world.games.load("reef").ok()
        val kept =
            folder
                .toFile()
                .walk()
                .filter { it.isFile }
                .map { it.readText() }
                .toList()
        assertEquals(1, kept.size)
        assertTrue(kept.none { link in it })
        folder.toFile().deleteRecursively()
    }

    @Test
    fun anIdThatIsNoIdNeverReachesTheServer() = runTest {
        val world = GamesWorld(this)
        for (id in listOf("", "../users/me", "a/b", "A", "a?x=1")) assertIs<AppResult.Failure<*>>(world.games.load(id))
        world.games.loadCards(listOf("../x", "a,b"))
        assertTrue(world.server.calls.isEmpty())
    }

    @Test
    fun theOpenPageReadsAgainUntilTheGameIsGone() = runTest {
        val world = GamesWorld(this)
        var rooms = 0
        world.server.on("GET games/reef") { if (rooms < 3) data(row("reef", "\"public_rooms\":${rooms++}")) else refusal(404, "not_found") }
        val states = mutableListOf<LoadState<Game>>()
        val page = backgroundScope.launch { world.games.live("reef").collect { states += it } }
        wait(5_000)
        assertEquals(0, states.last().value?.publicRooms)
        wait(10_000)
        assertEquals(1, states.last().value?.publicRooms)
        wait(20_000)
        assertTrue(assertIs<LoadState.Failed>(states.last()).problem.isNotFound)
        val asked = world.server.calls.size
        wait(120_000)
        assertEquals(asked, world.server.calls.size)
        page.cancel()
    }

    @Test
    fun nobodyIsAskedOnceThePageIsClosed() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games/reef") { data(row("reef")) }
        val page = backgroundScope.launch { world.games.live("reef").collect { } }
        wait(1_000)
        page.cancel()
        wait(60_000)
        assertEquals(1, world.server.calls.size)
    }

    @Test
    fun withoutAConnectionThePageKeepsTheGameAndSlowsDown() = runTest {
        val world = GamesWorld(this)
        var isOnline = true
        world.server.on("GET games/reef") { if (isOnline) data(row("reef")) else throw LostAnswer() }
        val states = mutableListOf<LoadState<Game>>()
        backgroundScope.launch { world.games.live("reef").collect { states += it } }
        wait(1_000)
        isOnline = false
        wait(300_000)
        assertEquals("reef", states.last().value?.id)
        // Each try repeats a dropped connection once. Every ten seconds would be 60 requests.
        assertTrue(world.server.calls.size in 6..30, "${world.server.calls.size}")
    }

    @Test
    fun aSlowOldAnswerDoesNotReplaceANewOne() = runTest {
        val world = GamesWorld(this)
        val since = world.book.now()
        wait(100)
        world.show(game("reef", """"plays":9"""))
        world.book.take(game("reef", """"plays":3"""), since)
        assertEquals(9, world.games.peek("reef")?.plays)
    }

    @Test
    fun theStoreAndItsGridShareTheFirstPage() = runTest {
        val world = GamesWorld(this)
        val plays = """"plays":4"""
        val votes = """"rating_count":2,"rating_average":4.5"""
        world.server.on("GET games") { call ->
            when (call.query["sort"]) {
                "rating" -> rows(row("a", votes), row("b", votes), row("c"))
                "popular" -> rows(row("a", plays), row("b"))
                else -> rows(*(1..6).map { row("new$it") }.toTypedArray(), hasMore = true)
            }
        }
        world.server.on("GET games/library/played") { rows(row("old")) }
        val shelves = launch { world.games.loadStore().ok() }
        val page =
            world.games
                .games(GameQuery())
                .load(null)
                .ok()
        shelves.join()
        runCurrent()
        assertEquals(4, world.server.calls.size)
        assertEquals(6, page.items.size)
        assertEquals(Offsets.cursor(6), page.next)
        val store = world.games.store.value
        assertEquals(listOf("new1", "new2", "new3", "new4"), store.featured.map { it.id })
        // Two games with votes are no ranking, and nobody has played b.
        assertTrue(store.topRated.isEmpty())
        assertEquals(listOf("a"), store.popular.map { it.id })
        assertEquals(listOf("old"), store.played.map { it.id })
        assertTrue(store.isLoaded && !store.isLoading)
        world.games.loadStore()
        assertEquals(4, world.server.calls.size)
        world.games.loadStore(isForced = true)
        assertEquals(8, world.server.calls.size)
    }

    @Test
    fun aGuestHasNoShelfOfPlayedGames() = runTest {
        val world = GamesWorld(this, member = null)
        world.server.on("GET games") { rows(row("a")) }
        world.games.loadStore().ok()
        runCurrent()
        assertEquals(0, world.server.count("GET games/library/played"))
        assertTrue(world.games.store.value.isLoaded)
        // It is there as soon as somebody signs in.
        wait(1_000)
        world.server.on("GET games/library/played") { rows(row("old")) }
        world.signIn("7")
        runCurrent()
        world.games.loadStore().ok()
        runCurrent()
        assertEquals(
            listOf("old"),
            world.games.store.value.played
                .map { it.id },
        )
    }

    @Test
    fun postersNeedAPicture() = runTest {
        val world = GamesWorld(this)
        val cover = "\"images\":[\"https://media.example/a.png\"]"
        world.server.on("GET games") { rows(row("plain"), row("a", cover), row("b", cover)) }
        world.server.on("GET games/library/played") { rows() }
        world.games.loadStore().ok()
        runCurrent()
        assertEquals(
            listOf("a", "b"),
            world.games.store.value.featured
                .map { it.id },
        )
    }

    @Test
    fun oneBrokenShelfLeavesTheOthers() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { if (it.query["sort"] == "rating") refusal(500, "internal_error") else rows(row("a")) }
        world.server.on("GET games/library/played") { rows() }
        assertIs<AppResult.Failure<*>>(world.games.loadStore())
        runCurrent()
        assertEquals(1, world.games.store.value.featured.size)
        assertTrue(world.games.store.value.isLoaded)
    }

    @Test
    fun aSearchSendsWhatTheServerKnows() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { rows() }
        val query = GameQuery(text = "  ree ".padEnd(90, 'f'), mode = GameQuery.Mode.Online, sort = GameQuery.Sort.Popular)
        world.games
            .games(query)
            .load(Offsets.cursor(24))
            .ok()
        val sent =
            world.server.calls
                .single()
                .query
        assertEquals(72, sent.getValue("q").length)
        assertEquals(mapOf("online" to "true", "sort" to "popular", "limit" to "24", "offset" to "24"), sent - "q")
    }

    @Test
    fun aNewPinTakesTheOldOneAway() = runTest {
        val world = GamesWorld(this)
        world.show(game("a", """"pinned":true"""))
        world.show(game("b"))
        world.server.on("PUT games/b/pin") { data("""{"pinned":true}""") }
        world.games.setPinned("b", true).ok()
        assertEquals(listOf(false, true), listOf("a", "b").map { world.games.peek(it)?.pinned })
        world.server.on("PUT games/a/pin") { refusal(500, "internal_error") }
        assertIs<AppResult.Failure<*>>(world.games.setPinned("a", true))
        assertEquals(listOf(false, true), listOf("a", "b").map { world.games.peek(it)?.pinned })
    }

    @Test
    fun playsOfGuestsAndLinksAreNotCounted() = runTest {
        val guest = GamesWorld(this, member = null)
        guest.games.countPlay("reef", 1).ok()
        val world = GamesWorld(this)
        world.games.countPlay(link, 1).ok()
        assertTrue(guest.server.calls.isEmpty() && world.server.calls.isEmpty())
        world.server.on("PUT games/reef/played") { data("""{"played":true}""") }
        world.games.countPlay("reef", 3).ok()
        assertEquals(
            """{"version":3}""",
            world.server.calls
                .single()
                .body
                .toString(),
        )
        assertEquals(
            listOf("reef"),
            world.library.justPlayed.value
                .toList(),
        )
    }

    @Test
    fun aReportNamesWhatItIsAbout() = runTest {
        val world = GamesWorld(this)
        world.server.on("POST games/reef/reports") { data("""{"ok":true}""") }
        world.games.report(GameReportTarget.Page("reef"), " spam ").ok()
        world.games.report(GameReportTarget.Comment("reef", "12"), "x".repeat(600)).ok()
        world.games.report(GameReportTarget.Room("reef", "000045a4212cf8547bce"), "name").ok()
        assertIs<AppResult.Failure<*>>(world.games.report(GameReportTarget.Page("reef"), "  "))
        val sent = world.server.calls.map { checkNotNull(it.body) }
        assertEquals("""{"reason":"spam"}""", sent[0].toString())
        assertEquals("12", sent[1]["comment_id"].toString())
        assertEquals(500, JsonRow(sent[1]).string("reason")?.length)
        assertEquals("000045a4212cf8547bce", JsonRow(sent[2]).string("room_id"))
    }

    @Test
    fun aNewReleaseIsToldToAnOpenGame() = runTest {
        val world = GamesWorld(this)
        var connections = 0
        world.server.on("GET games/reef/updates") {
            connections++
            when (connections) {
                1 -> Reply("event: release\ndata: {\"version\":3}\n\n: alive\n\ndata: {broken\n\n", type = "text/event-stream")
                2 -> refusal(429, "rate_limited", retryAfter = 90)
                else -> Reply("data: {\"version\":4,\"reloadAt\":1766657000000}\n\n", type = "text/event-stream")
            }
        }
        val notices = mutableListOf<ReleaseNotice>()
        val open = backgroundScope.launch { world.games.releases("reef").collect { notices += it } }
        wait(31_000)
        assertEquals(listOf(ReleaseNotice(3, null)), notices)
        assertEquals(2, connections)
        wait(60_000)
        assertEquals(2, connections)
        wait(31_000)
        assertEquals(ReleaseNotice(4, 1766657000000), notices.last())
        open.cancel()
    }

    @Test
    fun moreGamesComeFromTheCreatorFirst() = runTest {
        val world = GamesWorld(this)
        world.server.on("GET games") { if (it.query["creator"] == "studio") rows(row("a"), row("b")) else rows(row("a"), row("z")) }
        val more = world.games.moreLike(game("a"))
        assertTrue(more.isFromCreator)
        assertEquals(listOf("b"), more.games.map { it.id })
        world.server.on("GET games") { if (it.query["creator"] == "studio") rows(row("a")) else rows(row("a"), row("z")) }
        val others = world.games.moreLike(game("a"))
        assertEquals(false to listOf("z"), others.isFromCreator to others.games.map { it.id })
    }

    @Test
    fun theNextAccountSeesNothingOfTheLastOne() = runTest {
        val world = GamesWorld(this)
        world.show(game("a", """"saved":true"""))
        runCurrent()
        world.signIn("8")
        runCurrent()
        assertNull(world.games.peek("a"))
    }

    @Test
    fun aGuestWhoSignsInKeepsTheScreenAndLearnsMore() = runTest {
        val world = GamesWorld(this, member = null)
        world.server.on("GET games") { rows(row("a", if (world.me.value == null) "" else "\"saved\":true"), row("b")) }
        world.server.on("GET games/a") { data(row("a", if (world.me.value == null) "" else "\"saved\":true")) }
        val seen = mutableListOf<LoadState<Game>>()
        backgroundScope.launch { world.games.card("a").collect { seen += it } }
        wait(1_000)
        assertNull(seen.last().value?.saved)
        world.signIn("7")
        wait(1_000)
        assertEquals(true, seen.last().value?.saved)
        assertTrue(seen.dropWhile { it !is LoadState.Loaded }.all { it is LoadState.Loaded })
    }

    @Test
    fun whatEverybodySeesIsTheSameGame() = runTest {
        val world = GamesWorld(this)
        val list = listOf(world.show(game("a")), world.show(game("b")))
        val seen = mutableListOf<List<Int?>>()
        backgroundScope.launch { world.games.observeAll(list).collect { games -> seen += games.map { it.plays } } }
        runCurrent()
        world.show(game("b", """"plays":5"""))
        runCurrent()
        world.show(game("other"))
        runCurrent()
        assertEquals(listOf(listOf(null, null), listOf(null, 5)), seen)
    }
}
