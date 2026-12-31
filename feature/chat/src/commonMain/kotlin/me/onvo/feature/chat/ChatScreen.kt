package me.onvo.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.rememberLiftState
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatQuote
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.GroupLeaving
import me.onvo.domain.chats.MessageAction
import me.onvo.feature.chat.composer.ChatRequestBar
import me.onvo.feature.chat.composer.Composer
import me.onvo.feature.chat.composer.ComposerBar
import me.onvo.feature.chat.composer.ComposerState
import me.onvo.feature.chat.header.ChatHeader
import me.onvo.feature.chat.header.ChatHeaderActions
import me.onvo.feature.chat.menu.MessageMenu
import me.onvo.feature.chat.messages.ChatRow
import me.onvo.feature.chat.messages.ChatScene
import me.onvo.feature.chat.messages.ChatScroll
import me.onvo.feature.chat.messages.MessageHandler
import me.onvo.feature.chat.messages.MessageLinks
import me.onvo.feature.chat.messages.MessageList
import me.onvo.feature.chat.messages.rememberChatScroll
import me.onvo.feature.chat.themes.ChatGround
import me.onvo.feature.chat.themes.ChatLook
import me.onvo.feature.chat.themes.LocalChatLook
import me.onvo.feature.chat.themes.ProvideChatLook

/** What a chat needs from the rest of the app, besides its own view model. */
internal interface ChatOutside :
    ChatHeaderActions,
    MessageLinks {
    fun attach()

    fun attachPhoto()

    fun addPeople()

    fun share(row: ChatRow.Message)

    fun openStory(storyId: String)

    fun openImage(url: String)

    suspend fun loadLocalPicture(file: String): ByteArray?
}

/** A conversation, from a state alone. */
@Composable
internal fun ChatScreen(
    state: ChatState,
    composer: Composer?,
    writing: ComposerState,
    site: String,
    currentRoom: String?,
    /** Nothing of the app lies over the chat. */
    isInFront: Boolean,
    canPlay: (ChatRow.Message) -> Boolean,
    outside: ChatOutside,
    onIntent: (ChatIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thread = state.thread
    val activeSkin = remember(state.themes, thread?.theme) { state.themes.byId(thread?.theme) }
    val activeBackground = thread?.background
    val scroll = rememberChatScroll()
    val lift = rememberLiftState()
    var held by remember { mutableStateOf<String?>(null) }
    val intent by rememberUpdatedState(onIntent)
    val out by rememberUpdatedState(outside)
    val haptics by rememberUpdatedState(rememberHaptics())
    val handler =
        remember {
            object : MessageHandler {
                override fun act(
                    line: ChatLine,
                    action: MessageAction,
                ) = intent(ChatIntent.Act(line, action))

                override fun react(
                    line: ChatLine,
                    emoji: String,
                ) {
                    haptics.select()
                    intent(ChatIntent.React(line, emoji))
                }

                override fun showQuoted(quote: ChatQuote) = intent(ChatIntent.ShowQuoted(quote))

                override fun lift(
                    row: ChatRow.Message,
                    bounds: Rect,
                ) {
                    lift.lift(row.key, bounds)
                    held = row.key
                }

                override fun openStory(storyId: String) = out.openStory(storyId)

                override fun openImage(url: String) = out.openImage(url)

                override suspend fun loadLocalPicture(file: String): ByteArray? = out.loadLocalPicture(file)

                override fun openPerson(username: String) = out.openPerson(username)

                override fun openAddress(url: String) = out.openAddress(url)
            }
        }
    val scene = remember(thread, site) { thread?.let { ChatScene.of(it, site) } ?: ChatScene(site = site) }
    ReportReading(state, scroll, isInFront, onIntent)
    ProvideChatLook(activeSkin, activeBackground) {
        val look = LocalChatLook.current ?: ChatLook.of(null)
        OnvoPage(
            modifier = modifier,
            topBar = {
                Column {
                    ChatHeader(state, scroll.bar, currentRoom, outside)
                    OfflineBanner()
                }
            },
            bottomBar = { ChatFoot(state, composer, writing, scroll, outside, onIntent) },
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                ChatGround(look, Modifier.fillMaxSize())
                AnimatedContent(
                    targetState = state.stage,
                    contentKey = { if (it in quiet) it else ChatState.Stage.Ready },
                    transitionSpec = { fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade()) },
                    label = "stage",
                ) { stage ->
                    if (thread != null && stage !in quiet) {
                        MessageList(
                            thread = thread,
                            rows = state.rows,
                            scene = scene,
                            unread = state.unread,
                            scroll = scroll,
                            lift = lift,
                            handler = handler,
                            canPlay = canPlay,
                            onLoadOlder = { onIntent(ChatIntent.LoadOlder) },
                            onAppeared = { onIntent(ChatIntent.Appeared(it)) },
                            padding = padding,
                        )
                    } else {
                        QuietStage(stage, thread, composer, padding, outside, onIntent)
                    }
                }
            }
        }
        val row = held?.let { key -> state.rows.firstOrNull { it.key == key } } as? ChatRow.Message
        if (row != null && !row.line.message.removed) {
            MessageMenu(lift, row, scene, canPlay(row), handler, outside::share) { held = null }
        } else if (held != null) {
            // The message went away while its menu was open.
            LaunchedEffect(held) { held = null }
        }
    }
    Questions(state, onIntent)
    if (thread != null) Announcement(thread, isInFront)
}

