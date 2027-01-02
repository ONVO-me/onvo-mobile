package me.onvo.feature.studio.fresh

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameLimits
import me.onvo.feature.studio.brandGlow
import me.onvo.feature.studio.readable
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun ColumnScope.NewGameRoot() {
    val model = koinViewModel<NewGameViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is NewGameEffect.Open -> {
                    haptics.play(Haptic.Success)
                    navigator.dismiss()
                    navigator.open(Route.Project(effect.game))
                }
                NewGameEffect.Failed -> haptics.play(Haptic.Failure)
            }
        }
    }
    NewGameSheet(
        state,
        model::onIntent,
        onIdea = {
            navigator.dismiss()
            navigator.open(Route.Create)
        },
        onFiles = {
            navigator.dismiss()
            navigator.present(Sheet.ImportGame())
        },
    )
}

/** The three ways to begin: with an idea, with files, or with an empty page. */
@Composable
internal fun ColumnScope.NewGameSheet(
    state: NewGameState,
    onIntent: (NewGameIntent) -> Unit,
    onIdea: () -> Unit,
    onFiles: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    LaunchedEffect(state.isNaming) {
        if (!state.isNaming) return@LaunchedEffect
        focus.requestFocus()
        // Follow AnimatedVisibility and IME opening so both the title field and Create button scroll clear of the keyboard.
        withTimeoutOrNull(800.milliseconds) {
            snapshotFlow { scroll.maxValue }
                .collectLatest { max -> if (max > 0) scroll.animateScrollTo(max) }
        }
    }
    SheetHeader(tr("studio.new.title"))
    Column(
        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.readable().padding(bottom = OnvoSpacing.xl), Arrangement.spacedBy(OnvoSpacing.md)) {
            IdeaHero(enabled = !state.isCreating, onIdea)
            GroupedSection(isRaised = true) {
                ActionRow(
                    tr("studio.new.files"),
                    onFiles,
                    detail = tr("studio.new.files.body"),
                    icon = OnvoIcon.Upload,
                    accessory = RowAccessory.Chevron,
                    enabled = !state.isCreating,
                )
                if (!state.isNaming) {
                    ActionRow(
                        tr("studio.new.empty"),
                        { onIntent(NewGameIntent.StartNaming) },
                        detail = tr("studio.new.empty.body"),
                        icon = OnvoIcon.Document,
                        accessory = RowAccessory.Chevron,
                    )
                }
            }
            AnimatedVisibility(state.isNaming) { Naming(state, onIntent, focus) }
        }
    }
}

/** Starting from an idea in Build is the primary hero card in ONVO 4.0.1. */
@Composable
private fun IdeaHero(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .pressable(enabled = enabled, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .cardSurface(isRaised = true)
            .clip(OnvoShape.card)
            .brandGlow(0f, 0f, radius = 280.dp)
            .padding(OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        Box(Modifier.size(60.dp).background(OnvoTheme.colors.action, OnvoShape.xl), Alignment.Center) {
            Icon(OnvoIcon.Sparkles, null, size = 28.dp, tint = OnvoTheme.colors.onAction)
        }
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
            Text(tr("studio.new.agent"), style = OnvoTheme.type.title2, color = OnvoTheme.colors.text)
            Text(tr("studio.new.agent.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun Naming(
    state: NewGameState,
    onIntent: (NewGameIntent) -> Unit,
    focus: FocusRequester,
) {
    val isOnline = LocalIsOnline.current
    Column(Modifier.padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.md)) {
        OnvoTextField(
            tr("studio.brief.name"),
            state.title,
            { onIntent(NewGameIntent.Rename(it)) },
            Modifier.focusRequester(focus),
            prompt = tr("studio.new.untitled"),
            error = state.problem?.let { tr(it) },
            limit = GameLimits.title,
            enabled = !state.isCreating,
        )
        OnvoButton(
            tr("studio.new.create"),
            { onIntent(NewGameIntent.Create) },
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isCreating,
            enabled = isOnline,
        )
        if (!isOnline) Hint(tr("studio.error.connection"), icon = OnvoIcon.Offline, tone = HintTone.Warning)
    }
}
