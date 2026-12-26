package me.onvo.domain.build

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import me.onvo.domain.agents.AgentAccess

class GamePlanTest {
    private val words =
        GamePlan.Words(mapOf(GamePlan.Topic.Goal to "Goal", GamePlan.Topic.Progress to "Progress"), "Fresh", "Saved", "Players", "Guests", "Account")

    @Test
    fun theBriefLeavesOutWhatHasNoAnswer() {
        val plan =
            GamePlan(idea = " Fold a boat ", title = "Boats", capacity = 4)
                .with(GamePlan.Topic.Goal, "Reach the sea")
                .with(GamePlan.Topic.Progress, "Best time")
        assertEquals("Boats\n\nFold a boat\n\nGoal\nReach the sea\n\nProgress\nBest time\n\nPlayers · 4\n\nGuests", plan.brief(words))
        val fresh = plan.copy(saves = GamePlan.Saves.Fresh).brief(words)
        assertFalse("Best time" in fresh)
        assertTrue("Fresh" in fresh)
    }

    @Test
    fun theIdIsChosenOnce() {
        val claimed = GamePlan(title = "Boats").claimed()
        assertEquals(claimed, claimed.claimed())
        assertTrue(GamePlan().isEmpty)
        assertFalse(GamePlan().hasIdea)
    }

    @Test
    fun aListingFitsTheServer() {
        val listing = GamePlan(idea = "x".repeat(2000), title = "  ", capacity = 1).listing("Untitled", "ar")
        assertEquals("Untitled", listing.title)
        assertEquals(1000, listing.description.length)
        assertFalse(listing.online)
        assertEquals("ar", listing.defaultLocale)
        assertEquals("a".repeat(3), ("a".repeat(3) + "\uD83D\uDE00").trimmedTo(4), "half a character is worse than none")
    }

    @Test
    fun anAgentGetsOneGameAndNoRelease() {
        val new = AgentBriefing("boats", isRegistered = false, text = "Go")
        val scopes = new.scopes(emptyList())
        assertTrue("games:register" in scopes)
        assertFalse(scopes.any { "publish" in it })
        assertFalse("games:register" in new.copy(isRegistered = true).scopes(emptyList()))
        val now = Instant.fromEpochSeconds(1_800_000_000)
        val access = AgentAccess("1", "A", gameId = "boats", scopes = scopes, channel = AgentAccess.Channel.Key)
        assertTrue(new.canBuild(access, now))
        assertFalse(new.canBuild(access.copy(gameId = "other"), now))
        assertFalse(new.canBuild(access.copy(scopes = listOf("games:stage")), now))
        assertTrue(new.canBuild(access.copy(gameId = null, scopes = emptyList(), accountWide = true), now))
    }
}
