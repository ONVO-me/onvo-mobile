package me.onvo.domain.agents

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AgentsTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val key =
        AgentAccess(
            "1",
            "Claude",
            gameId = "reef-relay",
            scopes = listOf("games:read"),
            expiresAt = now + 1.days,
            channel = AgentAccess.Channel.Key,
        )

    @Test
    fun aConnectionEnds() {
        assertTrue(key.isConnected(now))
        assertTrue(key.copy(expiresAt = null).isConnected(now))
        assertFalse(key.isConnected(now + 1.days))
        assertFalse(key.copy(sessionEnded = true).isConnected(now))
        val link = key.copy(channel = AgentAccess.Channel.Pair, pendingUntil = now + 10.minutes)
        assertFalse(link.isConnected(now))
        assertTrue(link.isPending(now))
        assertFalse(link.isPending(now + 10.minutes))
    }

    @Test
    fun aNewLinkNeverHasMoreThanTheOldOne() {
        assertEquals(AgentConsent.Custom(listOf("games:read"), "reef-relay", 86_400), key.renewedConsent(now))
        assertEquals(AgentConsent.Full(60), key.copy(accountWide = true, expiresAt = now + 1.seconds).renewedConsent(now))
        assertEquals(AgentConsent.Full(null), key.copy(accountWide = true, expiresAt = null).renewedConsent(now))
    }

    @Test
    fun onlyKnownPlacesAreOpened() {
        assertTrue(AgentReturn.canOpen("https://claude.ai/callback?code=1"))
        assertTrue(AgentReturn.canOpen("https://chatgpt.com"))
        for (bad in listOf(
            "http://claude.ai/",
            "https://claude.ai.evil.example/",
            "https://claude.ai@evil.example/",
            "https://claude.ai:8443/",
            "https://evil.example\\@claude.ai/",
            "javascript:alert(1)//https://claude.ai",
        )) {
            assertFalse(AgentReturn.canOpen(bad), bad)
        }
    }

    @Test
    fun theMessageHoldsTheLinkAndHidesIt() {
        val message = AgentMessage.of(AgentLink("1", "https://api.test/v3/mcp/pair#ticket", null), now)
        assertTrue("https://api.test/v3/mcp/pair#ticket" in message.text)
        assertEquals(now + 10.minutes, message.until)
        assertFalse("ticket" in message.toString())
    }
}
