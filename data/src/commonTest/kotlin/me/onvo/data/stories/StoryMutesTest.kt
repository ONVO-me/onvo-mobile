package me.onvo.data.stories

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.data.settings.KvStore
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionState

@OptIn(ExperimentalCoroutinesApi::class)
class StoryMutesTest {
    private val store = KvStore(MapSettings())
    private val session = MutableStateFlow<SessionState>(member("a"))

    private fun member(id: String) = SessionState.Member(Author(id, "user$id"))

    @Test
    fun `a list belongs to one account and survives a restart`() = runTest(UnconfinedTestDispatcher()) {
        val mutes = StoryMutesImpl(session, store, backgroundScope)
        mutes.set("x", true)
        mutes.set("y", true)
        session.value = member("b")
        assertEquals(emptySet(), mutes.people.value)
        session.value = member("a")
        assertEquals(setOf("x", "y"), mutes.people.value)
        assertEquals(setOf("x", "y"), StoryMutesImpl(session, store, backgroundScope).people.value)
        mutes.set("x", false)
        assertEquals(setOf("y"), mutes.people.value)
    }

    @Test
    fun `a guest has no list`() = runTest(UnconfinedTestDispatcher()) {
        session.value = SessionState.Guest
        val mutes = StoryMutesImpl(session, store, backgroundScope)
        mutes.set("x", true)
        assertEquals(emptySet(), mutes.people.value)
    }

    @Test
    fun `the oldest entries leave a list that is too long`() = runTest(UnconfinedTestDispatcher()) {
        val mutes = StoryMutesImpl(session, store, backgroundScope)
        repeat(501) { mutes.set("p$it", true) }
        assertEquals(500, mutes.people.value.size)
        assertEquals(false, "p0" in mutes.people.value)
    }
}
