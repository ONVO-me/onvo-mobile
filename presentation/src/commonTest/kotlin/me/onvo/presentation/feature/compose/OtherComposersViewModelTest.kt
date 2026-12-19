package me.onvo.presentation.feature.compose

import androidx.lifecycle.viewModelScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.MediaCatalog
import me.onvo.domain.repository.MessagingRepository

@OptIn(ExperimentalCoroutinesApi::class)
class OtherComposersViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = object : DispatcherProvider {
        override val main = dispatcher
        override val io = dispatcher
        override val default = dispatcher
        override val unconfined = dispatcher
    }
    private val scopes = mutableListOf<CoroutineScope>()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun teardown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun answerComposer_requiresTextEvenWithImageOrCatalog() = runTest {
        val messaging = FakeComposeMessagingRepository()
        val media = FakeComposeMediaRepository()
        val feed = FakeComposeFeedRepository()
        val store = PostInteractionStore(feed, dispatchers)
        val vm = AnswerComposerViewModel(messaging, media, store, dispatchers).also { scopes += it.viewModelScope }

        vm.onIntent(AnswerComposerContract.Intent.ImageSelected(byteArrayOf(1, 2)))
        assertFalse(vm.state.value.canPublish)

        val movie = CatalogItem("10", "Interstellar", "2014", null, CatalogKind.Movie, null)
        vm.onIntent(AnswerComposerContract.Intent.CatalogSelected(movie))
        assertNull(vm.state.value.imageBytes)
        assertFalse(vm.state.value.canPublish)

        vm.onIntent(AnswerComposerContract.Intent.AnswerChanged("Love this film"))
        assertTrue(vm.state.value.canPublish)

        val effect = async { vm.effect.first() }
        vm.onIntent(AnswerComposerContract.Intent.Publish("q-42"))
        val published = assertIs<AnswerComposerContract.Effect.Published>(effect.await())
        assertEquals("Love this film", published.answerText)
        assertEquals("q-42", messaging.lastAnswerQuestionId)
        assertEquals(movie, messaging.lastAnswerCatalog)
    }

    @Test
    fun answerComposer_uploadsWithForReplyTrueAndBlocksOverLimit() = runTest {
        val messaging = FakeComposeMessagingRepository()
        val media = FakeComposeMediaRepository()
        val feed = FakeComposeFeedRepository()
        val store = PostInteractionStore(feed, dispatchers)
        val vm = AnswerComposerViewModel(messaging, media, store, dispatchers).also { scopes += it.viewModelScope }

        vm.onIntent(AnswerComposerContract.Intent.AnswerChanged("a".repeat(ComposerLimits.ANSWER_MAX + 1)))
        assertFalse(vm.state.value.canPublish)
        vm.onIntent(AnswerComposerContract.Intent.Publish("q-1"))
        assertEquals(0, messaging.answerCalls)

        vm.onIntent(AnswerComposerContract.Intent.AnswerChanged("Valid answer"))
        vm.onIntent(AnswerComposerContract.Intent.ImageSelected(byteArrayOf(3, 4)))
        vm.onIntent(AnswerComposerContract.Intent.Publish("q-1"))
        assertEquals(1, media.uploadCalls)
        assertEquals(true, media.lastForReply)
        assertEquals(1, messaging.answerCalls)
    }

    @Test
    fun quoteComposer_submitsAndSurfacesServerError() = runTest {
        val feed = FakeComposeFeedRepository().apply { failQuote = true }
        val store = PostInteractionStore(feed, dispatchers)
        val vm = QuoteComposerViewModel(feed, store, dispatchers).also { scopes += it.viewModelScope }

        assertFalse(vm.state.value.canPost)
        vm.onIntent(QuoteComposerContract.Intent.BodyChanged("Hot take"))
        assertTrue(vm.state.value.canPost)

        val err = async { vm.effect.first() }
        vm.onIntent(QuoteComposerContract.Intent.Submit("msg-7"))
        val errorEffect = assertIs<QuoteComposerContract.Effect.Error>(err.await())
        assertEquals(UiText.DynamicString("Cannot quote"), errorEffect.message)
        assertEquals("Hot take", vm.state.value.body)

        feed.failQuote = false
        val ok = async { vm.effect.first() }
        vm.onIntent(QuoteComposerContract.Intent.Submit("msg-7"))
        assertIs<QuoteComposerContract.Effect.Quoted>(ok.await())
        assertEquals("msg-7", feed.lastQuotedMessageId)
        assertEquals("", vm.state.value.body)
    }

    @Test
    fun editMessage_seedsOnceAndSavesEditedBody() = runTest {
        val feed = FakeComposeFeedRepository()
        val store = PostInteractionStore(feed, dispatchers)
        val vm = EditMessageViewModel(feed, store, dispatchers).also { scopes += it.viewModelScope }

        vm.onIntent(EditMessageContract.Intent.Seed("m-1", "Original"))
        assertEquals("Original", vm.state.value.body)

        vm.onIntent(EditMessageContract.Intent.BodyChanged("Edited"))
        vm.onIntent(EditMessageContract.Intent.Seed("m-1", "Original"))
        assertEquals("Edited", vm.state.value.body)

        val saved = async { vm.effect.first() }
        vm.onIntent(EditMessageContract.Intent.Save("m-1"))
        val effect = assertIs<EditMessageContract.Effect.Saved>(saved.await())
        assertEquals("Edited", feed.lastEditedBody)
        assertEquals("Edited", effect.post.content.bodyText())
    }

    @Test
    fun askComposer_defaultsAnonymousTrueAndTransitionsToSent() = runTest {
        val messaging = FakeComposeMessagingRepository()
        val media = FakeComposeMediaRepository()
        val vm = AskComposerViewModel(messaging, media, dispatchers).also { scopes += it.viewModelScope }

        assertTrue(vm.state.value.isAnonymous)
        assertFalse(vm.state.value.canSend)

        vm.onIntent(AskComposerContract.Intent.ImageSelected(byteArrayOf(5, 6)))
        assertTrue(vm.state.value.canSend)
        vm.onIntent(AskComposerContract.Intent.AnonymousChanged(false))
        assertFalse(vm.state.value.isAnonymous)

        val effect = async { vm.effect.first() }
        vm.onIntent(AskComposerContract.Intent.Send("user-99"))
        assertEquals(AskComposerContract.Effect.Sent, effect.await())
        assertTrue(vm.state.value.sent)
        assertFalse(vm.state.value.canSend)
        assertEquals("user-99", messaging.lastQuestionRecipient)
        assertEquals(false, messaging.lastQuestionAnonymous)
        assertEquals(false, media.lastForReply)
    }

    @Test
    fun catalogSearch_debounces350MsRequiresMinTwoCharsAndSupportsRetry() = runTest {
        val standardDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(standardDispatcher)
        val testDispatchers = object : DispatcherProvider {
            override val main = standardDispatcher
            override val io = standardDispatcher
            override val default = standardDispatcher
            override val unconfined = standardDispatcher
        }
        val catalog = FakeMediaCatalog()
        val vm = CatalogSearchViewModel(catalog, testDispatchers).also { scopes += it.viewModelScope }

        // < 2 chars does not search.
        vm.onIntent(CatalogSearchContract.Intent.QueryChanged("a"))
        advanceUntilIdle()
        assertEquals(0, catalog.calls)
        assertFalse(vm.state.value.isLoading)

        // Rapid typing debounces 350 ms.
        vm.onIntent(CatalogSearchContract.Intent.QueryChanged("du"))
        advanceTimeBy(200)
        vm.onIntent(CatalogSearchContract.Intent.QueryChanged("dune"))
        advanceTimeBy(349)
        assertEquals(0, catalog.calls)
        assertTrue(vm.state.value.isLoading)

        advanceTimeBy(1)
        advanceUntilIdle()
        assertEquals(1, catalog.calls)
        assertEquals(CatalogKind.Movie to "dune", catalog.lastRequest)
        assertEquals(1, vm.state.value.results.size)
        assertFalse(vm.state.value.isLoading)

        // Switching kind re-searches with debounce; failure + retry recovers.
        catalog.failNext = true
        vm.onIntent(CatalogSearchContract.Intent.KindSelected(CatalogKind.Television))
        advanceTimeBy(350)
        advanceUntilIdle()
        assertTrue(vm.state.value.failed)
        assertTrue(vm.state.value.results.isEmpty())

        catalog.failNext = false
        catalog.emptyNext = true
        vm.onIntent(CatalogSearchContract.Intent.Retry)
        advanceTimeBy(350)
        advanceUntilIdle()
        assertFalse(vm.state.value.failed)
        assertTrue(vm.state.value.isEmptyResults)
    }
}

