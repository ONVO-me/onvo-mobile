package me.onvo.feature.questions.question

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoCountry
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.BottomActionBar
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SenderHint
import me.onvo.feature.questions.question.QuestionState.Phase

/** One question, received or sent. */
@Composable
fun QuestionScreen(
    state: QuestionState,
    onIntent: (QuestionIntent) -> Unit,
    onAction: (QuestionAction) -> Unit,
    modifier: Modifier = Modifier,
    onLink: (String) -> Unit = {},
    onMention: (String) -> Unit = {},
) {
    val scroll = rememberScrollState()
    val question = state.question
    val motion = OnvoTheme.motion
    OnvoPage(
        modifier = modifier,
        topBar = {
            OnvoTopBar(
                title = question?.title().orEmpty(),
                onBack = { onAction(QuestionAction.Back) },
                state = rememberTopBarState(scroll),
                actions = { if (question != null) QuestionTopActions(question, state.isCovered, onIntent, onAction) },
            )
        },
        bottomBar = { if (question != null) QuestionBottomBar(question, state.isCovered, onAction) },
    ) { padding ->
        AnimatedContent(
            targetState = state.phase,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { motion.swap() },
            // New facts about the same question move inside of the page.
            contentKey = { it::class },
            label = "question",
        ) { phase ->
            when (phase) {
                Phase.Loading -> Page(padding) { QuestionSkeleton() }
                is Phase.Failed ->
                    Centered(padding) {
                        ErrorState(phase.error, onRetry = { onIntent(QuestionIntent.Retry) }, message = tr("questions.load.failed"))
                    }
                Phase.Gone ->
                    Centered(padding) {
                        EmptyState(tr("notif.unavailable"), art = EmptyArt.Inbox, message = tr("questions.gone.text")) {
                            OnvoButton(tr("inbox.question.back"), { onAction(QuestionAction.Back) }, kind = ButtonKind.Secondary)
                        }
                    }
                is Phase.Shown ->
                    Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        Page(padding) {
                            QuestionCard(
                                phase.question,
                                state.isCovered,
                                onReveal = { onIntent(QuestionIntent.Reveal(true)) },
                                onAction = onAction,
                                onLink = onLink,
                                onMention = onMention,
                            )
                            if (phase.question.wasSent) {
                                SentQuestion(phase.question, state.hasPlus, onAction)
                            } else if (!state.isCovered) {
                                QuestionWays(phase.question, state.hasPlus, onAction)
                            }
                        }
                    }
            }
        }
    }
}

@Composable
internal fun Question.title(): String =
    when {
        isAnonymous && !wasSent -> tr("inbox.row.anonymous") + inboxLabel?.let { " " + OnvoFormat.leftToRight(it) }.orEmpty()
        else -> author?.name ?: tr("inbox.question.anonymous")
    }

@Composable
private fun Page(
    padding: PaddingValues,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(padding), Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = OnvoSize.readable)
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
            Arrangement.spacedBy(OnvoSpacing.lg),
        ) { content() }
    }
}

@Composable
private fun Centered(
    padding: PaddingValues,
    content: @Composable () -> Unit,
) = Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { content() }

@Composable
private fun QuestionTopActions(
    question: Question,
    isCovered: Boolean,
    onIntent: (QuestionIntent) -> Unit,
    onAction: (QuestionAction) -> Unit,
) {
    if (question.wasSent) return
    var isOpen by remember { mutableStateOf(false) }
    if (!isCovered && !question.body.isNullOrBlank()) {
        IconButton(OnvoIcon.Share, tr("inbox.question.shareImage"), { onAction(QuestionAction.ShareImage) })
    }
    Box {
        IconButton(OnvoIcon.More, tr("questions.actions"), { isOpen = true })
        OnvoMenu(
            isOpen,
            onDismiss = { isOpen = false },
            items = questionMenu(question, isCovered, onHide = { onIntent(QuestionIntent.Reveal(false)) }, onAction),
        )
    }
}

