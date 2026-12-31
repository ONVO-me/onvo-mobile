package me.onvo.feature.inbox.list

import androidx.lifecycle.SavedStateHandle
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.DirectAudience
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.PreferenceKey
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.PreferencesState
import me.onvo.domain.chats.ChatID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.InboxFilter
import me.onvo.domain.live.AccountTopics
import me.onvo.domain.session.SessionState
import me.onvo.feature.inbox.FakeBadges
import me.onvo.feature.inbox.FakeChats
import me.onvo.feature.inbox.FakeFollows
import me.onvo.feature.inbox.FakeGroups
import me.onvo.feature.inbox.FakeLive
import me.onvo.feature.inbox.FakePeople
import me.onvo.feature.inbox.FakeQuestions
import me.onvo.feature.inbox.FakeSession
import me.onvo.feature.inbox.direct
import me.onvo.feature.inbox.group
import me.onvo.feature.inbox.message
import me.onvo.feature.inbox.offline
import me.onvo.feature.inbox.person
import me.onvo.feature.inbox.question
import me.onvo.feature.inbox.room

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(dispatcher)
    private val chats = FakeChats(scope)
    private val questions = FakeQuestions(scope)
    private val groups = FakeGroups()
    private val follows = FakeFollows()
    private val people = FakePeople()
    private val preferences = StubPreferences()
    private val live = FakeLive()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun screen(
        saved: SavedStateHandle = SavedStateHandle(),
        isPlus: Boolean = false,
    ) = InboxViewModel(saved, chats, groups, questions, follows, people, preferences, FakeSession(isPlus), FakeBadges(), live)
        .also { it.onIntent(InboxIntent.Visible(true)) }

    private val InboxViewModel.ids get() =
        state.value.list.rows
            .map { it.entry.id }

    private fun InboxViewModel.row(id: String) = state.value.list.rows
        .first { it.entry.id == id }

    private fun InboxViewModel.act(intent: InboxRowIntent) = onIntent(InboxIntent.Row(intent))

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher) { body() }

    private fun fill() {
        chats.directPages.rows = listOf(direct("2", at = 50), direct("3", at = 20))
        chats.groupPages.rows = listOf(group("7", at = 40))
        questions.receivedPages.rows =
            listOf(question("9", at = 30), question("8", at = 10).copy(isAnonymous = false, person = person("5")))
    }

    @Test
    fun `everything stands in one list and the chips narrow it down`() = test {
        fill()
        val screen = screen()
        assertEquals(listOf("direct:2", "group:7", "question:9", "direct:3", "question:8"), screen.ids)
        screen.onIntent(InboxIntent.Choose(InboxFilter.Chats))
        assertEquals(listOf("direct:2", "group:7", "direct:3"), screen.ids)
        screen.onIntent(InboxIntent.Choose(InboxFilter.Anonymous))
        assertEquals(listOf("question:9"), screen.ids, "A question with a name is not anonymous")
    }

    @Test
    fun `the choice survives the end of the process`() = test {
        fill()
        val saved = SavedStateHandle()
        screen(saved).onIntent(InboxIntent.Choose(InboxFilter.Groups))
        assertEquals(InboxFilter.Groups, screen(saved).state.value.filter)
    }

    @Test
    fun `an empty account and a failed read are different`() = test {
        assertEquals(
            InboxListState.Phase.Empty,
            screen()
                .state.value.list.phase,
        )
    }

    @Test
    fun `without a connection the page offers another try`() = test {
        fill()
        val pages = listOf(chats.directPages, chats.groupPages, questions.receivedPages)
        pages.forEach { it.error = AppError.Network.NoConnection() }
        val screen = screen()
        assertEquals(InboxListState.Phase.Failed, screen.state.value.list.phase)
        assertTrue(screen.state.value.list.isOffline)
        pages.forEach { it.error = null }
        screen.onIntent(InboxIntent.Retry)
        assertEquals(5, screen.ids.size)
        assertFalse(screen.state.value.list.hasProblem)
    }

    @Test
    fun `one failed source does not hide the others`() = test {
        fill()
        chats.groupPages.error = AppError.Network.ServerError(500)
        val list = screen().state.value.list
        assertEquals(InboxListState.Phase.Ready, list.phase)
        assertTrue(list.hasProblem)
        assertFalse(list.isOffline)
    }

    @Test
    fun `a long inbox loads on until everything is there`() = test {
        chats.directPages.rows = (100 downTo 1).map { direct("$it", at = it * 10) }
        questions.receivedPages.rows = (70 downTo 1).map { question("$it", at = it * 7) }
        val screen = screen()
        var rounds = 0
        while (screen.state.value.list.hasMore && rounds++ < 20) screen.onIntent(InboxIntent.LoadMore)
        assertEquals(170, screen.ids.size)
    }

    @Test
    fun `news waits until the reader comes back to the top`() = test {
        fill()
        val screen = screen()
        screen.onIntent(InboxIntent.AtTop(false))
        chats.directPages.rows = listOf(direct("3", at = 90, message = "new"), direct("2", at = 50))
        live.news.emit(AccountTopics.DirectMessages)
        assertTrue(screen.state.value.hasNews)
        assertEquals("direct:2", screen.ids.first())
        screen.onIntent(InboxIntent.AtTop(true))
        assertFalse(screen.state.value.hasNews)
        assertEquals("direct:3", screen.ids.first())
    }

    @Test
    fun `a change reads only what it is about and nothing while the page is away`() = test {
        fill()
        val screen = screen()
        val before = chats.groupPages.requests
        val direct = chats.directPages.requests
        live.news.emit(AccountTopics.DirectMessages)
        assertEquals(before, chats.groupPages.requests)
        assertEquals(direct + 1, chats.directPages.requests)
        screen.onIntent(InboxIntent.Visible(false))
        live.news.emit(AccountTopics.All)
        assertEquals(direct + 1, chats.directPages.requests)
    }

    @Test
    fun `search finds rows at once and people after a pause`() = test {
        fill()
        people.found = listOf(person("2"), person("20"), person("21"))
        follows.setBlocked("21", block = true)
        val screen = screen()
        screen.onIntent(InboxIntent.Search("u"))
        screen.onIntent(InboxIntent.Search("user2"))
        assertEquals(listOf("direct:2"), screen.ids)
        assertTrue(people.searches.isEmpty())
        advanceTimeBy(200)
        assertEquals(listOf("user2"), people.searches)
        assertEquals(
            listOf("20"),
            screen.state.value.people
                .map { it.id },
            "Known and blocked people stay away",
        )
        screen.onIntent(InboxIntent.ClearSearch)
        assertTrue(
            screen.state.value.people
                .isEmpty(),
        )
        assertEquals(5, screen.ids.size)
    }

    @Test
    fun `an archived question can come back from the toast and a refused one by itself`() = test {
        fill()
        val screen = screen()
        val asked = requireNotNull(screen.row("question:9").entry.question)
        screen.act(InboxRowIntent.SetArchived(asked, archived = true))
        assertFalse("question:9" in screen.ids)
        assertIs<InboxRowEffect.Archived>(screen.effects.first())
        questions.answer = offline
        val other = requireNotNull(screen.row("question:8").entry.question)
        screen.act(InboxRowIntent.SetArchived(other, archived = true))
        assertIs<InboxRowEffect.Refused>(screen.effects.first())
        assertTrue("question:8" in screen.ids)
    }

    @Test
    fun `nothing is deleted without an answer`() = test {
        fill()
        val screen = screen()
        val asked = requireNotNull(screen.row("question:9").entry.question)
        screen.act(InboxRowIntent.Ask(InboxConfirmation.Delete(asked)))
        assertTrue(questions.calls.isEmpty())
        screen.act(InboxRowIntent.Cancel)
        screen.act(InboxRowIntent.Confirm)
        assertTrue(questions.calls.isEmpty())
        screen.act(InboxRowIntent.Ask(InboxConfirmation.Delete(asked)))
        screen.act(InboxRowIntent.Confirm)
        assertEquals(listOf("delete 9"), questions.calls)
        assertNull(screen.state.value.confirmation)
    }

    @Test
    fun `taking a question back needs Plus`() = test {
        val free = screen()
        free.act(InboxRowIntent.AskUnsend(question("4")))
        assertEquals(InboxRowEffect.OpenPlans, free.effects.first())
        val plus = screen(isPlus = true)
        plus.act(InboxRowIntent.AskUnsend(question("4")))
        assertIs<InboxConfirmation.Unsend>(plus.state.value.confirmation)
    }

    @Test
    fun `leaving asks with the words that fit`() = test {
        fill()
        val screen = screen()
        screen.act(InboxRowIntent.AskLeave(group("7")))
        assertEquals(GroupLeaving.Owner, assertIs<InboxConfirmation.Leave>(screen.state.value.confirmation).meaning)
        screen.act(InboxRowIntent.Confirm)
        assertEquals(listOf("leave"), groups.calls)
    }

    @Test
    fun `a shared game opens its chat at the message`() = test {
        chats.directGamePages.rows = listOf(direct("2", last = message("2", null, id = "55", game = room)))
        val screen = screen()
        screen.onIntent(InboxIntent.Choose(InboxFilter.Games))
        screen.act(InboxRowIntent.Open(screen.row("share:d:55")))
        assertEquals(listOf<Pair<ChatID, String>>(ChatID.Direct("2") to "55"), chats.opened)
        assertEquals(InboxRowEffect.OpenDirect("user2"), screen.effects.first())
    }

    @Test
    fun `swiping a chat mutes and reads it`() = test {
        fill()
        val screen = screen()
        screen.act(InboxRowIntent.SetMuted(screen.row("direct:2").entry, muted = true))
        screen.act(InboxRowIntent.MarkRead(screen.row("group:7").entry))
        assertEquals(mapOf<ChatID, Boolean>(ChatID.Direct("2") to true), chats.muted.toMap())
        assertEquals(listOf<ChatID>(ChatID.Group("7")), chats.read)
    }

    @Test
    fun `signing out leaves nothing held`() = test {
        fill()
        val session = FakeSession()
        val screen = InboxViewModel(SavedStateHandle(), chats, groups, questions, follows, people, preferences, session, FakeBadges(), live)
        screen.onIntent(InboxIntent.Visible(true))
        screen.onIntent(InboxIntent.AtTop(false))
        chats.directPages.rows = emptyList()
        chats.groupPages.rows = emptyList()
        questions.receivedPages.rows = emptyList()
        session.state.value = SessionState.SignedOut
        screen.onIntent(InboxIntent.Refresh)
        assertEquals(persistentListOf(), screen.state.value.list.rows)
        assertNull(screen.state.value.viewer)
    }
}

