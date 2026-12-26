package me.onvo.feature.membership

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.LinkCardStyle
import me.onvo.feature.membership.link.LinkCardEffect
import me.onvo.feature.membership.link.LinkCardIntent
import me.onvo.feature.membership.link.LinkCardViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class LinkCardViewModelTest {
    @BeforeTest
    fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private val membership = FakeMembership(plus)
    private val preferences = FakePreferences(AccountPreferences(card = LinkCardStyle("#aabbcc", "Ask me")))

    private fun model() = LinkCardViewModel(preferences, membership, FakeSession())

    @Test
    fun `the colour goes back unchanged`() = runTest {
        val model = model()
        assertEquals("Ask me", model.state.value.tagline)
        assertFalse(model.state.value.canSave)
        model.onIntent(LinkCardIntent.Type("  Hello\nthere "))
        model.onIntent(LinkCardIntent.Save)
        assertEquals(listOf<LinkCardStyle?>(LinkCardStyle("#aabbcc", "Hello there")), preferences.cards)
        assertEquals(LinkCardEffect.Saved, model.effects.first())
        assertFalse(model.state.value.hasChanges)
    }

    @Test
    fun `a colour the server would refuse is left out`() {
        preferences.saved = AccountPreferences(card = LinkCardStyle("blue", null))
        val model = model()
        model.onIntent(LinkCardIntent.Type("Hi"))
        model.onIntent(LinkCardIntent.Save)
        assertEquals(LinkCardStyle(null, "Hi"), preferences.cards.single())
    }

    @Test
    fun `a line that is too long can not be saved`() {
        val model = model()
        model.onIntent(LinkCardIntent.Type("x".repeat(81)))
        assertFalse(model.state.value.canSave)
        model.onIntent(LinkCardIntent.Type("x".repeat(80)))
        assertTrue(model.state.value.canSave)
        // An emoji counts twice, as on the server.
        model.onIntent(LinkCardIntent.Type("x".repeat(79) + "😀"))
        assertFalse(model.state.value.canSave)
    }

    @Test
    fun `closing asks before a draft is lost`() = runTest {
        val model = model()
        model.onIntent(LinkCardIntent.Type("Draft"))
        model.onIntent(LinkCardIntent.Close)
        assertTrue(model.state.value.asksToDiscard)
        model.onIntent(LinkCardIntent.Discard(false))
        assertEquals("Draft", model.state.value.tagline)
        model.onIntent(LinkCardIntent.Close)
        model.onIntent(LinkCardIntent.Discard(true))
        assertEquals(LinkCardEffect.Close, model.effects.first())
    }

    @Test
    fun `a failed save keeps the draft and looks at the plan`() = runTest {
        val model = model()
        preferences.answer = failure(403)
        membership.answer = AppResult.Success(free)
        model.onIntent(LinkCardIntent.Type("Draft"))
        model.onIntent(LinkCardIntent.Save)
        assertEquals(LinkCardEffect.Failed, model.effects.first())
        assertEquals("Draft", model.state.value.tagline)
        assertFalse(model.state.value.hasPlus)
    }

    @Test
    fun `without a plan the card shows the bio and nothing can be typed over it`() {
        membership.status.value = LoadState.Loaded(free)
        val model = model()
        assertFalse(model.state.value.hasPlus)
        assertEquals("I draw small worlds.", model.state.value.line)
        assertFalse(model.state.value.hasChanges)
    }

    @Test
    fun `resetting removes the whole card`() {
        val model = model()
        model.onIntent(LinkCardIntent.Reset)
        assertNull(preferences.cards.single())
        assertEquals("", model.state.value.tagline)
    }
}
