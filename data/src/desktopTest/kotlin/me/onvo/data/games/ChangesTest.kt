package me.onvo.data.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.games.GameViewer

/** Saves and votes: shown at once, sent once, taken back when they are refused. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChangesTest {
    private val votes = """"rating_distribution":[1,0,0,0,1],"rating_count":2,"rating_average":3"""

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun quickTapsBecomeOneRequest() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef", """"saved":false"""))
        world.server.on("PUT games/reef/library") { data("""{"saved":true}""") }
        val taps =
            listOf(true, false, true).map { isOn ->
                async { world.library.setSaved(game, isOn) }.also {
                    runCurrent()
                    assertEquals(isOn, world.games.peek("reef")?.saved)
                    wait(100)
                }
            }
        taps.forEach { it.await().ok() }
        assertEquals(
            """{"saved":true}""",
            world.server.calls
                .single()
                .body
                .toString(),
        )
        assertEquals(1, world.library.storedChanges.value)
    }

    @Test
    fun goingBackToWhatTheServerHasSendsNothing() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef", """"saved":false"""))
        launch { world.library.setSaved(game, true).ok() }
        wait(100)
        world.library.setSaved(game, false).ok()
        assertTrue(world.server.calls.isEmpty())
    }

    @Test
    fun aRefusedSaveGoesBack() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef", """"saved":false"""))
        world.server.on("PUT games/reef/library") { refusal(429, "rate_limited") }
        assertIs<AppResult.Failure<*>>(world.library.setSaved(game, true))
        assertEquals(false, world.games.peek("reef")?.saved)
        assertEquals(false, world.library.savedChanges.value["reef"])
    }

    @Test
    fun leavingTheScreenDoesNotLoseTheSave() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef", """"saved":false"""))
        world.server.on("PUT games/reef/library") { data("""{"saved":true}""") }
        val screen = launch { world.library.setSaved(game, true) }
        wait(50)
        screen.cancel()
        wait(2_000)
        assertEquals(1, world.server.calls.size)
        assertEquals(true, world.games.peek("reef")?.saved)
        // And the server can still change it later.
        wait(10_000)
        world.show(game("reef", """"saved":false"""))
        assertEquals(false, world.games.peek("reef")?.saved)
    }

    @Test
    fun anAnswerFromBeforeTheTapDoesNotUndoIt() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef", """"saved":false"""))
        world.server.on("GET games/reef") { data(row("reef", """"saved":false,"plays":8"""), takes = 900) }
        world.server.on("PUT games/reef/library") { data("""{"saved":true}""") }
        launch { world.games.load("reef") }
        wait(10)
        world.library.setSaved(game, true).ok()
        wait(2_000)
        assertEquals(true to 8, world.games.peek("reef")?.let { it.saved to it.plays })
        // Much later the server is right again, for example after a change on another device.
        wait(10_000)
        world.games.load("reef").ok()
        assertEquals(false, world.games.peek("reef")?.saved)
    }

    @Test
    fun aVoteMovesTheAverageAndTheBars() = runTest {
        val world = GamesWorld(this)
        world.show(game("reef", votes))
        world.server.on("PUT games/reef/rating") { data("""{"stars":5}""") }
        val vote = async { world.ratings.rate("reef", 5) }
        runCurrent()
        assertEquals(3.7, world.games.peek("reef")?.ratingAverage)
        assertEquals(
            listOf(2, 0, 0, 0, 1),
            world.games
                .peek("reef")
                ?.ratingDistribution
                ?.toList(),
        )
        vote.await().ok()
        world.ratings.rate("reef", 4).ok()
        assertEquals(
            listOf(1, 1, 0, 0, 1),
            world.games
                .peek("reef")
                ?.ratingDistribution
                ?.toList(),
        )
        world.ratings.rate("reef", null).ok()
        assertEquals(2, world.games.peek("reef")?.ratingCount)
        // The server has to see the null.
        assertEquals(
            """{"stars":null}""",
            world.server.calls
                .last()
                .body
                .toString(),
        )
    }

    @Test
    fun aRefusedVoteGoesBackAndTellsWhoseGameItIs() = runTest {
        val world = GamesWorld(this)
        world.show(game("reef", votes))
        world.server.on("PUT games/reef/rating") { refusal(403, "forbidden") }
        assertIs<AppResult.Failure<*>>(world.ratings.rate("reef", 5))
        assertEquals(3.0, world.games.peek("reef")?.ratingAverage)
        assertEquals(GameViewer(rating = null, isCreator = true), world.book.viewer("reef"))
    }

    @Test
    fun theCreatorIsKnownFromTheCard() = runTest {
        val world = GamesWorld(this, member = "53")
        world.show(game("reef"))
        val seen = mutableListOf<GameViewer?>()
        backgroundScope.launch { world.ratings.observe("reef").collect { seen += it } }
        runCurrent()
        assertEquals(true, seen.last()?.isCreator)
        world.signIn(null)
        runCurrent()
        assertNull(seen.last())
    }

    @Test
    fun aSignOutSendsNothingOfTheLastPerson() = runTest {
        val world = GamesWorld(this)
        val game = world.show(game("reef"))
        world.server.on("PUT games/reef/library") { data("""{"saved":true}""") }
        val tap = async { world.library.setSaved(game, true) }
        wait(100)
        world.all.clearSession()
        assertIs<AppResult.Failure<*>>(tap.await())
        wait(2_000)
        assertTrue(world.server.calls.isEmpty())
        assertTrue(
            world.library.savedChanges.value
                .isEmpty(),
        )
    }
}