private class FakeComposeMessagingRepository : MessagingRepository {
    var answerCalls = 0
    var lastAnswerQuestionId: String? = null
    var lastAnswerCatalog: CatalogItem? = null
    var questionCalls = 0
    var lastQuestionRecipient: String? = null
    var lastQuestionAnonymous: Boolean? = null

    override suspend fun answerQuestion(
        messageId: String,
        content: PostContent,
        attachment: UploadedMedia?,
        catalog: CatalogItem?,
    ): AppResult<Post, AppError> {
        answerCalls++
        lastAnswerQuestionId = messageId
        lastAnswerCatalog = catalog
        return AppResult.success(samplePost("answer-1").copy(content = content))
    }

    override suspend fun sendQuestion(
        recipient: String,
        content: PostContent,
        anonymous: Boolean,
        attachment: UploadedMedia?,
    ): EmptyResult<AppError> {
        questionCalls++
        lastQuestionRecipient = recipient
        lastQuestionAnonymous = anonymous
        return AppResult.success(Unit)
    }

    override suspend fun fetchInbox(tab: InboxTab, cursor: PageCursor): AppResult<InboxBucket, AppError> =
        AppResult.success(InboxBucket(tab, persistentListOf(), false))

    override suspend fun fetchConversation(id: String, cursor: PageCursor): AppResult<PagedResult<Message>, AppError> =
        AppResult.success(PagedResult.empty())

