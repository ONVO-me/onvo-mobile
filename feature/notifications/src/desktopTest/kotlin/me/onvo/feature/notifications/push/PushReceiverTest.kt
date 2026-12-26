package me.onvo.feature.notifications.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.session.SessionState
import me.onvo.feature.notifications.FakeBadges
import me.onvo.feature.notifications.FakeChats
import me.onvo.feature.notifications.FakePeople
import me.onvo.feature.notifications.FakeSession
import me.onvo.feature.notifications.FakeShade
import me.onvo.feature.notifications.maya
import me.onvo.feature.notifications.start
import me.onvo.feature.notifications.unused
import me.onvo.feature.notifications.viewer

class PushReceiverTest {
    private class Setup(
        scope: TestScope,
        state: SessionState = SessionState.Member(viewer),
        isCovered: () -> Boolean = { false },
        questions: QuestionsRepository = unused(),
    ) {
        val session = FakeSession(state)
        val shade = FakeShade()
        val chats = FakeChats(scope.backgroundScope)
        val presence = ChatPresence()
        val center = AlertCenter(shade, presence, isCovered)
        val people = FakePeople(found = listOf(maya.copy(avatarUrl = "/maya.webp")))
        private val lookup = PushLookup(chats, questions, people, StandardTestDispatcher(scope.testScheduler))
        val receiver = PushReceiver(session, FakeBadges(), center, lookup, AlertWriter("https://onvo.me") { 0 }, shade)

        fun rows(
            message: String,
            unread: Int,
            body: String = "Are you in?",
        ) {
            chats.directRows = listOf(DirectChat(maya, ChatMessage(message, senderId = maya.id, createdAt = start, body = body), unread))
        }
    }

    private val message =
        mapOf(
            "type" to "message",
            "kind" to "dm",
            "target_id" to "12",
            "actor_id" to "7",
            "actor_username" to "maya",
            "recipient_id" to "1",
        )

    private val chat = "chat:direct:7"

    @Test
    fun aMessageAppearsWithItsTextAndFace() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 1)
        setup.receiver.receive(message)
        val plan = setup.shade.plans.getValue(chat)
        assertEquals("Maya Lin" to "Are you in?", plan.title to plan.text)
    }

    @Test
    fun aListFromBeforeTheMessageDoesNotGiveAnOldText() = runTest {
        val setup = Setup(this)
        setup.rows("11", unread = 0, body = "Old")
        setup.receiver.receive(message)
        assertEquals(
            "New message",
            setup.shade.plans
                .getValue(chat)
                .text,
        )
    }

    @Test
    fun whatWasReadElsewhereMeanwhileStaysQuiet() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 0)
        setup.receiver.receive(message)
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun withoutANetworkTheAlertStillComes() = runTest {
        val setup = Setup(this)
        setup.chats.isOffline = true
        setup.receiver.receive(message + (PushMessage.TITLE to "Maya Lin new message"))
        assertEquals(
            "Maya Lin",
            setup.shade.plans
                .getValue(chat)
                .title,
        )
    }

    @Test
    fun anOpenChatNeedsNoAlertUnlessSomethingCoversIt() = runTest {
        var isCovered = false
        val setup = Setup(this, isCovered = { isCovered })
        setup.rows("12", unread = 1)
        setup.presence.entered(ChatID.Direct("7"))
        setup.receiver.receive(message)
        assertTrue(setup.shade.plans.isEmpty())
        isCovered = true
        setup.receiver.receive(message)
        assertEquals(setOf(chat), setup.shade.plans.keys)
    }

    @Test
    fun aPushForAnotherAccountIsDropped() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 1)
        setup.receiver.receive(message + ("recipient_id" to "99"))
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun nobodySignedInMeansNoAlert() = runTest {
        val setup = Setup(this, state = SessionState.SignedOut)
        setup.receiver.receive(message)
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun aPushThatStartsTheProcessWaitsForTheLogin() = runTest {
        val setup = Setup(this, state = SessionState.Launching)
        setup.rows("12", unread = 1)
        val receiving = launch { setup.receiver.receive(message) }
        runCurrent()
        assertTrue(setup.shade.plans.isEmpty())
        setup.session.state.value = SessionState.Member(viewer)
        receiving.join()
        assertEquals(setOf(chat), setup.shade.plans.keys)
    }

    @Test
    fun aGroupMessageNamesTheSender() = runTest {
        val setup = Setup(this)
        val last = ChatMessage("12", senderId = "7", createdAt = start, body = "Room is open", author = maya)
        setup.chats.groupRows = listOf(GroupChat("44", "Night owls", false, 3, 5, persistentListOf(), null, "Maya Lin", start, last))
        setup.receiver.receive(mapOf("type" to "message", "kind" to "group", "group_id" to "44", "target_id" to "12"))
        val plan = setup.shade.plans.getValue("chat:group:44")
        assertEquals("Night owls", plan.title)
        assertEquals("Maya Lin", plan.talk?.person?.name)
        assertEquals(3, plan.talk?.unread)
    }

    @Test
    fun aDeletedQuestionIsNoNews() = runTest {
        val questions =
            object : QuestionsRepository by unused() {
                override suspend fun load(id: String) = AppResult.Success(null)
            }
        val setup = Setup(this, questions = questions)
        setup.receiver.receive(mapOf("type" to "message", "target_id" to "55"))
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun aLikeFindsTheFaceWithoutVisitingTheProfile() = runTest {
        val setup = Setup(this)
        setup.receiver.receive(mapOf("type" to "like", "target_id" to "20", "actor_id" to "7", "actor_username" to "maya"))
        assertEquals(
            "/maya.webp",
            setup.shade.plans
                .getValue("post:20:like")
                .face
                ?.url,
        )
        assertEquals(1, setup.people.searches)
    }

    // Read elsewhere

    @Test
    fun readingAChatOnAnotherDeviceTakesItsAlertAway() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 1)
        setup.receiver.receive(message)
        // A list that is older than the alert says nothing about it.
        setup.rows("11", unread = 0)
        setup.center.directAre(setup.chats.directRows)
        assertEquals(setOf(chat), setup.shade.plans.keys)
        setup.rows("12", unread = 0)
        setup.center.directAre(setup.chats.directRows)
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun theNumbersOfTheAccountClearWhatTheyCount() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 1)
        setup.receiver.receive(message)
        setup.receiver.receive(mapOf("type" to "like", "target_id" to "20"))
        setup.center.countsAre(AccountCounts(unreadMessages = 1, unreadNotifications = 0, questions = 0))
        assertEquals(setOf(chat), setup.shade.plans.keys)
        setup.center.countsAre(AccountCounts())
        assertTrue(setup.shade.plans.isEmpty())
    }

    @Test
    fun openingAChatTakesItsAlertAway() = runTest {
        val setup = Setup(this)
        setup.rows("12", unread = 1)
        setup.receiver.receive(message)
        backgroundScope.launch { setup.center.followOpenChat() }
        setup.presence.entered(ChatID.Direct("7"))
        runCurrent()
        assertTrue(setup.shade.plans.isEmpty())
    }
}
