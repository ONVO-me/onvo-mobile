package me.onvo.feature.agents

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentAccess.Channel
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLife
import me.onvo.domain.agents.AgentType
import me.onvo.domain.games.GameID
import me.onvo.feature.agents.state.AgentChoice
import me.onvo.feature.agents.state.AgentChoice.Kind
import me.onvo.feature.agents.state.AgentLimits
import me.onvo.feature.agents.state.AgentLimits.Preset
import me.onvo.feature.agents.state.AgentLimits.Problem
import me.onvo.feature.agents.state.AgentLimits.Target
import me.onvo.feature.agents.state.AgentSummary

class AgentRulesTest {
    @Test
    fun shortChoices() {
        val full = AgentChoice()
        assertEquals(AgentConsent.Full(), full.consent(null))
        assertEquals(AgentConsent.Full(86_400), full.copy(life = AgentLife.Day).consent(null))
        assertNull(AgentChoice(kind = null).consent(catalog), "Nobody chose yet")
        assertNull(AgentChoice(Kind.Game).consent(catalog), "A game has to be chosen")
        assertEquals(
            AgentConsent.Custom(listOf("games:read", "games:edit", "games:images", "games:stage"), "reef-relay", 86_400),
            AgentChoice(Kind.Game, "reef-relay", life = AgentLife.Day).consent(catalog),
        )
        assertEquals(AgentConsent.Custom(listOf("profiles:read")), AgentChoice(Kind.Read).consent(catalog))
        assertNull(AgentChoice(Kind.Read).consent(null), "Without the list nothing can be limited")
        assertNull(AgentChoice(Kind.Custom).consent(catalog))
    }

    private fun offered(target: Target) = AgentLimits.of(target, catalog).offered(catalog)

    @Test
    fun offeredPermissions() {
        val account = offered(Target.Account).map { it.id }.toSet()
        assertTrue(account.containsAll(listOf("profiles:read", "dms:send", "library:read")))
        assertFalse("games:stage" in account)
        assertFalse("games:read" in account)
        val mine = offered(Target.Mine("a")).map { it.id }.toSet()
        assertTrue("games:publish" in mine)
        assertFalse("games:register" in mine)
        assertFalse("profiles:read" in mine)
        assertTrue(offered(Target.New("a")).any { it.id == "games:register" })
        val solo = offered(Target.Published("a", isOnline = false))
        assertTrue(solo.all { it.player })
        assertFalse(solo.any { it.category == "rooms" })
        assertTrue(offered(Target.Published("a", isOnline = true)).any { it.category == "rooms" })
    }

    @Test
    fun sensitivePermissionsAreConfirmedEveryTime() {
        var limits = AgentLimits.of(Target.Mine("reef-relay"), catalog)
        assertEquals(Preset.Build, limits.preset(catalog))
        assertNull(limits.problem(catalog))
        limits = limits.toggle("games:publish")
        assertNull(limits.preset(catalog))
        assertEquals(Problem.Unconfirmed, limits.problem(catalog))
        limits = limits.copy(isConfirmed = true)
        assertNull(limits.problem(catalog))
        limits = limits.toggle("games:unpublish")
        assertEquals(Problem.Unconfirmed, limits.problem(catalog))
        assertFalse(limits.copy(isConfirmed = true).apply(Preset.Release, catalog).isConfirmed)
    }

    @Test
    fun projects() {
        var limits = AgentLimits.of(Target.Mine(), catalog)
        assertEquals(Problem.NoGame, limits.problem(catalog))
        limits = limits.aim(Target.New("Bad ID"), catalog)
        assertEquals(Problem.Id, limits.problem(catalog))
        limits = limits.aim(Target.New("library"), catalog)
        assertEquals(Problem.Id, limits.problem(catalog))
        limits = limits.aim(Target.New("reef"), catalog)
        assertEquals(Problem.IdExists, limits.problem(catalog, setOf("reef")))
        assertNull(limits.problem(catalog))
        assertFalse(limits.needsRegistration)
        limits = limits.toggle("games:register")
        assertTrue(limits.needsRegistration)
        limits = limits.scopes.fold(limits) { left, scope -> left.toggle(scope) }
        assertEquals(Problem.NoScope, limits.problem(catalog))
        assertEquals("game-000000ab", AgentLimits.newId(0xAB))
        assertEquals("game-ffffffff", AgentLimits.newId(-1))
        assertTrue(GameID.isValid(AgentLimits.newId()))
    }

