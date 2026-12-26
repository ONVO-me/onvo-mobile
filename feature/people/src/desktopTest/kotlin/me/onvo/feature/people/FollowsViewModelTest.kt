package me.onvo.feature.people

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.people.Profile
import me.onvo.domain.session.SessionState
import me.onvo.feature.people.follows.FollowsEffect
import me.onvo.feature.people.follows.FollowsIntent
import me.onvo.feature.people.follows.FollowsSide
import me.onvo.feature.people.follows.FollowsState
import me.onvo.feature.people.follows.FollowsViewModel
import me.onvo.testkit.people.FakeFollows
import me.onvo.testkit.people.FakePeople
import me.onvo.testkit.people.FakeSession

@OptIn(ExperimentalCoroutinesApi::class)
class FollowsViewModelTest {
    private val me = Author("me", "nora", "Nora")
    private val kaito = Author("1", "kaito", "Kaito")
    private val dayo = Author("2", "dayo", "Dayo")
    private val people = FakePeople(listOf(me, kaito, dayo).map { Profile(it, counts = Profile.Counts(followers = 2, following = 1)) })
    private val follows = FakeFollows()
    private val session = FakeSession(me)

    private fun model(username: String) = FollowsViewModel(username, FollowsSide.Followers, people, follows, session)

    private fun FollowsState.names(side: FollowsSide = FollowsSide.Followers) = list(side).items.map { it.username }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        people.followers = { PageSource.fixed(listOf(kaito, dayo)) }
        people.following = { PageSource.fixed(listOf(kaito)) }
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aSideLoadsWhenItIsShown() = runTest {
        val model = model("kaito")
        assertEquals(2, model.state.value.followerCount)
        assertEquals(listOf("kaito", "dayo"), model.state.value.names())
        assertEquals(emptyList(), model.state.value.names(FollowsSide.Following))
        model.onIntent(FollowsIntent.Show(FollowsSide.Following))
        assertEquals(listOf("kaito"), model.state.value.names(FollowsSide.Following))
        assertFalse(model.state.value.isOwn)
    }

    @Test
    fun aRemovedFollowerLeavesAtOnceAndComesBackWhenItFails() = runTest {
        val model = model("nora")
        assertTrue(model.state.value.isOwn)
        follows.onWay = { assertEquals(listOf("dayo"), model.state.value.names()) }
        follows.refuses = AppError.Network.NoConnection()
        follows.removeFollower(kaito.id)
        assertEquals(listOf("kaito", "dayo"), model.state.value.names())
        follows.refuses = null
        follows.removeFollower(kaito.id)
        assertEquals(listOf("dayo"), model.state.value.names())
    }

    @Test
    fun aMissingAccountIsAnErrorThatCanBeTriedAgain() = runTest {
        val load = people.onLoad
        people.onLoad = { AppResult.failure(AppError.Network.NoConnection()) }
        val model = model("kaito")
        assertEquals(AppError.Network.NoConnection(), model.state.value.error)
        people.onLoad = load
        model.onIntent(FollowsIntent.Retry(FollowsSide.Followers))
        assertEquals(null, model.state.value.error)
        assertEquals(
            2,
            model.state.value
                .names()
                .size,
        )
    }

    @Test
    fun aListThatJustClosedLeadsBack() = runTest {
        people.followers = { PageSource { AppResult.failure(AppError.Network.ClientError(403)) } }
        assertEquals(FollowsEffect.Close, model("kaito").effects.first())
    }

    @Test
    fun aGuestLoadsNothingUntilTheySignIn() = runTest {
        session.state.value = SessionState.Guest
        val model = model("kaito")
        assertFalse(model.state.value.isMember)
        assertEquals(null, model.state.value.followerCount)
        session.state.value = SessionState.Member(me)
        assertTrue(model.state.value.isMember)
        assertEquals(
            2,
            model.state.value
                .names()
                .size,
        )
    }
}
