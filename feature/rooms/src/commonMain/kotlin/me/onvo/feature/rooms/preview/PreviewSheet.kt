package me.onvo.feature.rooms.preview

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import me.onvo.design.components.Choice
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomItem
import me.onvo.feature.rooms.directory.host
import me.onvo.feature.rooms.directory.report
import me.onvo.feature.rooms.parts.JoinStatus
import me.onvo.feature.rooms.parts.NicknameField
import me.onvo.feature.rooms.preview.PreviewContract.Effect
import me.onvo.feature.rooms.preview.PreviewContract.Intent
import me.onvo.feature.rooms.preview.PreviewContract.State
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.RoomPace
import me.onvo.shared.cards.WhileVisible
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.rooms.RoomReports
import me.onvo.shared.cards.rooms.roomTaps
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun PreviewRoot(
    game: String,
    room: String,
    model: PreviewViewModel = koinViewModel(key = "preview/$game/$room") { parametersOf(game, room) },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val dismiss = LocalSheetDismiss.current
    val haptics = rememberHaptics()
    val focus = remember { FocusRequester() }
    WhileVisible(RoomPace) { model.onIntent(Intent.Poll) }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                Effect.Close -> dismiss?.invoke() ?: navigator.dismiss()
                Effect.SignIn -> navigator.asMember(SignInReason.Join) { navigator.present(Sheet.RoomPreview(game, room)) }
                Effect.Refused -> haptics.failure()
                Effect.FocusCode -> {
                    haptics.failure()
                    // The field comes back when the wait is off the screen.
                    delay(REAPPEAR)
                    runCatching { focus.requestFocus() }
                }
            }
        }
    }
    RoomReports(navigator::report) {
        PreviewScreen(
            state,
            model::onIntent,
            onHost = { navigator.host(it) },
            onAddCountry = { navigator.open(Route.Settings(AppLink.SettingsSection.Account)) },
            codeFocus = focus,
        )
    }
}

/** Long enough for the field to be laid out again. */
private const val REAPPEAR = 120L

@Composable
internal fun PreviewScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    onHost: (Game) -> Unit,
    onAddCountry: () -> Unit,
    codeFocus: FocusRequester? = null,
) {
    val taps = roomTaps()
    Column(Modifier.background(OnvoTheme.colors.sheet)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            PreviewHeader(state, taps)
            Column(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = OnvoSize.readable)
                    .fillMaxWidth()
                    .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.lg),
                Arrangement.spacedBy(OnvoSpacing.xl),
            ) {
                PreviewFacts(state, { onIntent(Intent.Refresh) }) { game -> state.room?.let { taps.openGame(RoomItem(game, it)) } }
                val motion = OnvoTheme.motion
                AnimatedContent(state.entry, contentKey = { it != null }, transitionSpec = { motion.swap() }) { entry ->
                    if (entry != null) {
                        JoinStatus(entry, { onIntent(Intent.CancelEntry) })
                    } else {
                        Choices(state, onIntent, onAddCountry, codeFocus)
                    }
                }
                if (state.isGone) PreviewOthers(state.others)
            }
        }
        PreviewBar(state, onIntent, onHost, taps)
    }
    if (state.asksToLeave) {
        ConfirmDialog(
            tr("shell.switchGame.title", "game" to state.game?.let { GameWords.title(it) }.orEmpty()),
            tr("shell.switchGame.message"),
            tr("shell.switchGame.confirm"),
            onConfirm = { onIntent(Intent.Leave(true)) },
            onDismiss = { onIntent(Intent.Leave(false)) },
            isDestructive = true,
        )
    }
}

@Composable
private fun Choices(
    state: State,
    onIntent: (Intent) -> Unit,
    onAddCountry: () -> Unit,
    codeFocus: FocusRequester?,
) {
    val action = state.action
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        if (state.needsCode && action != RoomAction.Gone) {
            OnvoTextField(
                tr("rooms.preview.code"),
                state.code,
                { onIntent(Intent.Code(it)) },
                hint = tr("rooms.preview.code.rule"),
                error = state.refusal?.takeIf { state.hasWrongCode }?.let { tr(it) },
                isLatin = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Ascii, ImeAction.Go),
                focusRequester = codeFocus,
                onImeAction = { onIntent(Intent.Press) },
            )
        }
        if (state.choosesIdentity) {
            Identity(state, onIntent)
        } else if (state.asksForNickname) {
            Nickname(state, onIntent)
        }
        // A room that is gone says so once, above.
        if (state.refusal != null && !state.hasWrongCode && !state.isGone) {
            InfoNote(
                tr(state.refusal),
                icon = OnvoIcon.Alert,
                tone = NoteTone.Danger,
                actionTitle = tr("settings.account.country").takeIf { state.missesCountry },
                onAction = onAddCountry,
            )
        }
    }
}

@Composable
private fun Identity(
    state: State,
    onIntent: (Intent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (state.isMember) {
            Text(tr("rooms.preview.playAs"), style = OnvoTheme.type.label)
            SegmentedPills(
                state.isAnonymous,
                persistentListOf(
                    Choice(false, tr("rooms.preview.profile"), OnvoIcon.Person),
                    Choice(true, tr("rooms.preview.anonymous"), OnvoIcon.Incognito),
                ),
                { onIntent(Intent.Anonymous(it)) },
                fullWidth = true,
                label = tr("rooms.preview.playAs"),
            )
            AnimatedVisibility(state.isAnonymous, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
                Hint(tr("rooms.preview.anonymous.note"))
            }
        } else {
            Hint(tr("rooms.preview.guest"), icon = OnvoIcon.Person)
        }
        AnimatedVisibility(state.asksForNickname, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Nickname(state, onIntent, Modifier.padding(top = OnvoSpacing.sm))
        }
        Box(Modifier.padding(top = OnvoSpacing.sm)) {
            GroupedSection(isRaised = true) {
                ToggleRow(
                    tr("rooms.preview.watch"),
                    state.watchesOnly,
                    { onIntent(Intent.WatchOnly(it)) },
                    detail = tr("rooms.preview.watch.hint"),
                    icon = OnvoIcon.Eye,
                )
            }
        }
    }
}

@Composable
private fun Nickname(
    state: State,
    onIntent: (Intent) -> Unit,
    modifier: Modifier = Modifier,
) = NicknameField(state.nickname, state.hasBadNickname, { onIntent(Intent.Nickname(it)) }, modifier)
