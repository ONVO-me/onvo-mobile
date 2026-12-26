package me.onvo.feature.share

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCreator
import me.onvo.domain.games.GameManifest
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.SharePlan
import me.onvo.domain.people.Author
import me.onvo.domain.people.PeopleRepository
import me.onvo.domain.people.Profile
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.share.card.ShareCardTemplate
import me.onvo.feature.share.game.GameShareEffect
import me.onvo.feature.share.game.GameShareIntent
import me.onvo.feature.share.game.GameShareViewModel
import me.onvo.feature.share.link.MyLinkEffect
import me.onvo.feature.share.link.MyLinkIntent
import me.onvo.feature.share.link.MyLinkState
import me.onvo.feature.share.link.MyLinkViewModel
import me.onvo.feature.share.sheet.CardTarget
import me.onvo.feature.share.sheet.ShareEffect
import me.onvo.feature.share.sheet.ShareIntent
import me.onvo.feature.share.sheet.ShareState
import me.onvo.feature.share.sheet.ShareViewModel
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.navigation.ShareKind
import me.onvo.navigation.SharePerson
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.platform.share.SaveResult
import me.onvo.platform.share.ShareApp
import me.onvo.platform.share.ShareLauncher
import me.onvo.platform.system.Clipboard

@OptIn(ExperimentalCoroutinesApi::class)
class ShareViewModelTest {
    private val address = PublicAddress("https://onvo.me")
    private val maya = Author(id = "2", username = "maya")
    private val sessionState = MutableStateFlow<SessionState>(SessionState.Member(maya))
    private val session =
        object : SessionStore by unused() {
            override val state = sessionState
            override val guestAvatarUrl = MutableStateFlow<String?>(null)
        }
    private var copied: String? = null
    private val clipboard =
        object : Clipboard by unused() {
            override fun copy(text: String) {
                copied = text
            }
        }
    private val out = mutableListOf<String>()
    private var installed = emptySet<ShareApp>()
    private val launcher =
        object : ShareLauncher {
            override suspend fun share(
                text: String,
                title: String?,
                picture: ByteArray?,
            ) = out.add(text)

            override suspend fun sharePicture(
                png: ByteArray,
                title: String?,
            ) = out.add("picture")

            override fun has(app: ShareApp) = app in installed

            override suspend fun sendPicture(
                png: ByteArray,
                app: ShareApp,
            ) = has(app) && out.add(app.name)

            override suspend fun savePicture(
                png: ByteArray,
                name: String,
            ) = SaveResult.Saved.also { out += name }
        }

    @BeforeTest
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun reset() = Dispatchers.resetMain()

    // Games and rooms

    private val game = Game("rally-bay", 2, manifest = GameManifest("Rally Bay"), creator = "nora", creatorProfile = GameCreator("1"))
    private val listed = MutableStateFlow<LoadState<Room>>(LoadState.Loading)
    private val playing = MutableStateFlow<NowPlaying?>(null)
    private var refreshes = 0

    private fun gameModel(room: ShareRoom? = null) = GameShareViewModel(
        gameId = game.id,
        shared = room,
        games =
            object : GamesRepository by unused() {
                override fun peek(id: String) = game

                override fun card(id: String): Flow<LoadState<Game>> = MutableStateFlow(LoadState.Loaded(game))
            },
        rooms =
            object : RoomsRepository by unused() {
                override fun liveRoom(
                    game: String,
                    room: String,
                ) = listed

                override fun code(room: String) = "4821"

                override suspend fun refresh(game: String) = AppResult.success(persistentListOf<Room>()).also { refreshes++ }
            },
        play =
            object : PlayCenter by unused() {
                override val nowPlaying = playing
            },
        session = session,
        address = address,
        clipboard = clipboard,
        launcher = launcher,
    )

    @Test
    fun `a game is an invitation until the person wants to recommend it`() = runTest {
        val model = gameModel()
        assertEquals(
            GameShareKind.Invite,
            model.state.value.plan
                ?.kind,
        )
        model.onIntent(GameShareIntent.Copy)
        assertEquals("https://onvo.me/games/rally-bay?invite=1", copied)
        model.onIntent(GameShareIntent.ShareAs(isInvite = false))
        model.onIntent(GameShareIntent.Copy)
        assertEquals("https://onvo.me/games/rally-bay", copied)
        assertEquals("Look!", model.state.value.text("Look!"))
        model.onIntent(GameShareIntent.Write("Mine"))
        assertEquals("Mine", model.state.value.text("Look!"))
        model.onIntent(GameShareIntent.Post)
        val sheet = assertIs<Sheet.Compose>(assertIs<GameShareEffect.Open>(model.effects.first()).sheet)
        assertEquals(ShareKind.Game, sheet.draft.kind)
        assertEquals(game.id, sheet.draft.gameId)
    }

