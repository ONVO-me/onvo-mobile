package me.onvo.feature.rooms.report

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalSheetDismiss
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameLimits
import me.onvo.feature.rooms.parts.RoomText
import me.onvo.feature.rooms.report.ReportContract.Intent
import me.onvo.feature.rooms.report.ReportContract.State
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun ReportRoot(
    game: String,
    room: String,
    name: String,
    model: ReportViewModel = koinViewModel(key = "report/$room") { parametersOf(game, room) },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val dismiss = LocalSheetDismiss.current
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(state.hasFailed) { if (state.hasFailed) haptics.failure() }
    LaunchedEffect(model) {
        model.effects.collect {
            haptics.success()
            toasts.success(Strings.text("games.report.done"))
            dismiss?.invoke() ?: navigator.dismiss()
        }
    }
    ReportScreen(state, name, model::onIntent, focus)
}

@Composable
internal fun ReportScreen(
    state: State,
    name: String,
    onIntent: (Intent) -> Unit,
    focus: FocusRequester? = null,
) {
    SheetHeader(tr("games.report.room"), subtitle = RoomText.isolated(name))
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.xl),
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Text(tr("games.report.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(OnvoShape.xl)
                .background(OnvoTheme.colors.fill)
                .padding(OnvoSpacing.lg),
        ) {
            GrowingTextField(
                state.text,
                { onIntent(Intent.Write(it)) },
                tr("rooms.report.prompt"),
                Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 10,
                enabled = !state.isSending,
                focusRequester = focus,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (state.hasFailed) Hint(tr("games.report.failed"), icon = OnvoIcon.Alert, tone = HintTone.Danger)
            }
            CharacterCount(state.text.length, GameLimits.reportReason)
        }
        OnvoButton(
            tr("games.report.send"),
            { onIntent(Intent.Send) },
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isSending,
            enabled = state.canSend || state.isSending,
        )
    }
}