/** What can be done with a question besides answering. */
@Composable
private fun QuestionWays(
    question: Question,
    hasPlus: Boolean,
    onAction: (QuestionAction) -> Unit,
) {
    val person = question.author?.takeUnless { question.isAnonymous }
    // Without Plus the hints offer stands prominently right where the question is read.
    if (question.isAnonymous && question.hint == SenderHint.Locked) {
        InfoNote(
            text = tr("inbox.senderInfo.lockedSubtitle"),
            icon = OnvoIcon.Lock,
            tone = NoteTone.Highlight,
            actionTitle = tr("inbox.hint.bannerCta"),
            onAction = { onAction(QuestionAction.Hints) },
        )
    }
    InfoNote(
        tr(if (person == null) "inbox.question.publicNote" else "inbox.question.replyNoteNamed"),
        icon = OnvoIcon.Globe,
    )
    GroupedSection {
        if (person != null) {
            ActionRow(
                tr("questions.answer.privately"),
                { onAction(QuestionAction.MessagePerson) },
                detail = tr("inbox.question.messageSender", "username" to person.username),
                icon = OnvoIcon.Chat,
                accessory = RowAccessory.Chevron,
            )
        } else if (question.hint != null && question.hint != SenderHint.Locked) {
            HintRow(question.hint, hasPlus) { onAction(QuestionAction.Hints) }
        }
        ActionRow(
            tr(if (question.isArchived) "inbox.unarchive" else "inbox.archive"),
            { onAction(if (question.isArchived) QuestionAction.Unarchive else QuestionAction.Archive) },
            icon = if (question.isArchived) OnvoIcon.Unarchive else OnvoIcon.Archive,
        )
    }
}

@Composable
private fun HintRow(
    hint: SenderHint?,
    hasPlus: Boolean,
    onClick: () -> Unit,
) {
    val country =
        (hint as? SenderHint.Revealed)?.country?.let { code ->
            OnvoCountry.byCode[code.uppercase()]?.label(LocalLanguage.current) ?: code
        }
    ActionRow(
        tr("inbox.senderInfo.title"),
        onClick,
        detail = if (hasPlus) null else tr("questions.hints.locked.title"),
        icon = OnvoIcon.MapPin,
        value = country,
        accessory = RowAccessory.Chevron,
        trailing = if (hasPlus) null else ({ Icon(OnvoIcon.Lock, null, size = 16.dp, tint = OnvoTheme.colors.textTertiary) }),
    )
}

@Composable
private fun QuestionBottomBar(
    question: Question,
    isCovered: Boolean,
    onAction: (QuestionAction) -> Unit,
) {
    when {
        question.wasSent -> {
            if (question.postId == null) return
            BottomActionBar {
                OnvoButton(
                    tr("sent.viewAnswer"),
                    { onAction(QuestionAction.OpenAnswer) },
                    icon = OnvoIcon.Chat,
                    kind = ButtonKind.GlassAction,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
        }
        else ->
            BottomActionBar(isVisible = !isCovered) {
                OnvoButton(
                    tr("inbox.question.reply"),
                    { onAction(QuestionAction.Answer) },
                    icon = OnvoIcon.Reply,
                    kind = ButtonKind.GlassAction,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
            }
    }
}

@Composable
private fun QuestionSkeleton() {
    Card(Modifier.fillMaxWidth().skeleton(), spacing = OnvoSpacing.lg) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            SkeletonCircle(size = 44.dp)
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                SkeletonLine(width = 150.dp)
                SkeletonLine(width = 60.dp, height = 10.dp)
            }
        }
        SkeletonText(lines = 3)
    }
}

/** For TalkBack and the menu: `@name` keeps its order inside Arabic text. */
internal val Author.mention: String get() = OnvoFormat.leftToRight("@$username")
