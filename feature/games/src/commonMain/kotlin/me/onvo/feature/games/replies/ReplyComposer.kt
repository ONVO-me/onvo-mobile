package me.onvo.feature.games.replies

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.CappedText
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.games.page.PageWords
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.SignInReason
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.people.mention.MentionSuggestions
import me.onvo.shared.people.mention.mentionKeys
import me.onvo.shared.people.mention.rememberMentionState

/**
 * Where a member writes about a game. The text stays until the server has it.
 *
 * @param isFloating on glass at the bottom of the full list, in the flow of the game page otherwise.
 */
@Composable
internal fun ReplyComposer(
    state: RepliesState,
    onIntent: (RepliesIntent) -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
    isFloating: Boolean = false,
) {
    val navigator = LocalNavigator.current
    val me = state.me
    if (me == null) {
        OnvoButton(
            tr("games.replies.signIn"),
            { navigator.asMember(SignInReason.React) {} },
            modifier,
            icon = OnvoIcon.Comment,
            kind = if (isFloating) ButtonKind.Glass else ButtonKind.Secondary,
            fullWidth = true,
        )
        return
    }
    val people =
        remember(state.discussion) {
            state.discussion.participants
                .map { Author(id = "", username = it.username, displayName = it.displayName, avatarUrl = it.avatarUrl) }
                .toImmutableList()
        }
    val mentions = rememberMentionState(people, me.username)
    val pick = { person: Author -> onIntent(RepliesIntent.Write(mentions.complete(state.draft.text, person))) }
    LaunchedEffect(state.draft.text.isEmpty()) { if (state.draft.text.isEmpty()) mentions.close() }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
        MentionSuggestions(mentions, pick)
        val surface =
            if (isFloating) {
                Modifier.glass(
                    shape = OnvoShape.card,
                )
            } else {
                Modifier.clip(OnvoShape.card).background(OnvoTheme.colors.fill)
            }
        Column(surface.fillMaxWidth()) {
            AnimatedVisibility(state.isEditing) {
                EditHeader { onIntent(RepliesIntent.StopEdit) }
            }
            AnimatedVisibility(!state.isEditing && state.draft.parent != null) {
                Target(state) { onIntent(RepliesIntent.ReplyTo(null)) }
            }
            Field(state, me, mentions, pick, focus, onIntent)
            if (state.draft.charactersLeft <= COUNT_FROM) CharactersLeft(state.draft.charactersLeft)
        }
        state.problem?.let {
            val words =
                when (it) {
                    ReplyProblem.ParentGone -> tr("games.replies.gone")
                    is ReplyProblem.Failed -> PageWords.failure(it.error, "games.replies.failed")
                }
            Hint(words, Modifier.padding(horizontal = OnvoSpacing.xs), OnvoIcon.Alert, HintTone.Danger)
        }
    }
}

@Composable
private fun EditHeader(onCancel: () -> Unit) =
    Row(Modifier.padding(start = 14.dp, end = 2.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(
            tr("inbox.composer.editing"),
            Modifier.weight(1f),
            OnvoTheme.type.meta,
            OnvoTheme.colors.textSecondary,
        )
        IconButton(OnvoIcon.Close, tr("common.cancel"), onCancel, tint = OnvoTheme.colors.textSecondary, size = 36.dp)
    }

@Composable
private fun Target(
    state: RepliesState,
    onCancel: () -> Unit,
) = Row(Modifier.padding(start = 14.dp, end = 2.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(
        tr(
            "games.replies.to",
            "name" to
                state.draft.parent
                    ?.name
                    .orEmpty(),
        ),
        Modifier.weight(1f),
        OnvoTheme.type.meta,
        OnvoTheme.colors.textSecondary,
    )
    IconButton(OnvoIcon.Close, tr("common.cancel"), onCancel, tint = OnvoTheme.colors.textSecondary, size = 36.dp)
}

@Composable
private fun Field(
    state: RepliesState,
    me: Author,
    mentions: MentionState,
    onPick: (Author) -> Unit,
    focus: FocusRequester,
    onIntent: (RepliesIntent) -> Unit,
) = Row(Modifier.padding(start = 8.dp, end = 2.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
    Avatar(me.avatarUrl, me.displayName ?: me.username, Modifier.padding(vertical = 8.dp), size = 32.dp)
    GrowingTextField(
        state.draft.text,
        {
            mentions.onChange(it)
            onIntent(RepliesIntent.Write(it))
        },
        tr(if (state.draft.parent == null) "games.replies.write" else "games.replies.writeReply"),
        Modifier
            .weight(1f)
            .align(Alignment.CenterVertically)
            .padding(vertical = 11.dp)
            .mentionKeys(mentions, onPick),
        enabled = !state.draft.isSending,
        style = OnvoTheme.type.callout,
        focusRequester = focus,
    )
    val canSubmit =
        state.draft.canSend &&
            (!state.isEditing || state.draft.text.trim() != state.editing?.body?.trim())
    SendButton(canSubmit, state.draft.isSending, state.isEditing) { onIntent(RepliesIntent.Send) }
}

@Composable
private fun SendButton(
    canSend: Boolean,
    isSending: Boolean,
    isEditing: Boolean,
    onClick: () -> Unit,
) = Box(
    Modifier
        .size(OnvoSize.touch)
        .pressable(
            label = tr(if (isEditing) "inbox.composer.save" else "games.replies.send"),
            enabled = canSend,
            scale = 0.9f,
            shape = CircleShape,
            onClick = onClick,
        ),
    Alignment.Center,
) {
    val colors = OnvoTheme.colors
    val isOn = canSend || isSending
    val surface by animateColorAsState(if (isOn) colors.action else colors.fillPressed, OnvoTheme.motion.fade(), label = "send")
    Box(Modifier.size(34.dp).background(surface, CircleShape), Alignment.Center) {
        if (isSending) {
            Spinner(size = 16.dp, color = OnvoTheme.colors.onAction)
        } else {
            Icon(
                if (isEditing) OnvoIcon.Check else OnvoIcon.ArrowUp,
                null,
                size = 20.dp,
                tint = if (canSend) colors.onAction else colors.textTertiary,
            )
        }
    }
}

@Composable
private fun CharactersLeft(left: Int) = CappedText {
    Label(
        if (left >= 0) trPlural("games.replies.left", left) else OnvoFormat.leftToRight("$left"),
        Modifier.padding(start = 50.dp, bottom = 10.dp),
        OnvoTheme.type.caption.tabular(),
        if (left < 0) OnvoTheme.colors.danger else OnvoTheme.colors.textTertiary,
    )
}

private const val COUNT_FROM = 100
