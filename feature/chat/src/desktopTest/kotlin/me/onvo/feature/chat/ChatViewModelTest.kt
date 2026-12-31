package me.onvo.feature.chat

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ChatPresence
import me.onvo.domain.chats.MessageAction
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.media.Upload
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadState
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.domain.people.Profile
import me.onvo.testkit.people.FakePeople

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val kaito = Author(id = OTHER, username = "kaito", displayName = "Kaito Mori")
    private val people = FakePeople(listOf(Profile(kaito)))
    private val chats = FakeChats()
    private val groups = FakeGroups()
    private val uploads =
        object : UploadsRepository {
            override suspend fun upload(
                picture: ByteArray,
                kind: UploadKind,
                onProgress: (Float) -> Unit,
            ): AppResult<UploadedFile, AppError> = AppResult.Success(UploadedFile("u1", "https://onvo.test/u1.jpg", "image/jpeg"))

            override fun start(
                picture: ByteArray,
                kind: UploadKind,
            ): Upload =
                object : Upload {
                    private val done = UploadedFile("u1", "https://onvo.test/u1.jpg", "image/jpeg")
                    override val state: StateFlow<UploadState> = MutableStateFlow(UploadState.Done(done))

                    override suspend fun await(): AppResult<UploadedFile, AppError> = AppResult.Success(done)

                    override fun retry() = Unit

                    override fun cancel() = Unit
                }
        }
    private val presence = ChatPresence()

    @BeforeTest
    fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun stop() = Dispatchers.resetMain()

    private fun model(target: ChatTarget = ChatTarget.Person("kaito")) =
        ChatViewModel(target, chats, groups, people, uploads, presence, "https://onvo.test") { null }

    private val thread get() = chats.opened.single()

    @Test
    fun aKnownPersonOpensAtOnce() = runTest(dispatcher) {
        chats.recent = listOf(kaito)
        people.onLoad = { CompletableDeferred<Nothing>().await() }
        val model = model(ChatTarget.Person("KAITO"))
        advanceUntilIdle()
        assertEquals(ChatID.Direct(OTHER), thread.chat)
        assertEquals(kaito, model.state.value.person)
        assertEquals(ChatState.Stage.Loading, model.state.value.stage)
    }

    @Test
    fun aNameIsLookedUpFirst() = runTest(dispatcher) {
        val model = model()
        assertEquals(ChatState.Stage.Finding, model.state.value.stage)
        advanceUntilIdle()
        assertEquals(ChatID.Direct(OTHER), thread.chat)
        assertTrue("load" in thread.calls)
    }

    @Test
    fun nobodyHasThisNameOrTheNetworkIsGone() = runTest(dispatcher) {
        val model = model(ChatTarget.Person("nobody"))
        advanceUntilIdle()
        assertEquals(ChatState.Stage.Missing, model.state.value.stage)

        people.onLoad = { AppResult.failure(AppError.Network.NoConnection()) }
        val offline = model()
        advanceUntilIdle()
        assertEquals(ChatState.Stage.FindingFailed, offline.state.value.stage)
        people.onLoad = { AppResult.success(Profile(kaito)) }
        offline.onIntent(ChatIntent.Retry)
        advanceUntilIdle()
        assertEquals(ChatID.Direct(OTHER), thread.chat)
    }

    @Test
    fun aMessageIsReadOnlyWhileSomebodyLooks() = runTest(dispatcher) {
        chats.onOpen = {
            has(line(message("1", seen = false)))
            state.value = state.value.copy(unread = "1")
        }
        val model = model()
        advanceUntilIdle()
        assertFalse("read 1" in thread.calls)
        model.onIntent(ChatIntent.Reading(true))
        advanceTimeBy(100)
        assertFalse("read 1" in thread.calls)
        advanceUntilIdle()
        assertEquals(1, thread.calls.count { it == "read 1" })
    }

    @Test
    fun aQuickLookAtTheEndIsNotReading() = runTest(dispatcher) {
        chats.onOpen = {
            has(line(message("1", seen = false)))
            state.value = state.value.copy(unread = "1")
        }
        val model = model()
        advanceUntilIdle()
        model.onIntent(ChatIntent.Reading(true))
        advanceTimeBy(100)
        model.onIntent(ChatIntent.Reading(false))
        advanceUntilIdle()
        assertFalse("read 1" in thread.calls)
    }

    @Test
    fun theFreshAnswerDecidesWhereTheNewsBegin() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        chats.onOpen = {
            this.gate = gate
            has(line(message("1")))
            onLoad = { has(line(message("1")), line(message("2", seen = false))) }
        }
        val model = model()
        advanceUntilIdle()
        // The end of the saved copy is on the screen already.
        model.onIntent(ChatIntent.Reading(true))
        advanceUntilIdle()
        assertNull(model.state.value.unread)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("m2", model.state.value.unread)
    }

    @Test
    fun sendingTakesTheDraftAndTheMark() = runTest(dispatcher) {
        chats.onOpen = { has(line(message("1", seen = false))) }
        val model = model()
        advanceUntilIdle()
        assertEquals("m1", model.state.value.unread)
        checkNotNull(model.composer.value).write("On my way")
        model.onIntent(ChatIntent.Submit)
        assertEquals("On my way", thread.sent.single().text)
        assertNull(model.state.value.unread)
        assertEquals(ChatEffect.Sent(hasGame = false), model.effects.first())
    }

    @Test
    fun nothingIsSentBeforeTheChatIsKnown() = runTest(dispatcher) {
        val model = model()
        advanceUntilIdle()
        val composer = checkNotNull(model.composer.value)
        composer.write("Hello?")
        model.onIntent(ChatIntent.Submit)
        assertTrue(thread.sent.isEmpty())
        assertEquals("Hello?", composer.text)
    }

    @Test
    fun aRefusedEditComesBack() = runTest(dispatcher) {
        val own = line(message("1", from = ME, body = "Helo"))
        chats.onOpen = {
            has(own)
            accepts = false
        }
        val model = model()
        advanceUntilIdle()
        val composer = checkNotNull(model.composer.value)
        model.onIntent(ChatIntent.Act(own, MessageAction.Edit))
        composer.write("Hello")
        model.onIntent(ChatIntent.Submit)
        assertFalse(composer.state.value.isEditing)
        advanceUntilIdle()
        assertTrue(composer.state.value.isEditing)
        assertEquals("Hello", composer.text)
    }

    @Test
    fun aRejectedMessageGoesBackIntoTheField() = runTest(dispatcher) {
        val failed = line(message("1", from = ME), ChatLine.Delivery.Failed(OutboxMessage.Failure.Rejected))
        chats.onOpen = {
            has(failed)
            discarded = OutboxMessage.to(chat, "Bad words")
        }
        val model = model()
        advanceUntilIdle()
        model.onIntent(ChatIntent.Act(failed, MessageAction.Edit))
        assertEquals("Bad words", model.composer.value?.text)
        assertTrue("discard m1" in thread.calls)
    }

    @Test
    fun unsendingAsksFirst() = runTest(dispatcher) {
        val own = line(message("1", from = ME))
        chats.onOpen = { has(own) }
        val model = model()
        advanceUntilIdle()
        model.onIntent(ChatIntent.Act(own, MessageAction.Unsend))
        val question = checkNotNull(model.state.value.question)
        advanceUntilIdle()
        assertTrue(thread.calls.none { it.startsWith("Unsend") })
        // The dialog closes itself before it answers.
        model.onIntent(ChatIntent.Cancel)
        model.onIntent(ChatIntent.Confirm(question))
        advanceUntilIdle()
        assertTrue("Unsend m1" in thread.calls)
    }

    @Test
    fun followingSomebodyReadsTheChatAgain() = runTest(dispatcher) {
        chats.onOpen = {
            has()
            state.value = state.value.copy(lock = ChatLock.MustFollow)
        }
        val model = model()
        advanceUntilIdle()
        assertFalse(model.state.value.hasComposer)
        assertFalse("refresh" in thread.calls)
        people.known = listOf(Profile(kaito.with(FollowState.Following)))
        people.load(OTHER)
        advanceUntilIdle()
        assertTrue("refresh" in thread.calls)
    }

    @Test
    fun leavingAGroupClosesItAndAFailureSaysSo() = runTest(dispatcher) {
        val model = model(ChatTarget.Group("g-1"))
        groups.refuses = AppError.Network.NoConnection()
        model.onIntent(ChatIntent.Confirm(ChatQuestion.Leave))
        assertEquals(ChatEffect.Say(ChatNotice.NetworkError), model.effects.first())
        groups.refuses = null
        model.onIntent(ChatIntent.Confirm(ChatQuestion.Leave))
        assertIs<ChatEffect.Left>(model.effects.first())
    }

    @Test
    fun theAppKnowsWhichChatIsOpen() = runTest(dispatcher) {
        val model = model(ChatTarget.Group("g-1"))
        assertNull(presence.current.value)
        model.onIntent(ChatIntent.Showing(true))
        assertEquals(ChatID.Group("g-1"), presence.current.value)
        checkNotNull(model.composer.value).write("Later")
        model.onIntent(ChatIntent.Showing(false))
        assertNull(presence.current.value)
        // Leaving the screen keeps what was written.
        assertEquals(
            "Later",
            chats.outbox.state.value.drafts[ChatID.Group("g-1")]
                ?.text,
        )
    }

    @Test
    fun aPushLeadsToItsMessageAfterTheNewestOnesAreThere() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        chats.onOpen = { this.gate = gate }
        val model = model(ChatTarget.Group("g-1"))
        advanceUntilIdle()
        model.onIntent(ChatIntent.GoTo("7"))
        advanceUntilIdle()
        assertFalse("show 7" in thread.calls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("show 7", thread.calls.last())
    }
}
