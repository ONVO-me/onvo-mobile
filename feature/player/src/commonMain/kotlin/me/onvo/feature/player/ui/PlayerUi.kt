package me.onvo.feature.player.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import me.onvo.core.text.Strings
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.Haptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.games.PersonalLinkSpot
import me.onvo.domain.play.PlayRequest
import me.onvo.feature.player.room.Pasted
import me.onvo.feature.player.room.RoomControlModel
import me.onvo.feature.player.room.RoomDraft
import me.onvo.feature.player.room.RoomFormModel
import me.onvo.feature.player.room.RoomFormState
import me.onvo.feature.player.room.SessionDesk
import me.onvo.feature.player.session.PlayNotice
import me.onvo.feature.player.session.PlayPhase
import me.onvo.feature.player.session.PlayPreferences
import me.onvo.feature.player.session.PlaySession
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.navigation.ShareRoom
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomCommand
import me.onvo.play.voice.VoiceMachine

/**
 * The interface around one running game: what a touch does, and the state all screens draw.
 * It lives as long as its game is open. [close] ends everything it started.
 *
 * @param center the few things that reach beyond this game.
 */
class PlayerUi(
    val session: PlaySession,
    private val center: Stage,
    private val haptics: Haptics,
    preferences: PlayPreferences,
    private val openAppSettings: () -> Unit,
    private val clipboard: () -> String?,
    private val isOnline: () -> Boolean,
    parent: CoroutineScope,
    private val effect: (PlayerEffect) -> Unit,
) {
    interface Stage {
        fun minimize()

        fun expand()

        fun close()

        fun openLink(
            spot: PersonalLinkSpot,
            fresh: Boolean = false,
        ) = Unit
    }

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))
    private val desk = SessionDesk(session)
    private val isMinimal =
        session.state.value.game
            ?.player
            ?.layout == GamePlayerOptions.Layout.Minimal
    private val chrome = PlayerChrome(preferences, scope, startsCollapsed = isMinimal)
    private val form = RoomFormModel(desk, haptics)
    private val control = RoomControlModel(desk, scope, haptics)

    /** The page of a game that only runs collapsed is known once its card is there. */
    private var knowsLayout = session.state.value.game != null

    val state: StateFlow<PlayerState> =
        combine(
            combine(session.state, session.chat.state, session.voice.state, ::Triple),
            combine(form.state, control.state, chrome.state, ::Triple),
        ) { (play, chat, voice), (form, control, chrome) ->
            PlayerState(
                this,
                session = play,
                chat = chat,
                voice = voice,
                form = form,
                control = control,
                chrome = chrome,
            )
        }.stateIn(
            scope,
            SharingStarted.Eagerly,
            PlayerState(
                this,
                session = session.state.value,
                chat = session.chat.state.value,
                voice = session.voice.state.value,
                form = form.state.value,
                control = control.state.value,
                chrome = chrome.state.value,
            ),
        )

    val level: StateFlow<Double> get() = session.voice.level

    suspend fun watchLevel(): Nothing = session.voice.watchLevel()

    init {
        on({ it.game }) { game -> game?.let(::gameChanged) }
        on({ it.room?.id }) { room -> roomChanged(room) }
        var panel = session.state.value.panel
        on({ it.panel }) { next ->
            chrome.panelChanged(panel, next)
            control.clearError()
            panel = next
        }
        session.voice.state
            .map { it.link == VoiceMachine.Link.Connected }
            .distinctUntilChanged()
            .onEach { if (it) voiceConnected() }
            .launchIn(scope)
        // Voice came to the room, or the room ended: there is nothing to explain any more.
        state
            .map { it.offersPlus }
            .distinctUntilChanged()
            .drop(1)
            .onEach { if (!it && session.state.value.panel == PlayerPanel.Plus) session.setPanel(null) }
            .launchIn(scope)
    }

    private fun <T> on(
        part: (PlaySessionState) -> T,
        action: (T) -> Unit,
    ) = session.state
        .map(part)
        .distinctUntilChanged()
        .onEach(action)
        .launchIn(scope)

    fun close() = scope.cancel()

    private fun gameChanged(game: Game) {
        if (!knowsLayout) {
            knowsLayout = true
            if (game.player.layout == GamePlayerOptions.Layout.Minimal) chrome.setCollapsed(true)
        }
        form.setLimits(RoomDraft.Limits(PlayerText.title(game), game.capacity, game.minPlayers, game.allowsGuests))
    }

    /** The player entered or left a room. What belonged to the last one goes. */
    private fun roomChanged(room: String?) {
        control.reset()
        if (room != null) form.forgetInvite()
    }

    private fun voiceConnected() {
        if (session.state.value.panel == null && chrome.takeVoiceHint()) hint("player.voice.inBackground", OnvoIcon.Headphones)
    }

    private fun hint(
        key: String,
        icon: OnvoIcon,
    ) = session.show(PlayNotice(Strings.text(key), icon))

    fun onIntent(intent: PlayerIntent) {
        when (intent) {
            PlayerIntent.Minimize -> center.minimize()
            PlayerIntent.Expand -> center.expand()
            // Alone there is nothing to lose. In a room the player may only want to put it away.
            PlayerIntent.Close -> if (session.room == null) end() else chrome.askToClose(true)
            PlayerIntent.LeaveAndClose -> {
                haptics.warning()
                end()
            }
            PlayerIntent.EndAndClose -> endAndClose()
            PlayerIntent.KeepPlaying -> chrome.askToClose(false)
            PlayerIntent.Reload -> {
                session.setPanel(null)
                session.reload()
            }
            is PlayerIntent.AcceptWarning -> session.acceptWarning(intent.id)
            is PlayerIntent.DecideLink -> session.decideLink(intent.yes)
            PlayerIntent.LinkShared -> session.markLinkShared()
            PlayerIntent.DismissLinkOutdated -> session.dismissLinkOutdated()
            PlayerIntent.OpenNewPersonalLink -> center.openLink(PersonalLinkSpot(session.gameId, null))
            PlayerIntent.ReloadPersonalLink -> {
                val spot = session.state.value.link?.spot ?: PersonalLinkSpot(session.gameId, null)
                session.dismissLinkOutdated()
                center.openLink(spot, fresh = true)
            }
            PlayerIntent.SharePersonalLink -> {
                val link = session.state.value.link
                val url = link?.address
                if (url != null) {
                    effect(PlayerEffect.ShareLink(url = url, title = link.title ?: session.title))
                }
            }
            is PlayerIntent.Viewport -> session.setViewport(intent.viewport)

            PlayerIntent.Wake -> chrome.wake()
            is PlayerIntent.Collapse -> {
                chrome.setCollapsed(intent.isCollapsed)
                session.setPanel(null)
            }
            is PlayerIntent.MoveControls -> {
                if (intent.corner != chrome.state.value.corner) haptics.select()
                chrome.move(intent.corner)
            }
            is PlayerIntent.Toggle -> session.setPanel(intent.panel.takeIf { it != session.state.value.panel })
            is PlayerIntent.Show -> session.setPanel(intent.panel)
            PlayerIntent.Back -> back()
            // Alone, people come first; in a room the invitation can go out at once.
            PlayerIntent.Invite -> session.setPanel(if (session.room == null) PlayerPanel.Room else PlayerPanel.Invite)
            PlayerIntent.CopyInvite -> state.value.inviteLink?.let { effect(PlayerEffect.Copy(it, isLink = true)) }
            PlayerIntent.ShareInvite -> state.value.inviteLink?.let { effect(PlayerEffect.ShareLink(it)) }
            PlayerIntent.SendInvite ->
                session.room?.let { leaveFor(PlayerEffect.ShareGame(session.gameId, ShareRoom(it.id, it.listing.name))) }
            is PlayerIntent.QuickReplies -> chrome.setQuickReplies(intent.isShown)

            PlayerIntent.DismissNotice -> session.dismissNotice()
            PlayerIntent.RunNotice -> {
                val action =
                    session.state.value.notice
                        ?.action
                session.dismissNotice()
                action?.run?.invoke()
            }
            PlayerIntent.DismissRelease -> session.dismissRelease()
            PlayerIntent.DismissEnding -> chrome.dismiss(session.state.value.ending)

            is PlayerIntent.Settings -> session.setSettings(intent.settings)
            is PlayerIntent.FloatingChat -> chrome.setFloatingChat(intent.isOn)
            is PlayerIntent.PushToTalk -> {
                chrome.setPushToTalk(intent.isOn)
                // Nobody holds the button now.
                if (intent.isOn) session.voice.setMicOpen(false)
            }
            PlayerIntent.ResetSave -> {
                haptics.warning()
                session.setPanel(null)
                session.resetSoloSave()
            }

            is PlayerIntent.EditDraft -> form.edit(intent.draft)
            is PlayerIntent.ShowOptions -> {
                form.setShowsOptions(intent.isShown)
                if (intent.isShown) scope.launch { form.loadBenefits() }
            }
            is PlayerIntent.Anonymous -> {
                haptics.select()
                form.setAnonymous(intent.isAnonymous)
            }
            is PlayerIntent.Nickname -> form.setNickname(intent.name)
            is PlayerIntent.InviteCode -> form.setInviteCode(intent.code)
            PlayerIntent.CreateRoom -> form.create()
            is PlayerIntent.OpenInvite -> form.open(intent.room)
            PlayerIntent.JoinInvite -> form.join()
            PlayerIntent.RefreshInvite -> scope.launch { form.refreshInvite() }
            PlayerIntent.ForgetInvite -> {
                form.forgetInvite()
                session.setPanel(null)
            }
            is PlayerIntent.RefreshRooms -> {
                // The first answer also says that there is no connection.
                val waits = intent.isAutomatic && !isOnline() && form.state.value.rooms != RoomFormState.Rooms.Loading
                if (!waits) scope.launch { form.refreshRooms() }
            }
            PlayerIntent.PasteInvite -> paste(clipboard().orEmpty())
            is PlayerIntent.ReturnTo -> session.joinRoom(intent.room)
            PlayerIntent.CancelEntry -> session.cancelEntry()
            PlayerIntent.LeaveRoom -> {
                haptics.thud()
                session.leaveRoom()
            }

            is PlayerIntent.Switch -> control.set(intent.item, intent.isOn)
            is PlayerIntent.Command -> control.run(intent.name, intent.command, intent.haptic)
            is PlayerIntent.Channels -> control.edit(intent.edit)
            is PlayerIntent.SwitchGame -> switchGame(intent.game)
            PlayerIntent.ClearError -> control.clearError()

            PlayerIntent.TapMic -> tapMic()
            is PlayerIntent.Talk -> {
                if (intent.isTalking) haptics.tap()
                session.voice.setMicOpen(intent.isTalking)
            }
            PlayerIntent.Listen -> session.voice.retry()
            is PlayerIntent.Silence -> session.voice.toggleSilence(intent.seat)
            is PlayerIntent.Volume -> session.voice.setVolume(intent.volume, intent.seat)
            PlayerIntent.OpenAppSettings -> openAppSettings()

            is PlayerIntent.ChatVisible -> session.chat.isVisible = intent.isVisible
            is PlayerIntent.Conversation -> session.chat.setTarget(intent.target)
            is PlayerIntent.Draft -> session.chat.setDraft(intent.text)
            is PlayerIntent.Send -> send(intent.text, intent.isQuick)
            is PlayerIntent.CopyText -> effect(PlayerEffect.Copy(intent.text))
            is PlayerIntent.HideMessages -> session.chat.setHidden(intent.seat, intent.isHidden)
            is PlayerIntent.DropFloating -> session.chat.dismissFloating(intent.id)
            is PlayerIntent.ReplyTo -> session.chat.setReply(intent.entry)
            is PlayerIntent.React -> react(intent.messageId, intent.emoji)

            PlayerIntent.ShareGame -> leaveFor(PlayerEffect.ShareGame(session.gameId))
            PlayerIntent.WriteToSupport -> effect(PlayerEffect.OpenLink(SUPPORT))
            PlayerIntent.OpenGamePage -> leaveFor(PlayerEffect.OpenGame(session.gameId))
            is PlayerIntent.OpenProfile -> leaveFor(PlayerEffect.OpenProfile(intent.person.username))
            is PlayerIntent.SignIn ->
                leaveFor(PlayerEffect.SignIn(PlayRequest(session.gameId, previewVersion = session.request.previewVersion), intent.room))
            PlayerIntent.OpenPlans -> leaveFor(PlayerEffect.Plans)
            is PlayerIntent.LoadBenefits -> scope.launch { form.loadBenefits(intent.isRefresh) }
        }
    }

    /**
     * To the page before. From the game the first one brings up the controls, because edges are
     * easily touched while playing, and the second one puts the game away.
     */
    private fun back() {
        val panel = session.state.value.panel
        when {
            panel == null && session.state.value.phase != PlayPhase.Running -> onIntent(PlayerIntent.Close)
            panel == null -> {
                chrome.openedByBack()
                session.setPanel(PlayerPanel.Settings)
            }
            chrome.state.value.isOpenedByBack && panel.isTab -> {
                session.setPanel(null)
                center.minimize()
            }
            else -> session.setPanel(chrome.state.value.back)
        }
    }

    /** The player's own sheet can also be open above a minimized game, so it closes first. */
    private fun leaveFor(next: PlayerEffect) {
        session.setPanel(null)
        effect(next)
    }

    private fun end() {
        chrome.askToClose(false)
        center.close()
    }

    private fun endAndClose() {
        haptics.warning()
        chrome.askToClose(false)
        scope.launch {
            try {
                session.perform(RoomCommand.End)
            } catch (_: PlayError) {
                // A room that is gone already is as good as ended.
            }
            center.close()
        }
    }

    private fun tapMic() {
        when (state.value.mic) {
            MicState.Plus -> session.setPanel(PlayerPanel.Plus)
            MicState.Off, MicState.Opening, MicState.Live -> session.voice.toggleMic()
            MicState.Hidden, MicState.ListenOnly -> Unit
        }
    }

    private fun paste(text: String) {
        val pasted = form.paste(text, session.gameId)
        if (pasted is Pasted.Elsewhere) leaveFor(PlayerEffect.OpenLink(pasted.address.url()))
    }

    private fun switchGame(game: Game) {
        scope.launch {
            try {
                session.switchGame(game)
            } catch (_: PlayError) {
                haptics.failure()
            }
        }
    }

    private fun react(
        messageId: String,
        emoji: String,
    ) {
        haptics.select()
        scope.launch {
            try {
                session.chat.react(messageId, emoji)
            } catch (_: PlayError) {
                haptics.failure()
            }
        }
    }

    private fun send(
        text: String,
        isQuick: Boolean,
    ) {
        val chat = session.chat
        val target = chat.state.value.target
        // Over the game nobody sees who is written to, so it is never a private conversation.
        val audience = if (isQuick) chat.state.value.quickTarget ?: return else target
        if (isQuick) chrome.setQuickReplies(false) else chat.setDraft("")
        haptics.play(Haptic.Tap)
        scope.launch {
            try {
                chat.send(text, audience)
            } catch (error: CancellationException) {
                throw error
            } catch (error: PlayError) {
                haptics.failure()
                val words = PlayerWords.errorText(error, inRoom = true)
                // The words come back, unless something new was written or the readers changed.
                val canReturn =
                    !isQuick &&
                        error.code != PlayError.sessionChanged.code &&
                        chat.state.value.let { it.draft.isEmpty() && it.target == target }
                if (canReturn) chat.setDraft(text)
                if (session.state.value.panel == PlayerPanel.Chat) {
                    effect(PlayerEffect.NotSent(text, words))
                } else {
                    session.show(PlayNotice(words, OnvoIcon.Alert, PlayNotice.Tone.Bad))
                }
            }
        }
    }

    private companion object {
        const val SUPPORT = "mailto:support@onvo.me"
    }
}
