package me.onvo.feature.chat.composer

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.domain.chats.ChatDraft
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.games.GameRef
import me.onvo.feature.chat.FakeOutbox
import me.onvo.feature.chat.ME
import me.onvo.feature.chat.line
import me.onvo.feature.chat.message

@OptIn(ExperimentalCoroutinesApi::class)
class ComposerTest {
    private val chat = ChatID.Direct("p-2")
    private val outbox = FakeOutbox()
    private val game = GameRef("abcdefghijkl", title = "Rally Bay")
    private val quote = message("7").quote(null)

    private fun TestScope.composer() = Composer(chat, outbox, backgroundScope, SITE) { game }

    private fun Composer.type(text: String) {
        field.setTextAndPlaceCursorAtEnd(text)
        changed()
    }

    private val draft get() = outbox.state.value.drafts[chat]

    @Test
    fun theLastDraftComesBackAndNewWordsAreKept() = runTest {
        outbox.setDraft(chat, ChatDraft("Half a se", reply = quote))
        val composer = composer()
        composer.restore()
        assertEquals("Half a se", composer.text)
        assertEquals(quote, composer.state.value.reply)

        composer.type("Half a sentence")
        assertEquals("Half a se", draft?.text)
        advanceTimeBy(600)
        assertEquals("Half a sentence", draft?.text)
    }

    @Test
    fun aDraftNeverReplacesWhatSomebodyTypedFirst() = runTest {
        outbox.setDraft(chat, ChatDraft("Old"))
        val composer = composer()
        composer.type("New")
        composer.restore()
        assertEquals("New", composer.text)
    }

    @Test
    fun anEditSetsTheDraftAside() = runTest {
        val composer = composer()
        composer.type("Unfinished")
        composer.attach(game)
        val own = line(message("1", from = ME, body = "Helo"))
        composer.edit(own)
        assertEquals("Helo", composer.text)
        assertNull(composer.state.value.game)
        // Leaving now keeps the draft and not the edit.
        composer.flush()
        assertEquals("Unfinished", draft?.text)

        composer.type("Hello")
        val edit = composer.takeEdit()
        assertEquals("Hello", edit?.text)
        assertEquals("Unfinished", composer.text)
        assertEquals(game, composer.state.value.game)
    }

    @Test
    fun anEditWithoutAChangeEndsQuietlyAndAnEmptyOneGoesOn() = runTest {
        val composer = composer()
        composer.edit(line(message("1", from = ME, body = "Hello")))
        composer.type("  ")
        assertNull(composer.takeEdit())
        assertTrue(composer.state.value.isEditing)
        composer.type("Hello ")
        assertNull(composer.takeEdit())
        assertFalse(composer.state.value.isEditing)
    }

    @Test
    fun sendingEmptiesTheFieldAndTheDraft() = runTest {
        val composer = composer()
        assertNull(composer.take())
        composer.type("Hi")
        composer.answer(quote)
        assertEquals(ChatDraft("Hi", quote, null), composer.take())
        assertEquals("", composer.text)
        assertNull(composer.state.value.reply)
        advanceUntilIdle()
        assertNull(draft)
    }

    @Test
    fun aGameGoesOutWithoutWords() = runTest {
        val composer = composer()
        composer.attach(game)
        assertTrue(composer.state.value.canSend)
        assertEquals(game, composer.take()?.game)
    }

    @Test
    fun aMessageThatFailedGoesAboveWhatWasWrittenSince() = runTest {
        val composer = composer()
        composer.type("and this")
        composer.takeBack(OutboxMessage.to(chat, "First this", reply = quote))
        assertEquals("First this\nand this", composer.text)
        assertEquals(quote, composer.state.value.reply)
    }

    @Test
    fun nobodyAnswersAMessageThatIsGone() = runTest {
        val composer = composer()
        composer.answer(quote)
        composer.removed("1")
        assertEquals(quote, composer.state.value.reply)
        composer.removed(quote.id)
        assertNull(composer.state.value.reply)
    }

    @Test
    fun aPastedAddressBecomesACard() = runTest {
        val composer = composer()
        composer.type("Look $SITE/games/abcdefghijkl")
        advanceUntilIdle()
        testScheduler.runCurrent()
        assertEquals("Look", composer.text.trim())
        assertEquals(game, composer.state.value.game)
    }

    @Test
    fun theFieldSaysWhenItGetsTight() = runTest {
        val composer = composer()
        composer.type("a".repeat(ChatMessage.MAX_LENGTH - 201))
        assertNull(composer.state.value.left)
        composer.type("a".repeat(ChatMessage.MAX_LENGTH - 5))
        assertEquals(5, composer.state.value.left)
    }

    private companion object {
        const val SITE = "https://onvo.test"
    }
}
