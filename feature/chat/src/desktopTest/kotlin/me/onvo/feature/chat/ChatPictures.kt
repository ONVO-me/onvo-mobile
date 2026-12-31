package me.onvo.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.lang.reflect.Proxy
import kotlin.test.Test
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.feature.chat.composer.Composer
import me.onvo.feature.chat.messages.ChatRow
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every state, to look at. */
class ChatPictures {
    private val nowhere =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Navigator::class.java)) { _, method, _ -> error(method.name) } as Navigator

    private fun picture(
        name: String,
        specs: List<ShotSpec> = standardShots,
        write: Composer.(ChatState) -> Unit = {},
        state: SampleChats.() -> ChatState,
    ) = shoot(name, specs, theme = { spec, content -> OnvoTheme(spec.isDark, spec.language) { content() } }) {
        val language = LocalLanguage.current
        CompositionLocalProvider(LocalNavigator provides nowhere) {
            Picture(remember { SampleChats(language).state() }, write)
        }
    }

    @Test
    fun direct() {
        picture("direct", standardShots + extremeShots) { direct().shown() }
    }

    @Test
    fun group() {
        picture("group") { group().shown(unread = "m5") }
    }

    @Test
    fun troubled() {
        picture("troubled") { troubled().shown() }
    }

    @Test
    fun empty() {
        picture("empty", standardShots + extremeShots.take(2)) { empty().shown() }
        picture("empty-group", listOf(ShotSpec())) { emptyGroup().shown() }
    }

    @Test
    fun locked() {
        picture("locked-follow") { direct().copy(lock = ChatLock.MustFollow).shown() }
        picture("locked-blocked", listOf(ShotSpec())) { direct().copy(lock = ChatLock.Blocked, isBlocked = true).shown() }
    }

    @Test
    fun writing() {
        val game = Samples.game("g-2")
        picture(
            "writing",
            write = { state ->
                write("Look at the light in this one. We should go there tonight, all of us")
                state.thread
                    ?.lines
                    ?.first()
                    ?.let { answer(it.message.quote(state.person)) }
                attach(GameRef(game.id, GameShareKind.Invite, title = game.titleEn, image = game.coverUrl))
            },
        ) { direct().shown() }
        picture("editing", listOf(ShotSpec()), write = { state ->
            state.thread
                ?.lines
                ?.last()
                ?.let { edit(it) }
        }) { direct().shown() }
    }

    @Test
    fun quiet() {
        val dark = listOf(ShotSpec())
        picture("loading", dark) { empty().shown().copy(stage = ChatState.Stage.Loading) }
        picture("failed", dark) { empty().shown().copy(stage = ChatState.Stage.LoadingFailed) }
        picture("gone", dark) { emptyGroup().shown().copy(stage = ChatState.Stage.Gone) }
        picture("missing", dark) { ChatState(stage = ChatState.Stage.Missing) }
    }

    @Test
    fun questions() {
        picture("unsend", listOf(ShotSpec())) { direct().shown().copy(question = ChatQuestion.Unsend(direct().lines.last())) }
    }
}

@Composable
private fun Picture(
    state: ChatState,
    write: Composer.(ChatState) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val composer = remember { Composer(state.chat ?: ChatID.Direct(OTHER), FakeOutbox(), scope, "https://onvo.test") { null } }
    val writing by composer.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { composer.write(state) }
    ChatScreen(
        state = state,
        composer = composer,
        writing = writing,
        site = "https://onvo.test",
        currentRoom = null,
        isInFront = true,
        canPlay = {
            it.line.message.game
                ?.kind == GameShareKind.Invite
        },
        outside = NoOutside,
        onIntent = {},
    )
}

internal object NoOutside : ChatOutside {
    override fun attach() = Unit

    override fun attachPhoto() = Unit

    override fun addPeople() = Unit

    override fun share(row: ChatRow.Message) = Unit

    override fun openStory(storyId: String) = Unit

    override fun openImage(url: String) = Unit

    override suspend fun loadLocalPicture(file: String): ByteArray? = null

    override fun back() = Unit

    override fun openInfo() = Unit

    override fun openPreferences() = Unit

    override fun openThemes() = Unit

    override fun setMuted(isMuted: Boolean) = Unit

    override fun report() = Unit

    override fun block() = Unit

    override fun unblock() = Unit

    override fun leave() = Unit

    override fun deleteChat() = Unit

    override fun openRoom() = Unit

    override fun inviteToGame() = Unit

    override fun inviteToCurrentRoom() = Unit

    override fun openPerson(username: String) = Unit

    override fun openAddress(url: String) = Unit
}