    override suspend fun sendDirectMessage(toUserId: String, content: PostContent, anonymous: Boolean): EmptyResult<AppError> =
        AppResult.success(Unit)

    override suspend fun replyToPost(
        messageId: String,
        threadId: String?,
        content: PostContent,
        anonymous: Boolean,
    ): EmptyResult<AppError> = AppResult.success(Unit)

    override suspend fun archive(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unarchive(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun mute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun unmute(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun deleteConversation(conversationId: String): EmptyResult<AppError> = AppResult.success(Unit)
    override suspend fun fetchInboxRules(): AppResult<InboxRules, AppError> =
        AppResult.success(InboxRules(false, false, false, null))

    override suspend fun updateInboxRules(rules: InboxRules): EmptyResult<AppError> = AppResult.success(Unit)
}

private class FakeMediaCatalog : MediaCatalog {
    var calls = 0
    var lastRequest: Pair<CatalogKind, String>? = null
    var failNext = false
    var emptyNext = false

    override suspend fun search(kind: CatalogKind, query: String): AppResult<List<PostContent>, AppError> =
        AppResult.success(emptyList())

    override suspend fun searchCatalog(kind: CatalogKind, query: String): AppResult<List<CatalogItem>, AppError> {
        calls++
        lastRequest = kind to query
        return when {
            failNext -> AppResult.failure(AppError.Network.NoConnection())
            emptyNext -> AppResult.success(emptyList())
            else -> AppResult.success(
                listOf(
                    CatalogItem(
                        id = "1",
                        title = "Dune",
                        subtitle = "2021",
                        artworkUrl = "https://cdn.onvo.test/dune.jpg",
                        kind = kind,
                        url = null,
                    ),
                ),
            )
        }
    }
}
