package me.onvo.feature.inbox.groups

import androidx.lifecycle.SavedStateHandle
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.GroupRoom
import me.onvo.feature.inbox.FakeChats
import me.onvo.feature.inbox.FakeFollows
import me.onvo.feature.inbox.FakeGroups
import me.onvo.feature.inbox.FakePeople
import me.onvo.feature.inbox.FakeSession
import me.onvo.feature.inbox.ME
import me.onvo.feature.inbox.direct
import me.onvo.feature.inbox.members
import me.onvo.feature.inbox.person

@OptIn(ExperimentalCoroutinesApi::class)
class GroupEditorViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val chats = FakeChats(CoroutineScope(dispatcher))
    private val groups = FakeGroups()
    private val people = FakePeople()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun editor(group: String? = null) =
        GroupEditorViewModel(group, SavedStateHandle(), groups, chats, people, FakeFollows(), FakeSession())
            .also { it.onIntent(GroupEditorIntent.Appeared) }

    private fun GroupEditorViewModel.pick(vararg ids: String) = ids.forEach { onIntent(GroupEditorIntent.Toggle(person(it))) }

    @Test
    fun `a group has room for 32 people`() {
        assertEquals(listOf(false, true, true, false), listOf(1, 2, 31, 32).map(GroupRoom.New::fits))
        assertEquals(listOf(false, true, true, false), listOf(0, 1, 2, 3).map(GroupRoom.adding(30)::fits))
        assertFalse(GroupRoom.adding(32).fits(1))
    }

    @Test
    fun `a new group needs a name and two people`() = runTest(dispatcher) {
        val editor = editor()
        editor.pick("2")
        editor.onIntent(GroupEditorIntent.Name("  "))
        assertFalse(editor.state.value.isReady)
        editor.pick("3")
        assertFalse(editor.state.value.isReady)
        editor.onIntent(GroupEditorIntent.Name(" Friday players "))
        assertTrue(editor.state.value.isReady)
        editor.onIntent(GroupEditorIntent.Send)
        assertEquals(listOf("create Friday players [2, 3]"), groups.calls)
        assertEquals(GroupEditorEffect.Created("7"), editor.effects.first())
    }

    @Test
    fun `a long name is cut at a whole character`() = runTest(dispatcher) {
        val editor = editor()
        editor.onIntent(GroupEditorIntent.Name("a".repeat(ChatGroup.MAX_NAME_LENGTH - 1) + "🎮"))
        assertEquals("a".repeat(ChatGroup.MAX_NAME_LENGTH - 1), editor.state.value.name)
    }

    @Test
    fun `somebody who takes no messages is refused without a name`() = runTest(dispatcher) {
        groups.createAnswer = AppResult.failure(AppError.Auth.AccountLocked())
        val editor = editor()
        editor.pick("2", "3")
        editor.onIntent(GroupEditorIntent.Name("Friday"))
        editor.onIntent(GroupEditorIntent.Send)
        assertTrue(editor.state.value.wasRefused)
        editor.pick("3")
        assertFalse(editor.state.value.wasRefused, "Another choice may work")
    }

    @Test
    fun `a lost connection keeps everything for another try`() = runTest(dispatcher) {
        groups.createAnswer = AppResult.failure(AppError.Network.NoConnection())
        val editor = editor()
        editor.pick("2", "3")
        editor.onIntent(GroupEditorIntent.Name("Friday"))
        editor.onIntent(GroupEditorIntent.Send)
        assertIs<GroupEditorEffect.Failed>(editor.effects.first())
        assertTrue(editor.state.value.isReady)
        assertEquals(1, groups.calls.size)
    }

    @Test
    fun `members are not offered again`() = runTest(dispatcher) {
        groups.known.value = mapOf("7" to members(ME, "2", "3"))
        chats.directPages.rows = listOf(direct("2"), direct("4"))
        people.suggestions = AppResult.success(listOf(person("3"), person("5")).toImmutableList())
        val editor = editor("7")
        assertEquals(
            listOf("4"),
            editor.state.value.people.recent
                .map { it.id },
        )
        editor.pick("5")
        editor.onIntent(GroupEditorIntent.Send)
        assertEquals(listOf("add [5]"), groups.calls)
        assertEquals(GroupEditorEffect.Added, editor.effects.first())
    }
}
