package me.onvo.feature.studio.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.studio.SheetActions
import me.onvo.feature.studio.readable
import me.onvo.upload.GameUpload

/** Turns files into a private build. Nothing is shared or published here. */
@Composable
internal fun ColumnScope.ImportSheet(
    state: ImportState,
    onIntent: (ImportIntent) -> Unit,
    picking: FilePicking,
    onChooseProject: () -> Unit,
    onChooseCover: () -> Unit,
) {
    var question by rememberSaveable { mutableStateOf<Question?>(null) }
    val upload = state.upload
    SheetHeader(tr("studio.upload.intro"))
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.readable().padding(bottom = OnvoSpacing.xl), Arrangement.spacedBy(OnvoSpacing.xl)) {
            if (upload != null) {
                Box(Modifier.cardSurface(isRaised = true)) { UploadProgress(upload) }
            } else {
                ImportStage(state.files, picking, onIntent)
                if (state.game != null) ImportDetails(state, onIntent, onChooseProject, onChooseCover) else Help()
            }
        }
    }
    if (upload != null) {
        SheetActions { UploadActions(upload, onIntent) { question = it } }
    } else if (state.game != null) {
        SheetActions { SendAction(state, onIntent) }
    }
    Questions(question, onIntent) { question = null }
}

internal enum class Question { Stop, Forget }

@Composable
private fun Questions(
    question: Question?,
    onIntent: (ImportIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    when (question) {
        null -> Unit
        Question.Stop ->
            ConfirmDialog(
                title = tr("studio.upload.cancel.title"),
                message = tr("studio.android.upload.stop.body"),
                confirmTitle = tr("studio.upload.cancel.confirm"),
                cancelTitle = tr("studio.upload.cancel.keep"),
                isDestructive = true,
                onConfirm = {
                    onDismiss()
                    onIntent(ImportIntent.Stop)
                },
                onDismiss = onDismiss,
            )
        Question.Forget ->
            ConfirmDialog(
                title = tr("studio.android.upload.forget.title"),
                message = tr("studio.android.upload.forget.body"),
                confirmTitle = tr("studio.android.upload.forget"),
                isDestructive = true,
                onConfirm = {
                    onDismiss()
                    onIntent(ImportIntent.Forget)
                },
                onDismiss = onDismiss,
            )
    }
}

@Composable
private fun UploadActions(
    upload: GameUpload,
    onIntent: (ImportIntent) -> Unit,
    onAsk: (Question) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (upload.isRunning) {
            if (upload.rest != null) {
                OnvoButton(
                    tr("studio.upload.continue"),
                    { onIntent(ImportIntent.GoOn) },
                    icon = OnvoIcon.Refresh,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
            OnvoButton(
                tr("studio.upload.cancel.confirm"),
                { onAsk(Question.Stop) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
            )
        } else {
            OnvoButton(
                tr("studio.android.upload.goOn"),
                { onIntent(ImportIntent.GoOn) },
                icon = OnvoIcon.Refresh,
                size = ButtonSize.Large,
                fullWidth = true,
            )
            OnvoButton(
                tr("studio.android.upload.forget"),
                { onAsk(Question.Forget) },
                kind = ButtonKind.Destructive,
                size = ButtonSize.Large,
                fullWidth = true,
            )
        }
    }
}

@Composable
private fun SendAction(
    state: ImportState,
    onIntent: (ImportIntent) -> Unit,
) {
    val isOnline = LocalIsOnline.current
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (!isOnline) {
            Hint(tr("studio.error.connection"), icon = OnvoIcon.Offline, tone = HintTone.Warning)
        } else if (!state.isMember) {
            Hint(tr("studio.android.upload.member"), icon = OnvoIcon.Lock)
        }
        OnvoButton(
            tr(if (state.target == ImportState.Target.New) "studio.upload.actionCreate" else "studio.upload.action"),
            { onIntent(ImportIntent.Send) },
            icon = OnvoIcon.Upload,
            size = ButtonSize.Large,
            fullWidth = true,
            enabled = state.canSend && isOnline,
        )
    }
}

@Composable
private fun Help() {
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
        Text(tr("studio.upload.help"), Modifier.semantics { heading() }, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
        Text(
            tr("studio.upload.help.body", "size" to limitText()),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
        )
    }
}
