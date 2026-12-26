package me.onvo.feature.player.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.feature.player.TestPreferences
import me.onvo.feature.player.session.PlayerPanel

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerChromeTest {
    private val preferences = TestPreferences()

    private fun TestScope.chrome(startsCollapsed: Boolean = false) = PlayerChrome(preferences, backgroundScope, startsCollapsed)

    @Test
    fun `the controls go quiet after a while and wake with a touch`() = runTest {
        val chrome = chrome()
        chrome.wake()
        advanceTimeBy(3_900)
        assertFalse(chrome.state.value.isFaded)
        chrome.wake()
        advanceTimeBy(3_900)
        assertFalse(chrome.state.value.isFaded, "every touch starts the wait again")
        advanceTimeBy(200)
        assertTrue(chrome.state.value.isFaded)
        chrome.wake()
        assertFalse(chrome.state.value.isFaded)
    }

    @Test
    fun `choices about the controls last longer than the game`() = runTest {
        chrome().apply {
            move(PlayerCorner.BottomRight)
            setFloatingChat(false)
            setPushToTalk(true)
        }
        val next = chrome().state.value
        assertEquals(PlayerCorner.BottomRight, next.corner)
        assertFalse(next.showsFloatingChat)
        assertTrue(next.isPushToTalk)
    }

    @Test
    fun `quick replies leave with the controls`() = runTest {
        val chrome = chrome()
        chrome.setQuickReplies(true)
        advanceTimeBy(4_100)
        runCurrent()
        assertFalse(chrome.state.value.showsQuickReplies)
    }

    @Test
    fun `only the sheet of the back gesture lets the next one leave`() = runTest {
        val chrome = chrome()
        chrome.openedByBack()
        chrome.panelChanged(null, PlayerPanel.Settings)
        assertTrue(chrome.state.value.isOpenedByBack)
        chrome.panelChanged(PlayerPanel.Settings, PlayerPanel.Room)
        assertFalse(chrome.state.value.isOpenedByBack, "the player looks at something else now")
        chrome.panelChanged(PlayerPanel.Room, PlayerPanel.Profile("ben"))
        assertEquals(PlayerPanel.Room, chrome.state.value.back)
    }

    @Test
    fun `the hint about voice comes once on a device`() = runTest {
        assertTrue(chrome().takeVoiceHint())
        assertFalse(chrome().takeVoiceHint())
    }
}
