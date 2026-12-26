package me.onvo.feature.thread

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.shared.people.IdentityAvatarButton
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.people.mention.MentionSuggestions
import me.onvo.shared.people.mention.mentionKeys
import me.onvo.shared.posts.card.PostSpeech
import me.onvo.shared.posts.sheets.SpaceLeft
import me.onvo.shared.posts.text.directed

/** The field at the lower edge of a thread: who answers, whom, and what. */
@Composable
internal fun ReplyBar(
    writing: ReplyWriting,
    me: Author?,
    canSend: Boolean,
    mentions: MentionState?,
    focus: FocusRequester,
    onIntent: (ThreadIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var value by remember(writing.revision) { mutableStateOf(TextFieldValue(writing.text, TextRange(writing.text.length))) }

    fun change(next: TextFieldValue) {
        val isNew = next.text != value.text
        value = next
        mentions?.onChange(next)
        if (isNew) onIntent(ThreadIntent.Write(next.text))
    }
    // After sending there is no name to finish any more.
    LaunchedEffect(writing.revision) { mentions?.close() }
    Column(modifier.widthIn(max = OnvoSize.readable).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        if (mentions != null) MentionSuggestions(mentions, onPick = { change(mentions.complete(value, it)) })
        Column(Modifier.fillMaxWidth().glass(shape = OnvoShape.card)) {
            AnimatedVisibility(writing.target != null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
                // The last one stays while its line folds away.
                var target by remember { mutableStateOf(writing.target) }
                LaunchedEffect(writing.target) { if (writing.target != null) target = writing.target }
                (writing.target ?: target)?.let { TargetLine(it) { onIntent(ThreadIntent.Answer(null)) } }
            }
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.Bottom) {
                IdentityAvatarButton(me, writing.isAnonymous, { onIntent(ThreadIntent.SwitchIdentity) }, size = 32.dp)
                Field(value, ::change, mentions, focus, Modifier.weight(1f))
                Box(Modifier.heightIn(min = OnvoSize.touch).padding(end = 2.dp), contentAlignment = Alignment.Center) {
                    IconButton(
                        OnvoIcon.Send,
                        tr("compose.reply"),
                        { onIntent(ThreadIntent.Send) },
                        surface = IconButtonSurface.Action,
                        enabled = canSend,
                        size = 38.dp,
                    )
                }
            }
            Notes(writing)
        }
    }
}

@Composable
private fun Field(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    mentions: MentionState?,
    focus: FocusRequester,
    modifier: Modifier,
) {
    val prompt = tr("compose.replyPlaceholder")
    // With the keyboard up, more lines of large text would cover the thread.
    val lines = if (LocalDensity.current.fontScale > 1.3f) 3 else 5
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier =
            modifier
                .heightIn(min = OnvoSize.touch)
                .focusRequester(focus)
                .then(if (mentions == null) Modifier else Modifier.mentionKeys(mentions) { onChange(mentions.complete(value, it)) })
                .semantics { contentDescription = prompt },
        textStyle =
            OnvoTheme.type.callout
                .directed(value.text)
                .copy(color = OnvoTheme.colors.text),
        cursorBrush = SolidColor(OnvoTheme.colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        maxLines = lines,
        decorationBox = { field ->
            Box(Modifier.padding(horizontal = 6.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) {
                    Text(
                        prompt,
                        style = OnvoTheme.type.callout,
                        color = OnvoTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            }
        },
    )
}

@Composable
private fun TargetLine(
    target: Post,
    onClose: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(start = OnvoSpacing.lg, top = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                tr("replyModal.replyingTo", "name" to PostSpeech.name(target.writer, LocalLanguage.current)),
                style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            target.body?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = OnvoTheme.type.caption,
                    color = OnvoTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(OnvoIcon.Close, tr("common.close"), onClose, size = 36.dp)
    }
}

@Composable
private fun Notes(writing: ReplyWriting) {
    Column(Modifier.padding(horizontal = OnvoSpacing.lg)) {
        AnimatedVisibility(writing.isAnonymous, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Text(
                tr("feed.thread.anonymousNote"),
                Modifier.padding(bottom = 10.dp),
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textSecondary,
            )
        }
        Box(Modifier.padding(bottom = if (writing.left <= 200) 10.dp else 0.dp)) { SpaceLeft(writing.left) }
    }
}

/** What a guest sees instead of the field. */
@Composable
internal fun GuestReplyBar(
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .widthIn(max = OnvoSize.readable)
            .fillMaxWidth()
            .glass(shape = OnvoShape.card)
            .padding(OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr("feed.thread.guest.title"), style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
            Text(tr("feed.thread.guest.text"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
        OnvoButton(tr("shell.guest.signIn"), onSignIn, fullWidth = true)
    }
}
