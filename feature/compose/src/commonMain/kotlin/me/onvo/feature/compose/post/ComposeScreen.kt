package me.onvo.feature.compose.post

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.MemberName
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameShareKind
import me.onvo.shared.people.mention.MentionState
import me.onvo.shared.people.mention.MentionSuggestions
import me.onvo.shared.people.mention.mentionKeys

/**
 * The page for a new post or a quote.
 *
 * @param mentions names for the letters after an @. Null leaves them out, as in a picture.
 */
@Composable
internal fun ComposeScreen(
    state: ComposeState,
    onIntent: (ComposeIntent) -> Unit,
    onTool: (ComposerTool) -> Unit,
    onCrop: () -> Unit,
    onDrafts: () -> Unit,
    onPlans: () -> Unit,
    modifier: Modifier = Modifier,
    mentions: MentionState? = null,
    focus: FocusRequester = remember { FocusRequester() },
    hasGifs: Boolean = true,
    hasCamera: Boolean = true,
) {
    var field by remember { mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length))) }
    // The words changed without the keyboard: a draft came back, or an address became a card.
    LaunchedEffect(state.textEdition) {
        if (field.text != state.text) field = TextFieldValue(state.text, TextRange(state.text.length))
    }
    val write: (TextFieldValue) -> Unit = {
        field = it
        mentions?.onChange(it)
        onIntent(ComposeIntent.Write(it.text))
    }
    Column(
        modifier
            .fillMaxSize()
            .background(OnvoTheme.colors.sheet)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val column = Modifier.widthIn(max = OnvoSize.readable).fillMaxWidth()
        ComposerHeader(
            title = tr(if (state.isQuote) "postMenu.quote" else "compose.title"),
            action = tr("compose.publish"),
            canAct = state.canPost,
            onClose = { onIntent(ComposeIntent.Leave) },
            onAction = { onIntent(ComposeIntent.Post) },
            modifier = column,
        )
        val taps = remember { MutableInteractionSource() }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
            Column(
                column
                    .verticalScroll(rememberScrollState())
                    // The empty rest of the page belongs to the text, too.
                    .clickable(taps, indication = null, onClickLabel = null) { focus.requestFocus() }
                    .padding(horizontal = OnvoSpacing.page)
                    .padding(bottom = OnvoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
            ) {
                Notice(state, onIntent, onDrafts, onPlans)
                Writer(state, onIntent)
                WordsField(
                    field,
                    write,
                    placeholder = placeholder(state),
                    // What hangs on the words stays close to them.
                    minHeight = if (state.isQuote || state.attachment != Attachment.None) 40.dp else 96.dp,
                    modifier =
                        Modifier
                            .focusRequester(focus)
                            .then(
                                if (mentions != null) {
                                    Modifier.mentionKeys(mentions) { write(mentions.complete(field, it)) }
                                } else {
                                    Modifier
                                },
                            ),
                )
                val motion = OnvoTheme.motion
                AnimatedContent(
                    state.attachment,
                    transitionSpec = { motion.swap() },
                    contentKey = { it::class },
                    label = "attachment",
                ) { attachment ->
                    AttachmentCard(
                        attachment,
                        onRemove = { onIntent(ComposeIntent.RemoveAttachment) },
                        onCrop = onCrop,
                        onChangeGame = { onTool(ComposerTool.Game) },
                        onShareAs = { kind ->
                            (attachment as? Attachment.Game)?.let { onIntent(ComposeIntent.AttachGame(it.ref.copy(kind = kind))) }
                        },
                    )
                }
                state.quote?.let { QuotePreview(it, onRetry = { onIntent(ComposeIntent.RetryQuote) }) }
                if (state.isNarrowed) Hint(OnvoIcon.Lock, tr("feed.composer.audience.privateAccount"))
            }
        }
        Column(column.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))) {
            if (mentions != null) {
                MentionSuggestions(mentions, { write(mentions.complete(field, it)) }, Modifier.padding(horizontal = OnvoSpacing.md))
            }
            ComposerTools(state.tools(hasGifs, hasCamera), state.space, { tool ->
                if (tool == ComposerTool.Mention && mentions != null) {
                    focus.requestFocus()
                    write(mentions.start(field))
                } else {
                    onTool(tool)
                }
            })
        }
    }
}

