package me.onvo.feature.notifications.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.session.SessionState
import me.onvo.feature.notifications.FakeChats
import me.onvo.feature.notifications.FakeDevices
import me.onvo.feature.notifications.FakeHolder
import me.onvo.feature.notifications.FakeLive
import me.onvo.feature.notifications.FakeOutbox
import me.onvo.feature.notifications.FakeSession
import me.onvo.feature.notifications.FakeShade
import me.onvo.feature.notifications.FakeTokens
import me.onvo.feature.notifications.viewer

class PushRegistrationTest {
    private class Setup(
        scope: TestScope,
        state: SessionState,
        val holder: FakeHolder = FakeHolder(),
        isOffline: Boolean = false,
    ) {
        val session = FakeSession(state)
        val tokens = FakeTokens().also { it.isOffline = isOffline }
        val devices = FakeDevices()
        val shade = FakeShade()
        private val chats = FakeChats(scope.backgroundScope)
        private val registration =
            PushRegistration(
                session,
                tokens,
                devices,
                FakeLive(),
                chats,
                AlertCenter(shade, ChatPresence()),
                shade,
                holder,
                scope.backgroundScope,
            )

        init {
            registration.start()
            scope.runCurrent()
        }
    }

    @Test
    fun theTokenGoesToTheServerAndFollowsItsChanges() = runTest {
        val setup = Setup(this, SessionState.Member(viewer))
        assertEquals(listOf<String?>("token-1"), setup.devices.tokens)
        setup.tokens.token.value = "token-2"
        runCurrent()
        assertEquals(listOf<String?>("token-1", "token-2"), setup.devices.tokens)
    }

    @Test
    fun aFailedRegistrationIsTriedAgain() = runTest {
        val setup = Setup(this, SessionState.Launching)
        setup.devices.failures = 2
        setup.session.state.value = SessionState.Member(viewer)
        advanceTimeBy(120_000)
        assertEquals(3, setup.devices.tokens.size)
    }

    @Test
    fun signingOutForgetsTheTokenAndClearsTheList() = runTest {
        val setup = Setup(this, SessionState.Member(viewer))
        setup.session.state.value = SessionState.SignedOut
        runCurrent()
        assertEquals(1, setup.tokens.forgotten)
        assertEquals(1, setup.shade.cleared)
    }

    @Test
    fun nothingHappensWhileNobodyKnowsWhoIsSignedIn() = runTest {
        val setup = Setup(this, SessionState.Launching)
        assertEquals(0, setup.tokens.forgotten)
        assertEquals(emptyList(), setup.devices.tokens)
    }

    @Test
    fun theTokenOfAnotherAccountIsGivenUpBeforeTheNextOneRegisters() = runTest {
        val setup = Setup(this, SessionState.Member(viewer), FakeHolder("someone-else"))
        assertEquals(1, setup.tokens.forgotten)
        assertEquals(viewer.id, setup.holder.account)
        assertEquals(1, setup.devices.tokens.size)
    }

    @Test
    fun withoutANetworkTheOldTokenIsNotGivenToTheNextAccount() = runTest {
        val setup = Setup(this, SessionState.Member(viewer), FakeHolder("someone-else"), isOffline = true)
        assertEquals(emptyList(), setup.devices.tokens)
        setup.tokens.isOffline = false
        advanceTimeBy(60_000)
        assertEquals(1, setup.tokens.forgotten)
        assertEquals(1, setup.devices.tokens.size)
    }

    @Test
    fun aGuestWhoNeverHadATokenAsksForNothing() = runTest {
        val setup = Setup(this, SessionState.Guest)
        assertEquals(0, setup.tokens.forgotten)
    }

    @Test
    fun aNewNameOfThePersonIsNoNewLogin() = runTest {
        val setup = Setup(this, SessionState.Member(viewer))
        setup.session.state.value = SessionState.Member(viewer.copy(displayName = "Isla R."))
        runCurrent()
        assertEquals(1, setup.devices.tokens.size)
    }

    // Buttons of an alert

    private val chat = ChatID.Direct("7")

    @Test
    fun anAnswerIsSentAndReadsTheChat() = runTest {
        val chats = FakeChats(backgroundScope)
        val shade = FakeShade()
        AlertAnswers(FakeSession(), chats, shade).reply(chat, "1", "  On my way ")
        assertEquals(
            "On my way",
            chats.outbox.sent
                .single()
                .body,
        )
        assertEquals(listOf<Pair<String?, Boolean>>("On my way" to true), shade.answers)
        assertEquals(listOf<ChatID>(chat), chats.read)
    }

    @Test
    fun aRefusedAnswerSaysSo() = runTest {
        val failed = OutboxMessage.State.Failed(OutboxMessage.Failure.NotAllowed)
        val chats = FakeChats(backgroundScope, outbox = FakeOutbox(failed))
        val shade = FakeShade()
        AlertAnswers(FakeSession(), chats, shade).reply(chat, "1", "Hi")
        assertEquals(null to false, shade.answers.last())
        assertEquals(emptyList(), chats.read)
    }

    @Test
    fun anotherAccountCanNotAnswerForTheLastOne() = runTest {
        val chats = FakeChats(backgroundScope)
        AlertAnswers(FakeSession(), chats, FakeShade()).reply(chat, "99", "Hi")
        assertEquals(emptyList(), chats.outbox.sent)
    }
}