private class StubPreferences : PreferencesRepository {
    override val preferences: StateFlow<PreferencesState> = MutableStateFlow(PreferencesState())
    override val schedules: StateFlow<LoadState<List<DailySchedule>>> = MutableStateFlow(LoadState.Idle)
    override val blockedAccounts: StateFlow<LoadState<List<BlockedAccount>>> = MutableStateFlow(LoadState.Idle)
    override val blockedWords: StateFlow<LoadState<List<String>>> = MutableStateFlow(LoadState.Idle)

    override suspend fun loadPreferences(force: Boolean): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun set(
        key: PreferenceKey,
        value: Boolean,
    ): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setDirectAudience(audience: DirectAudience): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setCountries(
        channel: CountryRule.Channel,
        rule: CountryRule,
    ): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setPrivate(isPrivate: Boolean): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setLanguage(language: String) = Unit

    override suspend fun setLinkCard(card: LinkCardStyle?): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setCreatorBadge(badge: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun loadSchedules(): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun addSchedule(
        kind: DailySchedule.Kind,
        hours: ClockHours,
    ): AppResult<DailySchedule, AppError> = error("unused")

    override suspend fun removeSchedule(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun loadBlockedAccounts(): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun unblock(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun loadBlockedWords(): EmptyResult<AppError> = AppResult.Success(Unit)

    override suspend fun setBlockedWords(words: List<String>): EmptyResult<AppError> = AppResult.Success(Unit)
}
