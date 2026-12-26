package me.onvo.data.session

import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.TestServer
import me.onvo.data.http.StorageKeys
import me.onvo.data.json
import me.onvo.data.live.LiveUpdatesImpl
import me.onvo.data.live.ScriptedTransport
import me.onvo.data.settings.KvStore
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.ServerNotice
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.me

@OptIn(ExperimentalCoroutinesApi::class)
class AccountSessionTest {
    private fun status(
        id: String = "7",
        unread: Int = 2,
        extra: String = "",
    ) = """{"data":{"user":{"id":"$id","username":"user$id","display_name":"User $id","plus_active":true,"email_verified":true},
        "counts":{"unread_notifications":1,"pending_follow_requests":1,"unread_messages":$unread}$extra}}"""

    private inner class Setup(
        private val test: TestScope,
        settings: MapSettings = MapSettings(),
    ) {
        /** Null for a phone without a network. */
        var answer: (suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData)? = { json(status()) }
        val server =
            TestServer(StandardTestDispatcher(test.testScheduler)) { request ->
                answer?.invoke(this, request) ?: throw IOException("offline")
            }
        val transport = ScriptedTransport()
        val generations = MutableStateFlow(0L)
        private val account = accountOf(server.storage)
        val live = LiveUpdatesImpl(test.backgroundScope, transport, { account() != null }, generations, chance = { 0.5 })
        private val kept = KvStore(settings)
        val session by lazy { AccountSession(test.backgroundScope, server.api, live, server.signals, kept, account, generations) }
        val state get() = session.state.value

        fun begin() {
            session
            test.runCurrent()
        }

        fun signIn(account: String) {
            server.signIn(account)
            generations.value += 1
            test.runCurrent()
        }

        fun signOut() {
            server.storage.remove(StorageKeys.ACCESS_TOKEN)
            server.storage.remove(StorageKeys.REFRESH_TOKEN)
            generations.value += 1
            test.runCurrent()
        }
    }

    private fun check(test: suspend TestScope.(Setup) -> Unit) = runTest { test(Setup(this)) }

    @Test
    fun aMember() = check { setup ->
        setup.server.signIn()
        assertEquals(SessionState.Launching, setup.state)
        setup.begin()
        val member = assertIs<SessionState.Member>(setup.state)
        assertEquals("User 7", member.author.name)
        assertTrue(member.permissions.isPlus && member.permissions.isEmailVerified)
        assertEquals(AccountCounts(unreadMessages = 2, unreadNotifications = 1, followRequests = 1), setup.session.counts.value)
        assertEquals(4, setup.session.counts.value.iconBadge)
    }

    @Test
    fun aGuestStaysOne() = runTest {
        val settings = MapSettings()
        val first = Setup(this, settings)
        first.begin()
        assertEquals(SessionState.SignedOut, first.state)
        first.session.lookAroundOnce()
        assertEquals(SessionState.Guest, first.state)
        assertEquals(SessionState.SignedOut, Setup(this, settings).also { it.begin() }.state, "a link opened the app")
        Setup(this, settings).also { it.begin() }.session.lookAround()
        assertEquals(SessionState.Guest, Setup(this, settings).also { it.begin() }.state)
    }

    /** The app opens at once with what it knew, also without a network. */
    @Test
    fun theLastAnswerComesFirst() = check { setup ->
        setup.server.signIn()
        setup.server.api.load(
            me.onvo.data.api.ApiRequest
                .get("auth/status", cached = true),
        ) { it }
        setup.answer = null
        setup.begin()
        assertEquals("user7", setup.session.me?.username)
        assertEquals(2, setup.session.counts.value.unreadMessages)
    }

    @Test
    fun aLoginIsGoodWithoutANetwork() = check { setup ->
        setup.answer = null
        setup.server.signIn()
        setup.begin()
        advanceTimeBy(5.seconds)
        val member = assertIs<SessionState.Member>(setup.state)
        assertEquals("7", member.id)
        assertEquals("", member.author.username)
        setup.answer = { json(status()) }
        setup.session.refresh()
        assertEquals("user7", setup.session.me?.username)
    }

    @Test
    fun aSlowServerDoesNotHoldTheStart() = check { setup ->
        val gate = CompletableDeferred<Unit>()
        setup.answer = {
            gate.await()
            json(status())
        }
        setup.server.signIn()
        setup.begin()
        assertEquals(SessionState.Launching, setup.state)
        advanceTimeBy(4100)
        assertEquals("7", setup.session.me?.id)
        gate.complete(Unit)
        advanceTimeBy(1.seconds)
        assertEquals("user7", setup.session.me?.username)
    }

