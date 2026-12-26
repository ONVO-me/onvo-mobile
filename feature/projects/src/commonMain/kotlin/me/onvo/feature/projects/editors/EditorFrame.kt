package me.onvo.feature.projects.editors

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.projects.StudioText
import me.onvo.feature.projects.project.EditorKind
import me.onvo.feature.projects.project.EditorState
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectState

/**
 * The frame of the four editors: close, the form, and Save within reach of the thumb. Nothing on
 * the project page changes before the server has the edits.
 */
@Composable
internal fun ColumnScope.EditorSheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
    pictureOf: (file: String) -> String?,
) {
    val editor = state.editor ?: return
    val isBusy = state.model.work != null
    val scroll = rememberScrollState()
    SheetHeader(tr(editor.kind.titleKey))
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(scroll)
            .padding(horizontal = OnvoSpacing.page)
            .padding(top = OnvoSpacing.sm, bottom = OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
            Column(Modifier.fillMaxWidth().resting(isBusy), Arrangement.spacedBy(OnvoSpacing.xl)) {
                EditorContent(state, editor, scroll, onIntent, pictureOf)
            }
            Text(tr("studio.edit.private"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
    SaveBar(state, editor, onIntent)
}

@Composable
private fun EditorContent(
    state: ProjectState,
    editor: EditorState,
    scroll: ScrollState,
    onIntent: (ProjectIntent) -> Unit,
    pictureOf: (file: String) -> String?,
) {
    val form = state.form ?: return
    when (editor.kind) {
        EditorKind.Details -> DetailsEditor(form, editor, onIntent)
        EditorKind.Artwork -> ArtworkEditor(state, editor, scroll, onIntent, pictureOf)
        EditorKind.Players -> PlayersEditor(form, editor, onIntent)
        EditorKind.Display -> DisplayEditor(form, onIntent)
    }
}

/** The form stands still while it is saved. */
private fun Modifier.resting(isResting: Boolean): Modifier = if (!isResting) {
    this
} else {
    alpha(0.5f).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

@Composable
private fun SaveBar(
    state: ProjectState,
    editor: EditorState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val work = state.model.work
    Hairline()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterHorizontally,
    ) {
        val note: Triple<String, OnvoIcon, HintTone>? =
            when {
                work != null -> Triple(StudioText.work(work), OnvoIcon.Clock, HintTone.Neutral)
                editor.failure != null -> Triple(tr(editor.failure.textKey), OnvoIcon.Alert, HintTone.Danger)
                !state.isOnline -> Triple(tr("studio.error.connection"), OnvoIcon.Offline, HintTone.Warning)
                else -> null
            }
        val motion = OnvoTheme.motion
        // Progress only changes its number. The rest fades over.
        AnimatedContent(
            note,
            transitionSpec = { motion.swap() },
            contentKey = { it?.second },
            contentAlignment = Alignment.Center,
        ) { shown ->
            if (shown != null) {
                Hint(shown.first, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, shown.second, shown.third)
            }
        }
        OnvoButton(
            tr("studio.edit.save"),
            { onIntent(ProjectIntent.SaveEditor) },
            Modifier.widthIn(max = OnvoSize.readable),
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = work != null,
            enabled = state.isOnline && state.model.hasEdits && !editor.isReading,
        )
    }
}

/** Title and content of one part of an editor. */
@Composable
internal fun EditorPart(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
    PartTitle(title, note)
    content()
}

@Composable
internal fun PartTitle(
    title: String,
    note: String? = null,
    modifier: Modifier = Modifier,
) = Column(modifier, Arrangement.spacedBy(2.dp)) {
    Text(title, Modifier.semantics { heading() }, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
    if (note != null) Text(note, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
}
