package me.onvo.feature.inbox.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.text
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatGroup
import me.onvo.shared.people.picker.PeoplePickerContent
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Makes a group, or adds people to the one with [groupId]. */
@Composable
internal fun GroupEditorSheet(
    groupId: String?,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit = {},
) {
    val model = koinViewModel<GroupEditorViewModel>(key = "editor-$groupId") { parametersOf(groupId) }
    val state by model.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language by rememberUpdatedState(LocalLanguage.current)
    val close by rememberUpdatedState(onDismiss)
    val created by rememberUpdatedState(onCreated)
    LaunchedEffect(model) {
        model.onIntent(GroupEditorIntent.Appeared)
        model.effects.collect { effect ->
            when (effect) {
                is GroupEditorEffect.Created -> {
                    haptics.play(Haptic.Success)
                    created(effect.groupId)
                }
                GroupEditorEffect.Added -> {
                    haptics.play(Haptic.Success)
                    close()
                }
                is GroupEditorEffect.Failed -> toasts.error(effect.error.text())
            }
        }
    }
    OnvoSheet(onDismiss, SheetStyle.Tall, canDismiss = !state.isSending) { GroupEditorPage(state, model::onIntent) }
}

@Composable
internal fun ColumnScope.GroupEditorPage(
    state: GroupEditorState,
    onIntent: (GroupEditorIntent) -> Unit,
) {
    SheetHeader(
        tr(if (state.isNew) "inbox.list.newGroup" else "inbox.group.add"),
        subtitle = tr(if (state.isNew) "inbox.group.createHint" else "inbox.group.addHint"),
    )
    PeoplePickerContent(
        state = state.people,
        onSearch = { onIntent(GroupEditorIntent.Search(it)) },
        onToggle = { onIntent(GroupEditorIntent.Toggle(it)) },
        onRetry = { onIntent(GroupEditorIntent.RetryPeople) },
        modifier = Modifier.weight(1f),
        hint = tr("inbox.group.noPeople"),
        header =
            if (state.isNew) {
                {
                    OnvoTextField(
                        text = state.name,
                        onTextChange = { onIntent(GroupEditorIntent.Name(it)) },
                        label = tr("inbox.group.name"),
                        limit = ChatGroup.MAX_NAME_LENGTH,
                    )
                }
            } else {
                null
            },
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        AnimatedVisibility(state.wasRefused) {
            Text(
                tr("inbox.group.addFailed"),
                Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.danger,
                textAlign = TextAlign.Center,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            val count = state.people.picked.size
            val spoken = tr("inbox.group.picked", "count" to count, "max" to state.room.most)
            Text(
                OnvoFormat.leftToRight("$count / ${state.room.most}"),
                Modifier.clearAndSetSemantics { contentDescription = spoken },
                style = OnvoTheme.type.label.copy(fontFeatureSettings = "tnum"),
                color = OnvoTheme.colors.textSecondary,
            )
            OnvoButton(
                tr(if (state.isNew) "inbox.group.create" else "inbox.group.add"),
                { onIntent(GroupEditorIntent.Send) },
                Modifier.weight(1f),
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = state.isSending,
                enabled = state.isReady || state.isSending,
            )
        }
    }
}