/** A post carries one thing. When it is there, only what goes into the text can still be added. */
internal fun ComposeState.tools(
    hasGifs: Boolean,
    hasCamera: Boolean,
): List<ComposerTool> = ComposerTool.entries.filter { tool ->
    (tool.isText || attachment == Attachment.None) &&
        (!isQuote || tool.fitsQuote) &&
        (tool != ComposerTool.Gif || hasGifs) &&
        (tool != ComposerTool.Camera || hasCamera)
}

@Composable
private fun placeholder(state: ComposeState): String = when {
    state.isQuote -> tr("postMenu.quotePlaceholder")
    state.attachment is Attachment.Game ->
        when (state.attachment.ref.kind) {
            GameShareKind.Game -> tr("invite.ask.game")
            GameShareKind.Invite -> tr("invite.ask.play")
            GameShareKind.Room -> tr("invite.ask.room")
        }
    else -> tr("feed.composer.placeholder")
}

/** Who writes, for whom, and about what. */
@Composable
private fun Writer(
    state: ComposeState,
    onIntent: (ComposeIntent) -> Unit,
) {
    val me = state.me
    Row(
        Modifier.fillMaxWidth().padding(top = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        if (state.isQuote) Alignment.CenterVertically else Alignment.Top,
    ) {
        Avatar(me?.avatarUrl, me?.name.orEmpty(), size = 44.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            MemberName(
                me?.name.orEmpty(),
                isVerified = me?.isVerified == true,
                membershipBadge = me?.membershipBadge,
                creatorBadge = me?.creatorBadge,
            )
            if (!state.isQuote) {
                ComposerChips(
                    state.audience,
                    state.topic,
                    { onIntent(ComposeIntent.ChooseAudience(it)) },
                    { onIntent(ComposeIntent.ChooseTopic(it)) },
                )
            }
        }
    }
}

@Composable
private fun WordsField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    placeholder: String,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    // The words decide their direction, not the language of the app.
    val style =
        OnvoTheme.type.title2.copy(
            color = colors.text,
            fontWeight = FontWeight.Medium,
            lineHeight = OnvoTheme.type.body.lineHeight,
            textDirection = TextDirection.Content,
        )
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        textStyle = style,
        cursorBrush = SolidColor(colors.ring),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { field ->
            Box {
                if (value.text.isEmpty()) Text(placeholder, style = style, color = colors.textTertiary)
                field()
            }
        },
    )
}

/** The way back to an older draft, or why this post did not go out. */
@Composable
private fun Notice(
    state: ComposeState,
    onIntent: (ComposeIntent) -> Unit,
    onDrafts: () -> Unit,
    onPlans: () -> Unit,
) {
    val problem = state.problem
    AnimatedVisibility(problem != null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        if (problem == null) return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().background(OnvoTheme.colors.dangerSoft, OnvoShape.xl).padding(OnvoSpacing.md),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Alert, null, size = 20.dp, tint = OnvoTheme.colors.danger)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(tr("compose.failed.title"), style = OnvoTheme.type.label)
                Text(tr(problem.textKey), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            }
            if (problem.wantsPlan) OnvoButton(tr("compose.failed.plan"), onPlans, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        }
    }
    val hasRow = state.isRestored || state.drafts.isNotEmpty()
    AnimatedVisibility(hasRow && problem == null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
            if (state.isRestored) {
                Icon(OnvoIcon.CheckCircle, null, size = 16.dp, tint = OnvoTheme.colors.textTertiary)
                Text(
                    tr("feed.composer.draft.restored"),
                    Modifier.weight(1f, fill = false),
                    style = OnvoTheme.type.meta,
                    color = OnvoTheme.colors.textSecondary,
                )
                OnvoButton(
                    tr("feed.composer.draft.discard"),
                    { onIntent(ComposeIntent.StartOver) },
                    kind = ButtonKind.Plain,
                    size = ButtonSize.Small,
                )
            }
            Box(Modifier.weight(1f))
            if (state.drafts.isNotEmpty()) {
                val unsent = state.drafts.count { it.problem != null }
                OnvoButton(
                    title =
                        if (unsent >
                            0
                        ) {
                            trPlural("compose.drafts.unsent", unsent)
                        } else {
                            trPlural("compose.drafts.count", state.drafts.size)
                        },
                    onClick = onDrafts,
                    icon = OnvoIcon.Document,
                    kind = if (unsent > 0) ButtonKind.Destructive else ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            }
        }
    }
}

