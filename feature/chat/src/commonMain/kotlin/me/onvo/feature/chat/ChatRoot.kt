package me.onvo.feature.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.result.getOrNull
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.MediaItem
import me.onvo.design.media.rememberMediaViewer
import me.onvo.design.media.rememberPhotoPicker
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatNotice
import me.onvo.domain.chats.ImageAccess
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.chat.composer.Composer
import me.onvo.feature.chat.composer.ComposerState
import me.onvo.feature.chat.messages.ChatRow
import me.onvo.feature.chat.themes.ChatThemeSheet
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.PushTarget
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.ShareRoom
import me.onvo.navigation.Sheet
import me.onvo.platform.media.MediaFiles
import me.onvo.platform.media.PhotoSpec
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import me.onvo.shared.cards.invite.RoomErrand
import me.onvo.shared.cards.invite.RoomErrands
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.cards.picker.PickerSection
import me.onvo.shared.people.handle
import me.onvo.shared.people.rememberPeopleActions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A conversation with a person or in a group. */
@Composable
internal fun ChatRoot(target: ChatTarget) {
    val model = koinViewModel<ChatViewModel> { parametersOf(target) }
    val play = koinInject<PlayCenter>()
    val session = koinInject<SessionStore>()
    val media = koinInject<MediaFiles>()
    val navigator = LocalNavigator.current
    val viewer = rememberMediaViewer()
    val scope = rememberCoroutineScope()
    val state by model.state.collectAsStateWithLifecycle()
    val composer by model.composer.collectAsStateWithLifecycle()
    val writing by remember(composer) { composer?.state ?: MutableStateFlow(ComposerState()) }.collectAsStateWithLifecycle()
    val playing by play.nowPlaying.collectAsStateWithLifecycle()
    val stage by play.stage.collectAsStateWithLifecycle()
    val sessionState by session.state.collectAsStateWithLifecycle()
    var isResumed by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    var isThemeSheetOpen by remember { mutableStateOf(false) }
    val remaining = (Composer.MAX_PICTURES - writing.pictures.size).coerceAtLeast(1)
    val photoPicker =
        rememberPhotoPicker(max = remaining) { chosen ->
            if (chosen.isEmpty()) return@rememberPhotoPicker
            scope.launch {
                val prepared =
                    chosen.mapNotNull { item ->
                        media.preparePhoto(item, PhotoSpec.Message).getOrNull()?.let { Triple(it.bytes, it.width, it.height) }
                    }
                if (prepared.isNotEmpty()) model.onIntent(ChatIntent.PickPictures(prepared))
            }
        }
    val onPickPhoto = {
        val thread = state.thread
        val quota = thread?.quota
        when {
            thread?.images == ImageAccess.Plus -> navigator.present(Sheet.Membership(topic = MembershipTopic.Photos))
            quota != null && quota.left <= 0 -> navigator.present(Sheet.Membership(topic = MembershipTopic.Photos))
            else -> photoPicker.pick()
        }
    }
    val outside =
        rememberOutside(
            model = model,
            onPick = { picking = it },
            onPickPhoto = onPickPhoto,
            onOpenImage = { url -> viewer.open(listOf(MediaItem(url))) },
            onOpenThemes = { isThemeSheetOpen = true },
        )
    val openRoom = rememberOpenRoom()
    LifecycleResumeEffect(model) {
        isResumed = true
        model.onIntent(ChatIntent.Showing(true))
        onPauseOrDispose {
            isResumed = false
            model.onIntent(ChatIntent.Showing(false))
        }
    }
    Effects(model, openRoom, onLookApplied = { isThemeSheetOpen = false })
    FollowPush(state.chat, model::onIntent)
    ChatScreen(
        state = state,
        composer = composer,
        writing = writing,
        site = GameAddress.SITE,
        currentRoom = playing?.takeIf { it.roomId != null }?.let { it.roomName ?: it.title },
        isInFront = isResumed && stage != PlayStage.FullScreen && picking == null && !isThemeSheetOpen,
        canPlay = rememberPlayable(state.rows),
        outside = outside,
        onIntent = model::onIntent,
    )
    if (isThemeSheetOpen) {
        ChatThemeSheet(
            savedThemeId = state.thread?.theme,
            savedBackground = state.thread?.background,
            catalog = state.themes,
            recentLines = state.thread?.lines.orEmpty(),
            hasPlus = sessionState.member?.permissions?.isPlus == true,
            isApplying = state.isApplyingLook,
            onApplyTheme = { model.onIntent(ChatIntent.SetTheme(it)) },
            onApplyPhoto = { bytes, w, h -> model.onIntent(ChatIntent.SetPhotoLook(bytes, w, h)) },
            onUpgrade = {
                isThemeSheetOpen = false
                navigator.present(Sheet.Membership(topic = MembershipTopic.Themes))
            },
            onDismiss = { isThemeSheetOpen = false },
        )
    }
    val done = { picking = null }
    when (picking) {
        Picking.Card -> GamePicker({ model.onIntent(ChatIntent.Attach(it)) }, done)
        Picking.Invite -> GamePicker({ model.onIntent(ChatIntent.Attach(it)) }, done, first = PickerSection.Invite)
        Picking.Room ->
            GamePicker(
                onPick = { game -> state.thread?.let { openRoom(it.chat, it.name, game.id) } },
                onDismiss = done,
                allowsRooms = false,
                title = tr("chat.play.room"),
            )
        null -> Unit
    }
}