    @Test
    fun whoeverSignsOutSeesTheWelcome() = check { setup ->
        setup.server.signIn()
        setup.begin()
        setup.signOut()
        assertEquals(SessionState.SignedOut, setup.state)
        assertEquals(AccountCounts(), setup.session.counts.value)
        assertNull(setup.session.ended.value)
    }

    @Test
    fun whoeverIsSignedOutGoesOnAsAGuest() = check { setup ->
        setup.server.signIn()
        setup.begin()
        setup.server.signals.loginEnded(LoginEnding.Blocked)
        setup.signOut()
        assertEquals(SessionState.Guest, setup.state)
        assertEquals(LoginEnding.Blocked, setup.session.ended.value)
        setup.session.acknowledgeEnding()
        assertNull(setup.session.ended.value)
        assertEquals(SessionState.Guest, setup.state)
    }

    /** Numbers and names of one account never show under another. */
    @Test
    fun anotherAccount() = check { setup ->
        setup.server.signIn("7")
        setup.begin()
        val gate = CompletableDeferred<Unit>()
        setup.answer = {
            gate.await()
            json(status("8", unread = 0))
        }
        setup.signIn("8")
        assertEquals(SessionState.Launching, setup.state)
        assertEquals(AccountCounts(), setup.session.counts.value)
        gate.complete(Unit)
        runCurrent()
        assertEquals("user8", setup.session.me?.username)
    }

    @Test
    fun anAnswerForSomebodyElseIsDropped() = check { setup ->
        setup.server.signIn("7")
        setup.begin()
        setup.answer = { json(status("9", unread = 99)) }
        setup.session.refresh()
        assertEquals("user7", setup.session.me?.username)
        assertEquals(2, setup.session.counts.value.unreadMessages)
    }

    /** The status is slow, and live numbers arrive while it is on its way. */
    @Test
    fun theLaterNewsWins() = check { setup ->
        setup.server.signIn()
        setup.begin()
        setup.live.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        setup.answer = {
            gate.await()
            json(status(unread = 50))
        }
        setup.session.mayHaveChanged()
        runCurrent()
        setup.transport.send("event:ready\ndata:30\nid:0\n\nevent:counts\ndata:[3,0,0,0,0,0]\nid:1\n\n")
        runCurrent()
        assertEquals(3, setup.session.counts.value.unreadMessages)
        gate.complete(Unit)
        runCurrent()
        assertEquals(3, setup.session.counts.value.unreadMessages)
        setup.session.refresh()
        assertEquals(50, setup.session.counts.value.unreadMessages, "asked later, so it knows better")

        setup.session.notificationsSeen()
        setup.session.followRequestsAre(4)
        runCurrent()
        assertEquals(4, setup.session.counts.value.notificationBadge)
        // The same numbers as before are news here.
        setup.transport.send("event:counts\ndata:[3,0,0,0,0,0]\nid:2\n\n")
        runCurrent()
        assertEquals(3, setup.session.counts.value.iconBadge)
        val asked = setup.server.requests.size
        setup.session.mayHaveChanged()
        runCurrent()
        assertEquals(asked, setup.server.requests.size, "the live connection tells it by itself")
    }

    @Test
    fun aNoticeIsShownOnce() = check { setup ->
        val dialog = ""","dialog":{"id":5,"title":"Hi","dismissible":false},"guest_avatar_url":"https://cdn.test/g.png""""
        setup.answer = { json(status(extra = dialog)) }
        setup.server.signIn()
        setup.begin()
        assertEquals("https://cdn.test/g.png", setup.session.guestAvatarUrl.value)
        val notice = assertIs<ServerNotice.Dialog>(setup.session.notice.value)
        assertFalse(notice.isDismissible)
        setup.session.dismissNotice(notice.id)
        runCurrent()
        assertNull(setup.session.notice.value)
        assertEquals("/v3/dialogs/5/seen", setup.server.paths.last())
        setup.session.refresh()
        assertNull(setup.session.notice.value)
    }

    @Test
    fun aRegion() = check { setup ->
        setup.begin()
        setup.server.signals.regionBlocked(true)
        setup.answer = { json(TestServer.refusal("region_blocked"), 451) }
        assertIs<AppError.Network.RegionBlocked>(assertIs<AppResult.Failure<AppError>>(setup.session.checkRegion()).error)
        setup.answer = null
        setup.session.checkRegion()
        assertTrue(setup.session.isRegionBlocked.value)
        setup.answer = { json("", 500) }
        assertIs<AppResult.Success<Unit>>(setup.session.checkRegion())
        assertFalse(setup.session.isRegionBlocked.value, "the app was let in, whatever else went wrong")
    }
}
