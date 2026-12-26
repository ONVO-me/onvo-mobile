package me.onvo.feature.extras.browser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebRulesTest {
    @Test
    fun `secure pages open and others are asked for a secure one`() {
        assertEquals(WebDecision.Load("https://example.com/a?b=1#c"), WebRules.decide(" https://example.com/a?b=1#c "))
        assertEquals(WebDecision.Load("https://example.com/a"), WebRules.decide("http://example.com/a"))
        assertEquals(WebDecision.Load("https://example.com"), WebRules.decide("HTTP://example.com"))
    }

    @Test
    fun `nothing else opens`() {
        for (address in listOf(
            "javascript:alert(1)",
            "file:///data/data/me.onvo/shared_prefs/a.xml",
            "content://me.onvo.shared/a",
            "intent://scan/#Intent;scheme=zxing;end",
            "data:text/html,<b>a</b>",
            "about:blank",
            "onvo://games/1",
            "market://details?id=a",
            "https://bank.example@evil.example/",
            "http://example.com:8080/",
            "https:///",
            "example.com",
            "",
        )) {
            assertEquals(WebDecision.Refuse, WebRules.decide(address), address)
        }
    }

    @Test
    fun `mail and phone need a tap`() {
        assertEquals(WebDecision.Outside("mailto:hi@example.com"), WebRules.decide("mailto:hi@example.com"))
        assertEquals(WebDecision.Refuse, WebRules.decide("mailto:hi@example.com", hasGesture = false))
        assertEquals(WebDecision.Refuse, WebRules.decide("tel:123", hasGesture = false))
    }

    @Test
    fun `a refused address never gets a web view`() {
        val state = WebPageState("javascript:alert(1)")
        assertNull(state.start)
        assertEquals(WebProblem.Refused, state.problem)
        state.retry()
        assertEquals(0, state.generation)
    }

    @Test
    fun `a page that crashed starts anew`() {
        val state = WebPageState("https://www.Example.com/a")
        assertEquals("example.com", state.host)
        state.problem = WebProblem.Crashed
        state.retry()
        assertEquals(1, state.generation)
        assertNull(state.problem)
    }
}