    @Test
    fun gameLinks() {
        assertEquals("mosslight", AgentLimits.gameIn("mosslight"))
        assertEquals("mosslight", AgentLimits.gameIn(" https://onvo.me/games/mosslight?x=1 "))
        assertEquals("mosslight", AgentLimits.gameIn("onvo.me/games/mosslight"))
        assertEquals("mosslight", AgentLimits.gameIn("https://onvo.me/game/mosslight"))
        assertEquals("mosslight", AgentLimits.gameIn("https://onvo.me/g/mosslight"))
        for (other in listOf(
            "https://onvo.me/games/mine",
            "https://onvo.me/g/mine",
            "https://onvo.me/g/mosslight/i/0123456789abcdef0123456789abcdef",
            "mine",
            "https://example.com/games/mosslight",
            "https://onvo.me/maya",
            "",
        )) {
            assertNull(AgentLimits.gameIn(other), other)
        }
    }

    @Test
    fun searchAndGroups() {
        val limits = AgentLimits.of(Target.Mine("a"), catalog)
        assertEquals("games", limits.groups(catalog, "", "en").first().category)
        assertTrue(limits.groups(catalog, "نشر", "ar").isNotEmpty())
        assertTrue(limits.groups(catalog, "games_list", "en").isNotEmpty())
        assertTrue(limits.groups(catalog, "zzz", "en").isEmpty())
    }

    @Test
    fun summaries() {
        fun summary(agent: AgentAccess) = AgentSummary.of(agent, catalog, start)

        val key = summary(key("1").copy(createdAt = start - 600.seconds))
        assertEquals(AgentSummary.Title.Agent, key.title)
        val selected = summary(key("2").copy(label = "Claude", agentType = AgentType.Claude))
        assertEquals(AgentSummary.Title.Name("Claude"), selected.title)
        assertEquals(AgentSummary.Mark.Claude, selected.mark)
        assertEquals(AgentSummary.Access.Full, key.access)
        assertEquals(AgentSummary.Activity.Created(start - 600.seconds), key.activity)

        val link =
            AgentAccess("1", "Agent key", scopes = listOf("profiles:read"), channel = Channel.Pair, pendingUntil = start + 60.seconds)
        assertEquals(AgentSummary.Title.Waiting, summary(link).title)
        assertEquals(AgentSummary.Access.Read, summary(link).access)
        assertEquals(AgentSummary.Activity.LinkExpires(start + 60.seconds), summary(link).activity)
        assertEquals(AgentSummary.Title.Unused, summary(link.copy(pendingUntil = start - 1.seconds)).title)

        val oauth = AgentAccess("1", "Claude", "reef", listOf("games:read"), channel = Channel.OAuth, lastUsedAt = start - 20.seconds)
        assertEquals(AgentSummary.Title.Name("Claude"), summary(oauth).title)
        assertEquals(AgentSummary.Mark.Claude, summary(oauth).mark)
        assertEquals(AgentSummary.Access.Game("reef"), summary(oauth).access)
        assertEquals(AgentSummary.Activity.JustNow, summary(oauth).activity)

        val ended = AgentAccess("1", "Claude", scopes = listOf("future:scope"), channel = Channel.OAuth, sessionEnded = true)
        assertEquals(AgentSummary.Activity.Disconnected, summary(ended).activity)
        assertEquals(AgentSummary.Access.Limited, summary(ended).access)
        assertEquals(AgentSummary.Mark.Plug, AgentSummary.Mark.of("Claude Unofficial"))
    }

    @Test
    fun consentKeepsTheOrderOfTheList() {
        val limits = AgentLimits.of(Target.New("reef"), catalog)
        val consent = assertNotNull(limits.consent(catalog) as? AgentConsent.Custom)
        assertEquals(listOf("games:read", "games:register", "games:edit", "games:images", "games:stage"), consent.scopes)
        assertEquals("reef", consent.game)
    }
}
