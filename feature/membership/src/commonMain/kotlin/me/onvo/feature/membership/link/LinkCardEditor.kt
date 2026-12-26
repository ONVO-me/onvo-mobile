package me.onvo.feature.membership.link

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.components.Card
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.LinkCardStyle
import me.onvo.navigation.MembershipTopic
import me.onvo.shared.people.plan.MembershipGate
import org.koin.compose.viewmodel.koinViewModel

/** The editor of the link card, above the page it was opened from. */
@Composable
internal fun LinkCardSheet(
    onClose: () -> Unit,
    viewModel: LinkCardViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                LinkCardEffect.Saved -> {
                    haptics.success()
                    toasts.success(Strings.text("premium.linkCard.saved"))
                    close()
                }
                LinkCardEffect.Failed -> toasts.error(Strings.text("membership.link.error"))
                LinkCardEffect.Close -> close()
            }
        }
    }
    OnvoSheet(
        { viewModel.onIntent(LinkCardIntent.Close) },
        SheetStyle.Tall,
        canDismiss = !state.hasChanges && !state.isSaving,
    ) { LinkCardEditor(state, viewModel::onIntent) }
    if (state.asksToDiscard) {
        ConfirmDialog(
            title = tr("membership.link.discardTitle"),
            message = null,
            confirmTitle = tr("membership.link.discard"),
            onConfirm = { viewModel.onIntent(LinkCardIntent.Discard(true)) },
            onDismiss = { viewModel.onIntent(LinkCardIntent.Discard(false)) },
            isDestructive = true,
            cancelTitle = tr("membership.link.keepEditing"),
        )
    }
}

@Composable
internal fun ColumnScope.LinkCardEditor(
    state: LinkCardState,
    onIntent: (LinkCardIntent) -> Unit,
) {
    SheetHeader(
        tr("premium.linkCard.title"),
        subtitle = tr("premium.linkCard.desc"),
        onClose = { onIntent(LinkCardIntent.Close) },
    )
    Column(
        Modifier
            .weight(1f)
            .align(Alignment.CenterHorizontally)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        Preview(state)
        val error = state.error
        when {
            !state.hasPlus -> {
                Text(tr("membership.android.linkLocked"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
                MembershipGate(MembershipTopic.Links)
            }
            state.isLoaded -> Editor(state, onIntent)
            error != null -> InlineErrorState(error, { onIntent(LinkCardIntent.Load) })
            else ->
                Column(Modifier.skeleton(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonLine(width = 80.dp)
                    SkeletonBox(Modifier.fillMaxWidth().height(52.dp))
                    SkeletonBox(Modifier.fillMaxWidth().height(52.dp), radius = 26.dp)
                }
        }
    }
}

/** Like a messenger shows the link. */
@Composable
private fun Preview(state: LinkCardState) {
    val colors = OnvoTheme.colors
    val username = state.me?.username.orEmpty()
    val name = state.me?.name.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(
            tr("premium.linkCard.preview"),
            style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
        )
        Card(Modifier.semantics(mergeDescendants = true) {}, isRaised = true) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(state.me?.avatarUrl, name, size = 56.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("membership.link.who", "name" to name), style = OnvoTheme.type.headline, color = colors.text)
                    Text(
                        state.line ?: tr("profile.askDescription", "username" to username),
                        style = OnvoTheme.type.callout,
                        color = colors.textSecondary,
                    )
                    Text(OnvoFormat.leftToRight("onvo.me/$username"), style = OnvoTheme.type.caption, color = colors.textTertiary)
                }
            }
        }
    }
}

@Composable
private fun Editor(
    state: LinkCardState,
    onIntent: (LinkCardIntent) -> Unit,
) {
    OnvoTextField(
        tr("premium.linkCard.tagline"),
        state.tagline,
        { onIntent(LinkCardIntent.Type(it)) },
        prompt = tr("premium.linkCard.taglinePlaceholder"),
        limit = LinkCardStyle.TAGLINE_LIMIT,
        enabled = !state.isSaving,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onImeAction = { onIntent(LinkCardIntent.Save) },
    )
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoButton(
            tr("premium.linkCard.save"),
            { onIntent(LinkCardIntent.Save) },
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isSaving,
            enabled = state.canSave || state.isSaving,
        )
        if (state.card != null) {
            OnvoButton(
                tr("premium.linkCard.reset"),
                { onIntent(LinkCardIntent.Reset) },
                kind = ButtonKind.Plain,
                size = ButtonSize.Large,
                fullWidth = true,
                enabled = !state.isSaving,
            )
        }
    }
}