/** TalkBack reads what arrives while somebody is in the chat. */
@Composable
private fun Announcement(
    thread: ChatThreadState,
    isInFront: Boolean,
) {
    val newest = thread.lines.lastOrNull()
    val before = remember { arrayOf(newest?.id) }
    var words by remember { mutableStateOf("") }
    val someone = tr("inbox.someone")
    val attachment = tr("dm.attachment")
    LaunchedEffect(newest?.id) {
        if (newest == null || newest.id == before[0]) return@LaunchedEffect
        val isFirst = before[0] == null
        before[0] = newest.id
        if (isFirst || newest.isMine || newest.message.removed || !isInFront) return@LaunchedEffect
        val message = newest.message
        words = (thread.author(message)?.name ?: someone) + ": " + (message.body?.ifBlank { null } ?: message.game?.title ?: attachment)
    }
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = words
        },
    )
}

/** Stages without a list. */
private val quiet =
    setOf(
        ChatState.Stage.Finding,
        ChatState.Stage.Missing,
        ChatState.Stage.FindingFailed,
        ChatState.Stage.Loading,
        ChatState.Stage.LoadingFailed,
        ChatState.Stage.Gone,
        ChatState.Stage.Empty,
    )

@Composable
private fun QuietStage(
    stage: ChatState.Stage,
    thread: ChatThreadState?,
    composer: Composer?,
    padding: PaddingValues,
    outside: ChatOutside,
    onIntent: (ChatIntent) -> Unit,
) {
    when (stage) {
        ChatState.Stage.Finding, ChatState.Stage.Loading -> ChatSkeleton(padding)
        ChatState.Stage.Empty -> if (thread != null) EmptyChat(thread, padding, { composer?.write(it) }, outside::attach)
        else -> {
            val isGone = stage == ChatState.Stage.Gone
            val isMissing = stage == ChatState.Stage.Missing
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (isGone || isMissing) {
                    EmptyState(
                        tr(if (isGone) "inbox.group.gone" else "notif.unavailable"),
                        art = if (isGone) EmptyArt.Locked else EmptyArt.Search,
                    ) { OnvoButton(tr("inbox.question.back"), outside::back, kind = ButtonKind.Secondary) }
                } else {
                    ErrorState(thread?.error, onRetry = { onIntent(ChatIntent.Retry) }, message = tr("inbox.chat.loadFailed"))
                }
            }
        }
    }
}

/** The composer, or why there is none, with the buttons that float above it. */
@Composable
private fun ChatFoot(
    state: ChatState,
    composer: Composer?,
    writing: ComposerState,
    scroll: ChatScroll,
    outside: ChatOutside,
    onIntent: (ChatIntent) -> Unit,
) {
    val thread = state.thread
    val canvas = LocalChatLook.current?.ground ?: OnvoTheme.colors.canvas
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(Brush.verticalGradient(0f to canvas.copy(alpha = 0f), 0.4f to canvas.copy(alpha = 0.8f), 1f to canvas)) }
            .windowInsetsPadding(
                WindowInsets.safeDrawing.union(WindowInsets.ime).only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = ChatLayout.column)
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.md, vertical = OnvoSpacing.sm),
        ) {
            if (state.stage == ChatState.Stage.Ready && thread != null) {
                Box(Modifier.floatsAbove().align(Alignment.End)) { ScrollButtons(thread, scroll, onIntent) }
            }
            when {
                thread == null -> Unit
                thread.isRequest && thread.lock == null && (state.stage == ChatState.Stage.Ready || state.stage == ChatState.Stage.Empty) ->
                    ChatRequestBar(
                        person = thread.person,
                        isAccepting = state.isAcceptingRequest,
                        onDelete = { onIntent(ChatIntent.AskDeleteDirect) },
                        onAccept = { onIntent(ChatIntent.AcceptRequest) },
                    )
                state.hasComposer && composer != null ->
                    ComposerBar(
                        composer = composer,
                        state = writing,
                        thread = thread,
                        onAttach = outside::attach,
                        onAttachPhoto = outside::attachPhoto,
                        loadLocalBytes = outside::loadLocalPicture,
                        onRemovePicture = { onIntent(ChatIntent.RemovePicture(it)) },
                        onSubmit = { onIntent(ChatIntent.Submit) },
                    )
                thread.lock != null && (state.stage == ChatState.Stage.Ready || state.stage == ChatState.Stage.Empty) ->
                    ChatLockBar(thread.lock ?: return@Column, thread.person, outside::addPeople)
            }
        }
    }
}