@Composable
private fun QuotePreview(
    quote: QuotedCard,
    onRetry: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val shape = OnvoShape.xl
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, colors.hairline, shape)
            .background(colors.card, shape)
            .padding(OnvoSpacing.lg),
        Arrangement.spacedBy(8.dp),
    ) {
        val author = quote.author
        when {
            quote.isGone -> Hint(OnvoIcon.Info, tr("compose.problem.quote"))
            author != null -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(author.avatarUrl, author.name, size = 24.dp, isGuest = author.isGuest)
                    MemberName(
                        author.name,
                        isVerified = author.isVerified,
                        membershipBadge = author.membershipBadge,
                        style = OnvoTheme.type.label,
                    )
                }
                if (!quote.body.isNullOrBlank()) {
                    Text(
                        quote.body,
                        style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            quote.isLoading -> Label(tr("common.loading"), color = colors.textTertiary)
            else ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("compose.quote.failed"), Modifier.weight(1f), style = OnvoTheme.type.meta, color = colors.textSecondary)
                    OnvoButton(tr("compose.retry"), onRetry, kind = ButtonKind.Secondary, size = ButtonSize.Small)
                }
        }
    }
}

@Composable
private fun Hint(
    icon: OnvoIcon,
    text: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.padding(top = 2.dp), size = 15.dp, tint = OnvoTheme.colors.textTertiary)
        Text(text, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

/** Drafts and posts that did not go out. */
@Composable
internal fun DraftList(
    drafts: List<DraftRow>,
    ages: (Long) -> String,
    onOpen: (DraftRow) -> Unit,
    onDelete: (DraftRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.lg)) {
        for (draft in drafts) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { onOpen(draft) })
                    .padding(vertical = OnvoSpacing.md),
                Arrangement.spacedBy(OnvoSpacing.md),
                Alignment.CenterVertically,
            ) {
                DraftMark(draft)
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(
                        draft.text.ifEmpty { draft.title() },
                        style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val problem = draft.problem
                    Text(
                        text = if (problem == null) ages(draft.savedAt) else tr("compose.failed.title") + " · " + ages(draft.savedAt),
                        style = OnvoTheme.type.caption,
                        color = if (problem == null) OnvoTheme.colors.textTertiary else OnvoTheme.colors.danger,
                    )
                }
                me.onvo.design.controls
                    .IconButton(OnvoIcon.Trash, tr("compose.drafts.delete"), { onDelete(draft) })
            }
        }
    }
}

@Composable
private fun DraftMark(draft: DraftRow) {
    val icon =
        when (val attachment = draft.attachment) {
            Attachment.None, Attachment.Loading -> if (draft.isQuote) OnvoIcon.Quote else OnvoIcon.Text
            is Attachment.Picture -> OnvoIcon.Image
            is Attachment.Game -> OnvoIcon.Games
            is Attachment.Catalog -> if (attachment.pick.kind == me.onvo.domain.media.CatalogKind.Song) OnvoIcon.Music else OnvoIcon.Film
        }
    Box(Modifier.background(OnvoTheme.colors.fill, OnvoShape.lg).padding(13.dp)) { Icon(icon, null, size = 18.dp) }
}

@Composable
private fun DraftRow.title(): String = when (attachment) {
    is Attachment.Game -> attachment.ref.title ?: tr("invite.as.game")
    is Attachment.Catalog -> attachment.pick.title
    else -> tr("compose.preview.photo")
}

/** For the visibility of the keyboard when the page opens. */
@Composable
internal fun rememberFirstOpen(): Boolean {
    var isFirst by rememberSaveable { mutableStateOf(true) }
    val now = remember { isFirst }
    LaunchedEffect(Unit) { isFirst = false }
    return now
}
