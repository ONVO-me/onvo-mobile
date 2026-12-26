package me.onvo.feature.rooms.create

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.text
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.create.CreateContract.Effect
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.create.CreateContract.Phase
import me.onvo.feature.rooms.create.CreateContract.State
import me.onvo.feature.rooms.parts.ChoiceGameRowSkeleton
import me.onvo.feature.rooms.parts.JoinStatus
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.MembershipTopic
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.invite.RoomErrandEffect
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun ColumnScope.CreateRoot(
    game: String?,
    model: CreateViewModel = koinViewModel(key = "create/$game") { parametersOf(game) },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val dismiss = LocalSheetDismiss.current
    val toasts = LocalToasts.current
    val clipboard = koinInject<Clipboard>()
    val haptics = rememberHaptics()
    RoomErrandEffect()
    // The page of the plan opens above this sheet, and another device can change it as well.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.onIntent(Intent.RefreshPlan) }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                Effect.Close -> {
                    haptics.success()
                    dismiss?.invoke() ?: navigator.dismiss()
                }
                is Effect.OpenRoom -> navigator.present(Sheet.RoomPreview(effect.game, effect.room))
                is Effect.CopyCode -> {
                    clipboard.copy(effect.code)
                    toasts.success(Strings.text("invite.code.copied"))
                }
                is Effect.Failed -> toasts.error(effect.error.text())
            }
        }
    }
    CreateScreen(
        state,
        model::onIntent,
        onSignIn = { navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom(game)) } },
        onPlans = { navigator.present(Sheet.Membership(topic = it)) },
        onPaste = {
            val text = clipboard.paste()
            if (text.isNullOrBlank()) toasts.info(Strings.text("rooms.link.empty")) else model.onIntent(Intent.TypeLink(text))
        },
    )
}

@Composable
internal fun ColumnScope.CreateScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    onSignIn: () -> Unit,
    onPlans: (MembershipTopic) -> Unit,
    onPaste: () -> Unit,
) {
    SheetHeader(tr("rooms.create"))
    if (!state.isMember) {
        EmptyState(tr("rooms.signInToHost"), Modifier.weight(1f), EmptyArt.Rooms, message = tr("rooms.game.link.signIn")) {
            OnvoButton(tr("rooms.signIn"), onSignIn, size = ButtonSize.Large)
        }
        return
    }
    val motion = OnvoTheme.motion
    AnimatedContent(state.phase, Modifier.weight(1f), { motion.swap() }, contentKey = { it::class }) { phase ->
        when (phase) {
            Phase.Choosing -> GameChooser(state.chooser, onIntent, onPaste)
            Phase.Loading -> FormSkeleton()
            is Phase.Failed -> ErrorState(phase.error, Modifier.fillMaxSize(), onRetry = { onIntent(Intent.Retry) })
            is Phase.Ready ->
                Column(Modifier.fillMaxSize()) {
                    CreateForm(state, phase.game, onIntent, onPlans)
                    CreateBar(state, onIntent)
                }
        }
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
    val form = state.form
    if (state.isChoosingCountries && form != null) {
        CountrySheet(form.countries, state.country, { onIntent(Intent.ToggleCountry(it)) }) { onIntent(Intent.ChooseCountries(false)) }
    }
}

@Composable
private fun ColumnScope.CreateForm(
    state: State,
    game: Game,
    onIntent: (Intent) -> Unit,
    onPlans: (MembershipTopic) -> Unit,
) {
    val motion = OnvoTheme.motion
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.xl),
        Alignment.CenterHorizontally,
    ) {
        val inner = Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth()
        GameHeader(game, canChange = !state.hasErrand && state.entry == null, inner) { onIntent(Intent.ChangeGame) }
        AnimatedContent(state.entry, inner, { motion.swap() }, contentKey = { it != null }) { entry ->
            if (entry != null) {
                JoinStatus(entry, { onIntent(Intent.CancelEntry) })
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
                    state.hosted?.let { HostedRooms(it, onIntent) }
                    NewRoomFields(state, onIntent, onPlans)
                    state.benefits?.let { PlanNote(it) { onPlans(MembershipTopic.Rooms) } }
                }
            }
        }
    }
}

@Composable
private fun GameHeader(
    game: Game,
    canChange: Boolean,
    modifier: Modifier,
    onChange: () -> Unit,
) {
    val texts: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val lines = if (isLargeText()) 4 else 2
            Text(GameWords.title(game), style = OnvoTheme.type.headline, maxLines = lines, overflow = TextOverflow.Ellipsis)
            Text(GameWords.players(game), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            if (canChange) {
                Label(
                    tr("rooms.setup.changeGame"),
                    Modifier.pressable(onClick = onChange).padding(vertical = 12.dp),
                    color = OnvoTheme.colors.accent,
                )
            }
        }
    }
    val cover: @Composable () -> Unit = {
        CoverImage(game.cover, GameWords.title(game), Modifier.width(112.dp), radius = OnvoRadius.lg)
    }
    if (isLargeText()) {
        Column(modifier, Arrangement.spacedBy(OnvoSpacing.md)) {
            cover()
            texts()
        }
    } else {
        Row(modifier, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            cover()
            texts()
        }
    }
}

@Composable
private fun CreateBar(
    state: State,
    onIntent: (Intent) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterHorizontally,
    ) {
        val inner = Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth()
        val refusal = state.refusal
        if (refusal != null && state.entry == null) {
            Hint(tr(refusal), inner, OnvoIcon.Alert, HintTone.Danger)
        } else if (!state.isOnline) {
            Hint(tr("player.error.offline_device"), inner, OnvoIcon.Offline, HintTone.Warning)
        }
        OnvoButton(
            tr(if (state.entry != null) "rooms.setup.opening" else "rooms.create"),
            { onIntent(Intent.Create) },
            inner,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.entry != null,
            enabled = state.canCreate || state.entry != null,
        )
    }
}

@Composable
private fun FormSkeleton() {
    Column(Modifier.fillMaxSize().skeleton(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        ChoiceGameRowSkeleton()
        repeat(4) {
            Column(Modifier.padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(OnvoSpacing.sm)) {
                SkeletonLine(width = 90.dp)
                SkeletonBox(Modifier.fillMaxWidth().height(52.dp))
            }
        }
    }
}
