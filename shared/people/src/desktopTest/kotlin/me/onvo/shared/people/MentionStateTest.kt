package me.onvo.shared.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.onvo.domain.people.Author
import me.onvo.shared.people.mention.MentionMembers
import me.onvo.shared.people.mention.MentionSource
import me.onvo.shared.people.mention.MentionState

@OptIn(ExperimentalCoroutinesApi::class)
class MentionStateTest {
    private val members =
        listOf(
            Author("1", "maya", "Maya"),
            Author("2", "leo", "Leonard"),
            Author("3", "x9", "Mark"),
            Author("4", "me", "Me"),
        )

    private fun MentionState.names() = suggestions.map { it.username }

    @Test
    fun membersAreOfferedAtOnceAndNeverTheViewer() = runTest {
        val state = MentionState(backgroundScope, MentionMembers(members, me = "4"))
        state.onChange("hi @")
        assertEquals(listOf("maya", "leo", "x9"), state.names())
        state.onChange("hi @ma")
        assertEquals(listOf("maya", "x9"), state.names(), "by username or by name")
        state.onChange("hi @maya")
        assertFalse(state.isOpen, "nothing is left to complete")
        state.onChange("hi")
        assertFalse(state.isOpen)
    }

    @Test
    fun aLateAnswerDoesNotReplaceANewerOne() = runTest {
        val answers = mutableMapOf<String, CompletableDeferred<List<Author>>>()
        val source =
            object : MentionSource {
                override fun known(query: String) = emptyList<Author>()

                override fun asks(query: String) = true

                override suspend fun find(query: String) = answers.getOrPut(query) { CompletableDeferred() }.await()
            }
        val state = MentionState(backgroundScope, source)
        state.onChange("@ma")
        advanceTimeBy(300)
        state.onChange("@may")
        advanceTimeBy(300)
        answers.getValue("may").complete(listOf(members[0]))
        advanceUntilIdle()
        testScheduler.runCurrent()
        answers.getValue("ma").complete(listOf(members[2]))
        testScheduler.runCurrent()
        assertEquals(listOf("maya"), state.names())
    }

    @Test
    fun theKeyboardMovesThroughTheNames() = runTest {
        val state = MentionState(backgroundScope, MentionMembers(members, me = "4"))
        state.onChange("@")
        state.move(-1)
        assertEquals(2, state.selected)
        state.move(1)
        assertEquals(0, state.selected)
        assertEquals("@maya ", state.complete("@", members[0]))
        assertFalse(state.isOpen)
        state.onChange("@maya @")
        assertTrue(state.isOpen)
    }
}
