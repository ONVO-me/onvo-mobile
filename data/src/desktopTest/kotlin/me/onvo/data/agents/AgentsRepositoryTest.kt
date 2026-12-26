package me.onvo.data.agents

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import me.onvo.core.state.value
import me.onvo.data.account.FakeServer
import me.onvo.data.account.data
import me.onvo.data.account.failed
import me.onvo.data.account.fixture
import me.onvo.data.account.ok
import me.onvo.data.account.refusal
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentType

@OptIn(ExperimentalCoroutinesApi::class)
class AgentsRepositoryTest {
    private fun TestScope.agents(server: FakeServer) = AgentsRepositoryImpl(server.api, backgroundScope) { "https://api.test/v3/" }

    @Test
    fun connectionsAreRead() = runTest {
        val server = FakeServer(this).apply { on("GET mcp/tokens", fixture("agents/connections-pending")) }
        val agents = agents(server)
        val link = agents.load().ok().single()
        assertEquals(AgentAccess.Channel.Pair, link.channel)
        assertTrue(link.pendingUntil != null)
        assertEquals(listOf(link), agents.connections.value.value)
        server.on("GET mcp/tokens", data("""[{"id":"7","label":"Claude","channel":"key","agent_type":"claude"}]"""))
        val connected = agents.load().ok().single()
        assertEquals(AgentType.Claude, connected.agentType)
        server.on("GET mcp/tokens", fixture("agents/connections-by-game"))
        agents.connections("reef-relay").ok()
        assertEquals("reef-relay", server.calls.last().query["game"])
    }

    @Test
    fun permissionsAreAskedForOnce() = runTest {
        val server = FakeServer(this).apply { on("GET permissions", fixture("agents/permissions")) }
        val agents = agents(server)
        val offered = agents.permissions().ok()
        agents.permissions().ok()
        assertEquals(1, server.calls.size)
        assertTrue("games:stage" in offered.building)
        assertFalse("games:register" in offered.building)
        assertTrue(offered.permissions.all { it.binding != null && it.title.ar.isNotEmpty() })
        assertTrue(offered.reading.isNotEmpty())
    }

    @Test
    fun aLinkCarriesItsTicketBehindTheHash() = runTest {
        val server =
            FakeServer(this).apply {
                on("POST mcp/links", data("""{"id":"9","ticket":"secret","pending_until":"2026-12-24T22:04:22.547Z"}"""))
                on("GET mcp/tokens", fixture("agents/connections-pending"))
            }
        val agents = agents(server)
        val link = agents.createLink(AgentConsent.Custom(listOf("games:read"), "reef-relay", 3600), replacing = "8").ok()
        assertEquals("https://api.test/v3/mcp/pair#secret", link.url)
        val call = server.sent("POST mcp/links").single()
        assertEquals("8", call.query["replace_pending"])
        assertEquals("""{"access":"custom","scopes":["games:read"],"game_id":"reef-relay","expires_in":3600}""", call.text)
        agents.createLink(AgentConsent.Full(), agentType = AgentType.Gemini).ok()
        assertEquals("gemini", server.sent("POST mcp/links").last().query["agent_type"])
        assertEquals("""{"access":"full"}""", server.bodies("POST mcp/links").last())
        assertFalse("secret" in link.toString())
        assertEquals("https://api.test/v3/mcp", agents.mcpUrl)
    }

    @Test
    fun anUnusedLinkIsRemovedOnlyWhileItIsUnused() = runTest {
        val server = FakeServer(this).apply { on("GET mcp/tokens", fixture("agents/connections")) }
        val agents = agents(server)
        val id =
            agents
                .load()
                .ok()
                .single()
                .id
        agents.revoke(id, onlyPending = true).ok()
        assertEquals("1", server.sent("DELETE mcp/tokens/$id").single().query["pending"])
        assertEquals(
            1,
            agents.connections.value.value
                ?.size,
            "the server says that it is still there",
        )
        server.on("DELETE mcp/tokens/$id", refusal(500))
        agents.revoke(id).failed()
        assertEquals(
            1,
            agents.connections.value.value
                ?.size,
        )
        server.forget("DELETE mcp/tokens/$id")
        agents.revoke(id).ok()
        assertEquals(emptyList(), agents.connections.value.value)
    }

    @Test
    fun anAppAsks() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET mcp/requests/r1", data("""{"name":"Claude","destination":"claude.ai","local":false}"""))
                on("POST mcp/requests/r1", data("""{"redirect":"https://claude.ai/callback"}"""))
            }
        val agents = agents(server)
        assertEquals("claude.ai", agents.request("r1").ok().destination)
        assertEquals("https://claude.ai/callback", agents.answer("r1", AgentConsent.Full(60)).ok())
        agents.answer("r1", null).ok()
        assertEquals(
            listOf<String?>("""{"allow":true,"consent":{"access":"full","expires_in":60}}""", """{"allow":false}"""),
            server.bodies("POST mcp/requests/r1"),
        )
    }
}
