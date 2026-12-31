package me.onvo.feature.chat.composer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.text.cutTo
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatMessage
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.ImageAccess
import me.onvo.domain.games.GameRef
import me.onvo.domain.people.Author
import me.onvo.feature.chat.messages.AttachedPictures
import me.onvo.feature.chat.messages.authorName
import me.onvo.feature.chat.messages.label
import me.onvo.feature.chat.messages.preview
import me.onvo.shared.people.mention.MentionSuggestions
import me.onvo.shared.people.mention.mentionKeys
import me.onvo.shared.people.mention.rememberMentionState

/** Where a message is written: the field, what goes along with it, and the way to send it. */
@Composable
internal fun ComposerBar(
    composer: Composer,
    state: ComposerState,
    thread: ChatThreadState,
    onAttach: () -> Unit,
    onAttachPhoto: () -> Unit,
    loadLocalBytes: suspend (String) -> ByteArray?,
    onRemovePicture: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val others = remember(thread.group, thread.person, thread.viewer) { thread.others.toImmutableList() }
    val mentions = rememberMentionState(others, thread.viewer)
    val pick = { person: Author -> composer.set(mentions.complete(composer.value(), person)) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(composer) {
        snapshotFlow { composer.field.text to composer.field.selection }.collect {
            composer.changed()
            mentions.onChange(composer.value())
        }
    }
    LaunchedEffect(state.focusRequests) { if (state.focusRequests > 0) focus.requestFocus() }
    // While the chat is still loading nobody knows whether it can take a message.
    val canSend = state.canSend && (thread.isOpen || state.isEditing)
    val canShowPhoto = thread.images != ImageAccess.Closed && state.pictures.size < Composer.MAX_PICTURES
    val quota = thread.quota
    val photoLabel =
        when {
            quota != null -> "${tr("inbox.composer.photo")} (${quota.left})"
            else -> tr("inbox.composer.photo")
        }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        MentionSuggestions(mentions, pick)
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedVisibility(
                visible = !state.isEditing,
                enter = fadeIn(OnvoMotion.fade()) + scaleIn(OnvoMotion.control()) + expandHorizontally(OnvoMotion.control()),
                exit = fadeOut(OnvoMotion.fade()) + scaleOut(OnvoMotion.control()) + shrinkHorizontally(OnvoMotion.control()),
            ) {
                Box(Modifier.padding(end = OnvoSpacing.sm)) {
                    IconButton(
                        OnvoIcon.Plus,
                        tr("inbox.composer.attach"),
                        { if (canShowPhoto) attachMenuOpen = true else onAttach() },
                        surface = IconButtonSurface.Glass,
                        size = OnvoSize.touch,
                    )
                    OnvoMenu(
                        isOpen = attachMenuOpen,
                        onDismiss = { attachMenuOpen = false },
                        items =
                            listOfNotNull(
                                MenuEntry(
                                    title = photoLabel,
                                    icon = OnvoIcon.Image,
                                    onClick = onAttachPhoto,
                                ).takeIf { canShowPhoto },
                                MenuEntry(
                                    title = tr("chat.idea.game"),
                                    icon = OnvoIcon.Games,
                                    onClick = onAttach,
                                ),
                            ),
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .glass(shape = OnvoShape.card)
                    .animateContentSize(OnvoMotion.control()),
            ) {
                Attached(composer, state, thread, loadLocalBytes, onRemovePicture)
                Row(verticalAlignment = Alignment.Bottom) {
                    MessageField(
                        composer = composer,
                        isEditing = state.isEditing,
                        onSubmit = { if (canSend) onSubmit() },
                        onEscape = {
                            when {
                                state.isEditing -> composer.cancelEdit()
                                state.reply != null -> composer.dropReply()
                                else -> return@MessageField false
                            }
                            true
                        },
                        modifier = Modifier.weight(1f).focusRequester(focus).mentionKeys(mentions, pick),
                    )
                    if (thread.chat.isGroup && LocalDensity.current.fontScale < 1.5f) {
                        IconButton(
                            OnvoIcon.Mention,
                            tr("inbox.composer.mention"),
                            {
                                composer.set(mentions.start(composer.value()))
                                focus.requestFocus()
                            },
                            size = OnvoSize.touch,
                        )
                    }
                    SendButton(canSend, state.isEditing, onSubmit)
                }
                state.left?.let { left ->
                    Text(
                        tr("inbox.composer.left", "count" to left),
                        Modifier
                            .padding(start = OnvoSpacing.lg, end = OnvoSpacing.lg, bottom = OnvoSpacing.sm)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = OnvoTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                        color = if (left == 0) OnvoTheme.colors.danger else OnvoTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

private fun Composer.value() = TextFieldValue(field.text.toString(), field.selection)

/** What stands above the words: the edit or the answer, attached pictures, and any game. */
@Composable
private fun Attached(
    composer: Composer,
    state: ComposerState,
    thread: ChatThreadState,
    loadLocalBytes: suspend (String) -> ByteArray?,
    onRemovePicture: (String) -> Unit,
) {
    val editing = state.editing
    val reply = state.reply
    if (editing != null) {
        Note(tr("inbox.composer.editing"), editing.message.body.orEmpty(), composer::cancelEdit)
    } else if (reply != null) {
        val known = reply.author ?: thread.others.firstOrNull { it.id == reply.senderId }?.name
        Note(reply.copy(author = known).authorName(thread.viewer), reply.preview(), composer::dropReply)
    }
    AttachedPictures(state.pictures, state.loadingPictures, loadLocalBytes, onRemovePicture)
    state.game?.let { AttachedGame(it) { composer.attach(null) } }
}

@Composable
private fun MessageField(
    composer: Composer,
    isEditing: Boolean,
    onSubmit: () -> Unit,
    onEscape: () -> Boolean,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val style = OnvoTheme.type.callout.copy(color = colors.text, textDirection = TextDirection.Content)
    val label = tr(if (isEditing) "inbox.composer.edit" else "inbox.composer.placeholder")
    BasicTextField(
        state = composer.field,
        modifier =
            modifier
                .semantics { contentDescription = label }
                .onPreviewKeyEvent { event ->
                    // Only keyboards with real keys arrive here. On the screen, return starts a new line.
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> {
                            if (event.isShiftPressed || event.isAltPressed) return@onPreviewKeyEvent false
                            onSubmit()
                            true
                        }
                        Key.Escape -> onEscape()
                        else -> false
                    }
                },
        inputTransformation = ClipToLimit,
        textStyle = style,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
        cursorBrush = SolidColor(colors.ring),
        decorator = { field ->
            Box(
                Modifier.heightIn(min = OnvoSize.touch).padding(start = OnvoSpacing.lg, top = 11.dp, bottom = 11.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (composer.field.text.isEmpty()) {
                    // The hint speaks the language of the app, whatever direction the words will have.
                    Text(
                        tr("inbox.composer.placeholder"),
                        style = style.copy(textDirection = TextDirection.Unspecified),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            }
        },
    )
}

/** The server refuses longer texts, so the field does not take them. */
private val ClipToLimit =
    InputTransformation {
        if (length > ChatMessage.MAX_LENGTH) {
            val fitting = asCharSequence().toString().cutTo(ChatMessage.MAX_LENGTH)
            replace(fitting.length, length, "")
        }
    }

@Composable
private fun SendButton(
    canSend: Boolean,
    isEditing: Boolean,
    onSubmit: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val ground by animateColorAsState(if (canSend) colors.action else colors.fill, OnvoMotion.control(), label = "send")
    val tint by animateColorAsState(if (canSend) colors.onAction else colors.textTertiary, OnvoMotion.control(), label = "arrow")
    val label = tr(if (isEditing) "inbox.composer.save" else "dm.send")
    Box(
        Modifier
            .size(OnvoSize.touch)
            .pressable(onClick = onSubmit, enabled = canSend, scale = 0.88f, shape = CircleShape)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).background(ground, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (isEditing) OnvoIcon.Check else OnvoIcon.ArrowUp, null, size = 21.dp, tint = tint)
        }
    }
}

/** The message that is being edited or answered. */
@Composable
private fun Note(
    title: String,
    text: String,
    onClose: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = OnvoSpacing.lg, top = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .padding(vertical = 7.dp)
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.ring, OnvoShape.pill),
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text.replace('\n', ' '),
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(OnvoIcon.Close, tr("confirm.cancel"), onClose, size = OnvoSize.touch)
    }
}

/** The game, invitation or room that goes along, small enough to keep the chat in sight. */
@Composable
private fun AttachedGame(
    game: GameRef,
    onRemove: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(
        Modifier
            .padding(start = OnvoSpacing.sm, top = OnvoSpacing.sm, end = OnvoSpacing.sm)
            .fillMaxWidth()
            .background(colors.fill, OnvoShape.lg)
            .padding(start = OnvoSpacing.xs, top = OnvoSpacing.xs, bottom = OnvoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(game.image, game.title.orEmpty(), Modifier.width(48.dp), aspect = CoverAspect.Square, radius = OnvoRadius.md)
        Column(Modifier.weight(1f)) {
            Text(game.title.orEmpty(), style = OnvoTheme.type.label, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(game.kind.label(), style = OnvoTheme.type.caption, color = colors.textSecondary, maxLines = 1)
        }
        IconButton(OnvoIcon.Close, tr("replyModal.removeMedia"), onRemove, size = OnvoSize.touch)
    }
}