/** Goes to the message of a tapped push, also when its chat was open already. */
@Composable
private fun FollowPush(
    chat: ChatID?,
    onIntent: (ChatIntent) -> Unit,
) {
    val handover = LocalNavigator.current.pushedMessage
    val place by handover.value.collectAsStateWithLifecycle()
    LaunchedEffect(place, chat) {
        val isHere =
            when (val now = place) {
                is PushTarget.Place.Direct -> chat == ChatID.Direct(now.person)
                is PushTarget.Place.Group -> chat == ChatID.Group(now.group)
                null -> false
            }
        if (isHere) handover.take()?.let { onIntent(ChatIntent.GoTo(it.message)) }
    }
}

/** Opens a room of a game, whose invitation goes into the chat as soon as the room is there. */
@Composable
private fun rememberOpenRoom(): (chat: ChatID, name: String, game: String) -> Unit {
    val navigator = LocalNavigator.current
    val errands = koinInject<RoomErrands>()
    return remember(navigator, errands) {
        { chat, name, game ->
            errands.begin(RoomErrand(RoomErrand.Purpose.Chat(chat, name), game))
            navigator.present(Sheet.CreateRoom(game))
        }
    }
}

/** An invitation can become a room only while the game is still in the release it was made for. */
@Composable
private fun rememberPlayable(rows: ImmutableList<ChatRow>): (ChatRow.Message) -> Boolean {
    val games = koinInject<GamesRepository>()
    val invited =
        remember(rows) {
            rows
                .mapNotNull {
                    (it as? ChatRow.Message)
                        ?.content
                        ?.card
                        ?.takeIf { card -> card.kind == GameShareKind.Invite }
                        ?.id
                }.toSet()
        }
    // The cards load their games, so this only listens.
    val releases by remember(invited) {
        if (invited.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(
                invited.map { id ->
                    games.observe(id).map { id to it?.version }
                },
            ) { it.toMap() }
        }
    }.collectAsStateWithLifecycle(remember(invited) { invited.associateWith { games.peek(it)?.version } })
    return { row ->
        val card = row.content.card
        card != null && card.kind == GameShareKind.Invite && card.version != null && releases[card.id] == card.version
    }
}

/** Why a game is being chosen. */
internal enum class Picking {
    /** Any card: the game, an invitation or a room. */
    Card,

    /** A call for players. */
    Invite,

    /** For a room that opens at once. */
    Room,
}

