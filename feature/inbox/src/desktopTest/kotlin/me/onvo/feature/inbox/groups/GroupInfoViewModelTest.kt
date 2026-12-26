package me.onvo.feature.inbox.groups

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.domain.chats.ChatGroup
import me.onvo.domain.chats.GroupLeaving
import me.onvo.feature.inbox.FakeChats
import me.onvo.feature.inbox.FakeGroups
import me.onvo.feature.inbox.FakeLive
import me.onvo.feature.inbox.FakeSession
import me.onvo.feature.inbox.ME
import me.onvo.feature.inbox.group
import me.onvo.feature.inbox.members
import me.onvo.feature.inbox.message
import me.onvo.feature.inbox.offline
import me.onvo.feature.inbox.person
import me.onvo.feature.inbox.room

@OptIn(ExperimentalCoroutinesApi::class)
class GroupInfoViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val chats = FakeChats(CoroutineScope(dispatcher))
    private val groups = FakeGroups()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun screen(group: ChatGroup?): GroupInfoViewModel {
        if (group != null) groups.known.value = mapOf(group.id to group)
        return GroupInfoViewModel("7", groups, chats, FakeLive(), FakeSession()).also { it.onIntent(GroupInfoIntent.Visible(true)) }
    }

    private val GroupInfoViewModel.now get() = state.value

    @Test
    fun `only the owner manages people`() = runTest(dispatcher) {
        val owner = screen(members(ME, "2", "3")).now
        assertTrue(owner.canAdd)
        assertTrue(owner.canRemove(person("2")))
        assertFalse(owner.canRemove(person(ME)), "The owner leaves instead")
        val member = screen(members("2", ME, "3")).now
        assertFalse(member.canAdd)
        assertFalse(member.canRemove(person("3")))
        assertEquals(listOf("2", ME, "3"), member.members.map { it.id })
    }

    @Test
    fun `a full group takes nobody`() = runTest(dispatcher) {
        val full = screen(members(*Array(ChatGroup.MAX_MEMBERS) { "${it + 1}" }))
        assertTrue(full.now.isFull)
        full.onIntent(GroupInfoIntent.SetAdding(true))
        assertFalse(full.now.isAdding)
    }

    @Test
    fun `leaving means something else for each role`() = runTest(dispatcher) {
        assertEquals(GroupLeaving.Owner, screen(members(ME, "2")).now.leaving)
        assertEquals(GroupLeaving.Member, screen(members("2", ME)).now.leaving)
        assertEquals(GroupLeaving.Last, screen(members(ME)).now.leaving)
    }

    @Test
    fun `somebody removed is gone after the question`() = runTest(dispatcher) {
        val screen = screen(members(ME, "2", "3"))
        screen.onIntent(GroupInfoIntent.AskRemove(person("2")))
        assertTrue(groups.calls.isEmpty())
        screen.onIntent(GroupInfoIntent.Confirm)
        assertEquals(listOf(ME, "3"), screen.now.members.map { it.id })
        assertNull(screen.now.question)
    }

    @Test
    fun `leaving goes back once the server agreed`() = runTest(dispatcher) {
        val screen = screen(members(ME, "2"))
        groups.problem = AppError.Network.NoConnection()
        screen.onIntent(GroupInfoIntent.AskLeave)
        screen.onIntent(GroupInfoIntent.Confirm)
        assertIs<GroupInfoEffect.Refused>(screen.effects.first())
        assertFalse(screen.now.isLeaving)
        groups.problem = null
        screen.onIntent(GroupInfoIntent.AskLeave)
        screen.onIntent(GroupInfoIntent.Confirm)
        assertEquals(GroupInfoEffect.Left, screen.effects.first())
    }

    @Test
    fun `a group somebody was removed from says so`() = runTest(dispatcher) {
        assertEquals(GroupInfoState.Phase.Gone, screen(null).now.phase)
    }

    @Test
    fun `without a connection the known members stay`() = runTest(dispatcher) {
        groups.problem = AppError.Network.NoConnection()
        assertEquals(GroupInfoState.Phase.Ready, screen(members(ME, "2")).now.phase)
        groups.known.value = emptyMap()
        assertEquals(GroupInfoState.Phase.Failed, screen(null).now.phase)
    }

    @Test
    fun `a refused mute goes back`() = runTest(dispatcher) {
        chats.answer = offline
        val screen = screen(members(ME, "2"))
        screen.onIntent(GroupInfoIntent.SetMuted(true))
        assertEquals(false, screen.now.group?.muted)
        assertIs<GroupInfoEffect.Refused>(screen.effects.first())
    }

    @Test
    fun `shows only games of this group`() = runTest(dispatcher) {
        chats.groupGamePages.rows =
            listOf(
                group("7", last = message("2", null, id = "a", game = room)),
                group("8", last = message("2", null, id = "b", game = room)),
            )
        val screen = screen(members(ME, "2"))
        assertEquals(listOf("a"), screen.now.shares.mapNotNull { it.lastMessage?.id })
        screen.onIntent(GroupInfoIntent.OpenShare(screen.now.shares.first()))
        assertEquals("a", chats.opened.single().second)
        assertEquals(GroupInfoEffect.OpenChat, screen.effects.first())
    }
}
