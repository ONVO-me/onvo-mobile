package me.onvo.shared.people

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.design.controls.ToastCenter
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryTray
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleActionsTest {
    private val me = Author("me", "me", "Me")
    private val maya = Author("1", "maya", "Maya")
    private val follows = FakeFollows()

    private fun TestScope.actions(): PeopleActions {
        val services =
            PeopleServices(
                FakeSession(me),
                FakePeople(),
                follows,
                MutableStateFlow(StoryTray()),
                PublicAddress("https://site.test"),
                backgroundScope,
            )
        return PeopleActions(services, ToastCenter())
    }

    private fun relation(person: Author = maya) = Relation.of(person, me.id, follows.relationships.value)

    @Test
    fun aFollowShowsAtOnceAndIsTakenBackWhenItFails() = runTest {
        val actions = actions()
        follows.onWay = { assertEquals(Relation.Following, relation()) }
        follows.refuses = AppError.Network.ClientError(403)
        val outcomes = mutableListOf<PeopleOutcome>()
        actions.setFollowing(maya, true) { outcomes += it }
        runCurrent()
        assertEquals(Relation.None, relation())
        follows.refuses = AppError.Network.ClientError(404)
        actions.setFollowing(maya, true) { outcomes += it }
        runCurrent()
        follows.refuses = null
        actions.setFollowing(maya, true) { outcomes += it }
        runCurrent()
        assertEquals(listOf(PeopleOutcome.Unavailable, PeopleOutcome.Gone, PeopleOutcome.Done), outcomes)
        assertEquals(Relation.Following, relation())
    }

    @Test
    fun aBlockCountsBeforeEverythingElse() = runTest {
        val actions = actions()
        assertEquals(Relation.Self, relation(me))
        actions.setFollowing(maya.copy(isPrivate = true), true)
        runCurrent()
        assertEquals(Relation.Requested, relation())
        actions.setBlocked(maya, true)
        runCurrent()
        assertEquals(Relation.Blocked, relation())
        actions.setBlocked(maya, false)
        runCurrent()
        assertEquals(Relation.None, relation(), "a block ends the follow")
    }

    @Test
    fun aProfileIsSharedByItsAddress() = runTest {
        val item = actions().shareItem(maya)
        assertEquals(ShareItem.Kind.Profile, item.kind)
        assertEquals("https://site.test/maya", item.url)
    }
}
