package me.onvo.feature.projects.project

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.artEdge
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.projects.StudioText

/** The play link as a code for the phone of a friend. */
@Composable
internal fun ColumnScope.CodeSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val project = state.project ?: return
    val url = state.linkUrl ?: return
    SheetHeader(tr("studio.link.title"))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
        Alignment.CenterHorizontally,
    ) {
        val note = tr("studio.link.qr.note", "title" to StudioText.title(project))
        // Cameras need dark on white, in the dark theme as well.
        Image(
            rememberQrCodePainter(url),
            note,
            Modifier
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color.White, OnvoShape.card)
                .artEdge(OnvoShape.card)
                .padding(OnvoSpacing.xl),
        )
        Text(
            note,
            Modifier.widthIn(max = 340.dp).clearAndSetSemantics {},
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        OnvoButton(
            tr("studio.link.copy"),
            { onIntent(ProjectIntent.CopyLink) },
            icon = OnvoIcon.Copy,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
}

/** Somebody else saved another listing in the meantime. The edits stay until the person decides. */
@Composable
internal fun ColumnScope.ConflictSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val isBusy = state.model.work != null
    SheetHeader(tr("studio.edit.conflict.title"), onClose = null)
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page)
            .padding(bottom = OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Text(tr("studio.edit.conflict.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        state.conflictFailure?.let { Hint(tr(it.textKey), icon = OnvoIcon.Alert, tone = HintTone.Danger) }
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            OnvoButton(
                tr("studio.edit.conflict.keep"),
                { onIntent(ProjectIntent.KeepMine) },
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = isBusy,
            )
            OnvoButton(
                tr("studio.edit.conflict.load"),
                { onIntent(ProjectIntent.LoadTheirs) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
                enabled = !isBusy,
            )
        }
    }
}