    @Test
    fun `only a public room travels as a card and everything else as its address`() = runTest {
        val id = "0a".repeat(10)
        val model = gameModel(ShareRoom(id, "Laps"))
        assertNull(model.state.value.card, "nobody knows the room yet")
        listed.value = LoadState.Loaded(Room(id, "Late laps", 8, 3, 3))
        assertEquals(
            id,
            model.state.value.card
                ?.room,
        )
        assertEquals("Late laps", model.state.value.roomName)
        listed.value = LoadState.Failed(AppError.Network.ClientError(404))
        val state = model.state.value
        assertNull(state.card)
        assertEquals(SharePlan.Note.Unlisted, state.plan?.note)
        assertEquals("Come in\nhttps://onvo.me/games/rally-bay/rooms/$id", state.text("Come in"))
        model.onIntent(GameShareIntent.Failed)
        assertEquals(1, refreshes)
        model.onIntent(GameShareIntent.CopyCode)
        assertEquals("4821", copied)
        assertTrue("4821" !in state.text("Come in"))
    }

    // Posts, profiles and pictures

    private val post = ShareItem(ShareItem.Kind.Post, SharePerson("maya"), "https://onvo.me/maya/msg/30", "Always", "Tea?")

    private fun model(
        item: ShareItem = post,
        showsCard: Boolean = false,
    ) = ShareViewModel(item, showsCard, session, address, unused<PreferencesRepository>(), clipboard, launcher)

    @Test
    fun `a question opens on its picture`() {
        assertEquals(ShareState.Side.Link, model().state.value.side)
        assertEquals(ShareState.Side.Card, model(showsCard = true).state.value.side)
        assertEquals(ShareState.Side.Card, model(post.copy(kind = ShareItem.Kind.Question, url = null)).state.value.side)
    }

    @Test
    fun `other apps get the address, with words unless it is a post`() = runTest {
        model().onIntent(ShareIntent.More("Tea? → Always"))
        model(post.copy(kind = ShareItem.Kind.Profile, url = "https://onvo.me/maya")).onIntent(ShareIntent.More("@maya"))
        assertEquals(listOf("https://onvo.me/maya/msg/30", "@maya\nhttps://onvo.me/maya"), out)
    }

    @Test
    fun `a look of Plus can be tried and not sent`() = runTest {
        val model = model(showsCard = true)
        var drawn = 0
        val picture = suspend { ImageBitmap(4, 4).also { drawn++ } }
        model.onIntent(ShareIntent.Choose(ShareCardTemplate.Aurora))
        assertTrue(model.state.value.isLocked)
        model.onIntent(ShareIntent.Send(CardTarget.Save, picture))
        assertEquals(0, drawn)
        model.onIntent(ShareIntent.Choose(ShareCardTemplate.Mono))
        model.onIntent(ShareIntent.Send(CardTarget.Save, picture))
        assertEquals(ShareEffect.Saved, model.effects.first())
        assertEquals("onvo-maya", out.single())
        model.onIntent(ShareIntent.Send(CardTarget.Instagram, picture))
        assertEquals(ShareEffect.NotInstalled("Instagram"), model.effects.first())
        assertEquals(false, model.state.value.isBusy)
    }

    // The own link

    private var asked = mutableListOf<QuestionDraft>()
    private var answer: EmptyResult<AppError> = AppResult.success(Unit)

    private fun link() = MyLinkViewModel(
        session,
        object : PeopleRepository by unused() {
            override suspend fun load(user: String): AppResult<Profile, AppError> = AppResult.success(Profile(maya.copy(bio = "Hello")))
        },
        object : QuestionsRepository by unused() {
            override suspend fun ask(draft: QuestionDraft) = answer.also { asked += draft }
        },
        address,
        clipboard,
        launcher,
    )

    @Test
    fun `the own link knows the page for questions and the bio`() {
        val state = link().state.value
        assertEquals("https://onvo.me/maya", state.url)
        assertEquals("https://onvo.me/maya#message", state.messageLink?.url)
        assertEquals("Hello", state.profile?.text)
    }

    @Test
    fun `the test question goes out once`() = runTest {
        val model = link()
        answer = AppResult.failure(AppError.Network.NoConnection())
        model.onIntent(MyLinkIntent.Test("Works?"))
        assertIs<MyLinkEffect.Failed>(model.effects.first())
        answer = AppResult.success(Unit)
        repeat(3) { model.onIntent(MyLinkIntent.Test("Works?")) }
        assertEquals(MyLinkState.Test.Sent, model.state.value.test)
        assertEquals(2, asked.size)
        assertEquals(QuestionDraft("maya", "Works?", isAnonymous = true), asked.last())
    }

    @Test
    fun `an account without a name has no code`() {
        sessionState.value = SessionState.Member(Author(id = "2", username = ""))
        val state = link().state.value
        assertNull(state.code)
        assertEquals(false, state.hasUsername)
    }
}
