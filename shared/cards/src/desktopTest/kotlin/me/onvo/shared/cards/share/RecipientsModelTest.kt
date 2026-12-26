package me.onvo.shared.cards.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatOutbox
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.DirectChat
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.shared.cards.unused

@OptIn(ExperimentalCoroutinesApi::class)
class RecipientsModelTest {
    private val maya = Author(id = "2", username = "maya")
    private val crew = GroupChat("g", "Friday crew", false, 0, 4, persistentListOf(), null, null, null, null)
    private val blocked = MutableStateFlow(emptySet<String>())

    private class Server(
        scope: CoroutineScope,
        groups: List<GroupChat>,
        var chatsFail: Boolean = false,
    ) {
        val sent = mutableListOf<OutboxMessage>()
        val searches = mutableListOf<String>()
        var answer: EmptyResult<AppError> = AppResult.success(Unit)
        var suggested: List<Author> = emptyList()

        val chats =
            object : ChatsRepository by unused() {
                override val direct =
                    PagedList<DirectChat>(
                        scope,
                        PageSource {
                            if (chatsFail) AppResult.failure(AppError.Network.NoConnection()) else AppResult.success(Page(emptyList()))
                        },
                    ) { it.id }
                override val groups = PagedList(scope, PageSource { AppResult.success(Page(groups)) }) { it.id }
                override val outbox =
                    object : ChatOutbox by unused() {
                        override suspend fun deliver(
                            message: OutboxMessage,
                            storyId: String?,
                        ): EmptyResult<AppError> {
                            sent += message
                            return answer
                        }
                    }
            }
        val people =
            object : PeopleRepository by unused() {
                override suspend fun suggested(
                    limit: Int,
                    similarTo: String?,
                ): AppResult<ImmutableList<Author>, AppError> = AppResult.success(persistentListOf<Author>().addAll(suggested))

                override suspend fun search(
                    query: String,
                    limit: Int,
                ): AppResult<ImmutableList<Author>, AppError> {
                    searches += query
                    return AppResult.success(persistentListOf(Author(id = "7", username = query + "7")))
                }
            }
    }

    /** The model works in the scope of the app, which a test does not wait for by itself. */
    private fun TestScope.settle() {
        advanceTimeBy(1.seconds)
        runCurrent()
    }

    private fun TestScope.model(server: Server) = RecipientsModel(backgroundScope, server.chats, server.people, "1", blocked)

    @Test
    fun `groups and suggestions show together and blocked people leave at once`() = runTest {
        val server = Server(backgroundScope, listOf(crew)).apply { suggested = listOf(maya) }
        val model = model(server)
        model.load()
        settle()
        assertEquals(
            listOf(crew.chat, ChatID.Direct("2")),
            model.state
                .first()
                .suggested.value
                ?.map { it.id },
        )
        blocked.value = setOf("2")
        assertEquals(
            listOf(crew.chat),
            model.state
                .first()
                .suggested.value
                ?.map { it.id },
        )
    }

    @Test
    fun `one list that failed does not hide the others`() = runTest {
        val server = Server(backgroundScope, listOf(crew), chatsFail = true)
        model(server).apply {
            load()
            settle()
            assertEquals(
                1,
                state
                    .first()
                    .suggested.value
                    ?.size,
            )
        }
        val alone = Server(backgroundScope, emptyList(), chatsFail = true)
        model(alone).apply {
            load()
            settle()
            assertIs<LoadState.Failed>(state.first().suggested)
        }
    }

    @Test
    fun `a search finds groups at once and asks the server once for people`() = runTest {
        val server = Server(backgroundScope, listOf(crew))
        val model = model(server)
        model.load()
        settle()
        model.search("f")
        settle()
        assertEquals(emptyList(), server.searches, "one letter is not enough for the server")
        model.search("fr")
        assertEquals(
            listOf(crew.chat),
            model.state
                .first()
                .found
                ?.value
                ?.map { it.id },
        )
        model.search("@fri")
        settle()
        assertEquals(listOf("fri"), server.searches)
        assertEquals(
            listOf(crew.chat, ChatID.Direct("7")),
            model.state
                .first()
                .found
                ?.value
                ?.map { it.id },
        )
        model.search("  ")
        assertNull(model.state.first().found)
    }

    @Test
    fun `a sent message is not sent again and a failed one can be`() = runTest {
        val server = Server(backgroundScope, emptyList())
        val model = model(server)
        val recipient = Recipient(maya)
        server.answer = AppResult.failure(AppError.Network.ClientError(403))
        val results = mutableListOf<OutboxMessage.Failure?>()
        model.send(Parcel("Play?"), recipient) { results += it }
        settle()
        assertEquals(SendProgress.Failed(OutboxMessage.Failure.NotAllowed), model.state.first().progress[recipient.id])
        server.answer = AppResult.success(Unit)
        repeat(3) { model.send(Parcel("Play?"), recipient) { results += it } }
        settle()
        model.send(Parcel("Play?"), recipient)
        settle()
        assertEquals(2, server.sent.size)
        assertEquals(listOf(OutboxMessage.Failure.NotAllowed, null), results)
        assertEquals(SendProgress.Sent, model.state.first().progress[recipient.id])
        assertNull(model.state.first().problem)
    }
}