@Composable
private fun Effects(
    model: ChatViewModel,
    onOpenRoom: (ChatID, String, String) -> Unit,
    onLookApplied: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics by rememberUpdatedState(rememberHaptics())
    val language by rememberUpdatedState(LocalLanguage.current)
    val people = rememberPeopleActions()
    val clipboard = koinInject<Clipboard>()
    val openRoom by rememberUpdatedState(onOpenRoom)
    val lookApplied by rememberUpdatedState(onLookApplied)
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is ChatEffect.Copy -> {
                    clipboard.copy(effect.text)
                    toasts.success(Strings.text("inbox.message.copied", language))
                }
                is ChatEffect.Say ->
                    when (effect.notice) {
                        ChatNotice.ActionFailed -> toasts.error(Strings.text("inbox.chat.actionFailed", language))
                        ChatNotice.Unavailable -> toasts.info(Strings.text("notif.unavailable", language))
                        ChatNotice.NetworkError -> toasts.error(Strings.text("toast.networkError", language))
                    }
                is ChatEffect.Report -> navigator.present(Sheet.Report(ReportKind.User, effect.userId))
                is ChatEffect.Sent -> if (effect.hasGame) haptics.success() else haptics.tap()
                is ChatEffect.Block -> {
                    haptics.warning()
                    people.setBlocked(effect.person, true)
                }
                is ChatEffect.Left -> navigator.back()
                ChatEffect.Deleted -> navigator.back()
                is ChatEffect.OpenRoom -> openRoom(effect.chat, effect.name, effect.game.id)
                ChatEffect.LookApplied -> {
                    haptics.success()
                    lookApplied()
                }
            }
        }
    }
}

@Composable
private fun rememberOutside(
    model: ChatViewModel,
    onPick: (Picking) -> Unit,
    onPickPhoto: () -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenThemes: () -> Unit,
): ChatOutside {
    val navigator = LocalNavigator.current
    val focus = LocalFocusManager.current
    val people = rememberPeopleActions()
    val play = koinInject<PlayCenter>()
    val sharing = koinInject<ShareSheet>()
    val scope = rememberCoroutineScope()
    val pick by rememberUpdatedState(onPick)
    val pickPhoto by rememberUpdatedState(onPickPhoto)
    val openImageAction by rememberUpdatedState(onOpenImage)
    val openThemesAction by rememberUpdatedState(onOpenThemes)
    return remember(model, navigator, focus, people, play, sharing, scope) {
        object : ChatOutside {
            private val state get() = model.state.value

            override fun back() = navigator.back()

            override fun openInfo() {
                when (val chat = state.chat) {
                    is ChatID.Group -> navigator.open(Route.GroupInfo(chat.groupId))
                    is ChatID.Direct -> navigator.open(Route.Profile(state.person?.handle ?: chat.userId))
                    null -> Unit
                }
            }

            override fun openPreferences() = navigator.open(Route.Settings(AppLink.SettingsSection.Inbox))

            override fun openThemes() {
                focus.clearFocus()
                openThemesAction()
            }

            override fun setMuted(isMuted: Boolean) = model.onIntent(ChatIntent.SetMuted(isMuted))

            override fun report() {
                state.person?.let { navigator.present(Sheet.Report(ReportKind.User, it.id)) }
            }

            override fun block() = model.onIntent(ChatIntent.AskBlock)

            override fun unblock() {
                state.person?.let { people.setBlocked(it, false) }
            }

            override fun leave() = model.onIntent(ChatIntent.AskLeave)

            override fun deleteChat() = model.onIntent(ChatIntent.AskDeleteDirect)

            override fun openRoom() = choose(Picking.Room)

            override fun inviteToGame() = choose(Picking.Invite)

            override fun inviteToCurrentRoom() {
                val now = play.nowPlaying.value ?: return
                val room = now.roomId ?: return
                val card = GameRef(now.gameId, GameShareKind.Room, room = room, title = now.title, image = now.imageUrl)
                model.onIntent(ChatIntent.Attach(card))
            }

            override fun attach() = choose(Picking.Card)

            override fun attachPhoto() {
                focus.clearFocus()
                pickPhoto()
            }

            /** The sheet needs the room of the keyboard. */
            private fun choose(what: Picking) {
                focus.clearFocus()
                pick(what)
            }

            override fun addPeople() = openInfo()

            override fun openStory(storyId: String) = navigator.present(Sheet.Story(storyId))

            override fun openImage(url: String) = openImageAction(url)

            override suspend fun loadLocalPicture(file: String): ByteArray? = model.loadLocalPicture(file)

            override fun share(row: ChatRow.Message) {
                val card = row.content.card
                if (card != null) {
                    val room = card.room?.let { ShareRoom(it, card.title.orEmpty()) }
                    navigator.present(Sheet.ShareGame(card.id, room))
                } else {
                    row.content.text?.let { scope.launch { sharing.shareText(it) } }
                }
            }

            override fun openPerson(username: String) = navigator.open(Route.Profile(username))

            override fun openAddress(url: String) = navigator.openUrl(url)
        }
    }
}
