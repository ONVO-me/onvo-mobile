package me.onvo.feature.stories.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import me.onvo.design.components.CharacterCount
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.stories.StoryParcel

/** Changes the words of the own story. The address of a game at their end stays where it is. */
@Composable
internal fun ColumnScope.CaptionSheet(
    state: CaptionState,
    onIntent: (CaptionIntent) -> Unit,
    focusesOnAppear: Boolean = true,
) {
    val focus = remember { FocusRequester() }
    if (focusesOnAppear) LaunchedEffect(Unit) { focus.requestFocus() }
    SheetHeader(tr("stories.edit"), onClose = { onIntent(CaptionIntent.Close) })
    Column(
        Modifier
            .weight(
                1f,
                fill = false,
            ).verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Column(Modifier.fillMaxWidth().background(OnvoTheme.colors.fill, OnvoShape.xl).padding(OnvoSpacing.lg)) {
            GrowingTextField(
                state.text,
                { onIntent(CaptionIntent.Write(it)) },
                tr("stories.captionPlaceholder"),
                Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 8,
                enabled = !state.isSaving,
                focusRequester = focus,
            )
            if (state.left <=
                50
            ) {
                CharacterCount(StoryParcel.MAX_CAPTION - state.left, StoryParcel.MAX_CAPTION, Modifier.align(Alignment.End))
            }
        }
        if (state.link != null) Hint(tr("stories.caption.linkKept"), icon = OnvoIcon.Link)
        AnimatedVisibility(state.hasFailed, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Hint(tr("stories.caption.error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, OnvoIcon.Alert, HintTone.Danger)
        }
    }
    OnvoButton(
        tr("settings.account.save"),
        { onIntent(CaptionIntent.Save) },
        Modifier.padding(OnvoSpacing.page),
        size = ButtonSize.Large,
        fullWidth = true,
        isLoading = state.isSaving,
        enabled = state.canSave || state.isSaving,
    )
    if (state.asksToDiscard) {
        ConfirmDialog(
            tr("membership.link.discardTitle"),
            message = null,
            confirmTitle = tr("membership.link.discard"),
            onConfirm = { onIntent(CaptionIntent.Discard) },
            onDismiss = { onIntent(CaptionIntent.KeepEditing) },
            isDestructive = true,
            cancelTitle = tr("membership.link.keepEditing"),
        )
    }
}