/** Stands above its place without taking any height, so nothing moves when it comes and goes. */
private fun Modifier.floatsAbove(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    layout(placeable.width, 0) { placeable.place(0, -placeable.height) }
}

/** Back to the newest message, with the number of what came since, and up to an unread mention. */
@Composable
private fun ScrollButtons(
    thread: ChatThreadState,
    scroll: ChatScroll,
    onIntent: (ChatIntent) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lines by rememberUpdatedState(thread.lines)
    // The newest line that was on the screen. What came after it is news.
    var seen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.lowestKey }.collect { key ->
            if (lines.indexOfFirst { it.id == key } > lines.indexOfFirst { it.id == seen }) seen = key as? String
        }
    }
    val count = if (scroll.isAtEnd) 0 else thread.newerThan(seen)
    Column(
        Modifier.padding(bottom = OnvoSpacing.md),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        Floating(thread.mention != null) {
            IconButton(
                OnvoIcon.Mention,
                tr("inbox.chat.jumpMention"),
                { onIntent(ChatIntent.ShowMention) },
                surface = IconButtonSurface.Action,
            )
        }
        Floating(!scroll.isAtEnd) {
            val news = tr("chat.newer", "count" to count)
            IconButton(
                OnvoIcon.ArrowDown,
                tr("inbox.chat.latest"),
                { scope.launch { scroll.toEnd() } },
                Modifier.semantics {
                    if (count > 0) {
                        contentDescription = news
                        liveRegion = LiveRegionMode.Polite
                    }
                },
                surface = IconButtonSurface.Glass,
                badge = count,
            )
        }
    }
}

@Composable
private fun Floating(
    isVisible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        isVisible,
        enter = fadeIn(OnvoMotion.fade()) + scaleIn(OnvoMotion.control(), 0.7f),
        exit = fadeOut(OnvoMotion.fade()) + scaleOut(OnvoMotion.control(), 0.7f),
    ) { content() }
}

/** The other side sees what was read, so the newest message has to be on a screen that somebody looks at. */
@Composable
private fun ReportReading(
    state: ChatState,
    scroll: ChatScroll,
    isInFront: Boolean,
    onIntent: (ChatIntent) -> Unit,
) {
    val window = LocalWindowInfo.current
    val isReady by rememberUpdatedState(state.stage == ChatState.Stage.Ready && isInFront)
    val intent by rememberUpdatedState(onIntent)
    LaunchedEffect(scroll, window) {
        snapshotFlow { isReady && window.isWindowFocused && scroll.isAtEnd && scroll.list.layoutInfo.totalItemsCount > 0 }
            .collect { intent(ChatIntent.Reading(it)) }
    }
}

/** Asks before something that can not be taken back. */
@Composable
private fun Questions(
    state: ChatState,
    onIntent: (ChatIntent) -> Unit,
) {
    val question = state.question ?: return
    val confirm = { onIntent(ChatIntent.Confirm(question)) }
    val cancel = { onIntent(ChatIntent.Cancel) }
    when (question) {
        is ChatQuestion.Unsend ->
            ConfirmDialog(
                tr("inbox.message.unsendTitle"),
                tr("inbox.message.unsendText"),
                tr("sent.unsend"),
                confirm,
                cancel,
                isDestructive = true,
            )
        ChatQuestion.Block ->
            ConfirmDialog(
                tr("confirm.blockTitle", "username" to state.person?.username.orEmpty()),
                tr("inbox.chat.blockText"),
                tr("confirm.block"),
                confirm,
                cancel,
                isDestructive = true,
            )
        ChatQuestion.Leave ->
            ConfirmDialog(
                tr("inbox.group.leave"),
                tr(
                    when (state.leaving) {
                        GroupLeaving.Member -> "inbox.group.leaveText"
                        GroupLeaving.Owner -> "inbox.group.leaveOwner"
                        GroupLeaving.Last -> "inbox.group.leaveLast"
                    },
                ),
                tr("inbox.group.leave"),
                confirm,
                cancel,
                isDestructive = true,
            )
        ChatQuestion.DeleteDirect ->
            ConfirmDialog(
                tr("inbox.row.deleteTitle"),
                tr("inbox.row.deleteText", "name" to state.person?.name.orEmpty()),
                tr("confirm.delete"),
                confirm,
                cancel,
                isDestructive = true,
            )
    }
}
