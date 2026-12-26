package me.onvo.feature.questions.question

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.ContentText
import me.onvo.design.text.Label
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.questions.Question
import me.onvo.shared.cards.invite.GameShareCard
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.posts.media.MovieCard
import me.onvo.shared.posts.media.PostPicture
import me.onvo.shared.posts.media.SongCard

/** A bubble as large as a letter: the corner near the sender is the small one. */
private val letterShape =
    RoundedCornerShape(
        topStart = OnvoRadius.card,
        topEnd = OnvoRadius.card,
        bottomEnd = OnvoRadius.card,
        bottomStart = OnvoRadius.bubbleTail,
    )

/** The question itself. While it is covered nothing of it is drawn or read aloud. */
@Composable
internal fun QuestionCard(
    question: Question,
    isCovered: Boolean,
    onReveal: () -> Unit,
    onAction: (QuestionAction) -> Unit,
    onLink: (String) -> Unit,
    onMention: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val motion = OnvoTheme.motion
    Box(modifier.fillMaxWidth().clip(letterShape).background(colors.card)) {
        if (question.isAnonymous && !question.wasSent) {
            // The mask of the sender, as large as the paper it is printed on.
            Icon(
                OnvoIcon.Incognito,
                null,
                Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-26).dp),
                isSolid = true,
                size = 168.dp,
                tint = colors.fill,
            )
        }
        Column(Modifier.fillMaxWidth().padding(OnvoSpacing.lg), Arrangement.spacedBy(OnvoSpacing.lg)) {
            QuestionSender(question, onAction)
            AnimatedContent(isCovered, transitionSpec = { motion.swap() }, label = "cover") { covered ->
                if (covered) {
                    QuestionCover(question.flaggedReason, onReveal, onReport = { onAction(QuestionAction.Report) })
                } else {
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
                        QuestionWords(question, onLink, onMention)
                        QuestionMedia(question)
                        question.about?.let { AboutPost(it, question.wasSent) { onAction(QuestionAction.OpenAbout) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionSender(
    question: Question,
    onAction: (QuestionAction) -> Unit,
) {
    val person = question.author
    val hidesPerson = question.isAnonymous && !question.wasSent
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
        if (hidesPerson || person == null) {
            Avatar(null, tr("guest.name"), size = 44.dp, isGuest = true)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Text(tr("inbox.question.anonymous"), style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
                RelativeTimeText(question.createdAt)
            }
        } else {
            AuthorAvatar(person, size = 44.dp)
            Column(
                Modifier.weight(1f).pressable({ onAction(QuestionAction.OpenPerson) }, label = tr("questions.openProfile")),
                Arrangement.spacedBy(1.dp),
            ) {
                AuthorName(person)
                RelativeTimeText(question.createdAt)
            }
        }
        if (!question.wasSent && !isLargeText()) OnlyYou()
    }
}

@Composable
private fun OnlyYou() {
    Row(
        Modifier.background(OnvoTheme.colors.fillPressed, OnvoShape.pill).padding(horizontal = 10.dp, vertical = 6.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Lock, null, size = 13.dp, tint = OnvoTheme.colors.text)
        Label(tr("inbox.question.onlyYou"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.text)
    }
}

/** Short questions are the art of the page. Long ones have to be read. */
@Composable
private fun wordsStyle(length: Int): TextStyle {
    val type = OnvoTheme.type
    return when {
        isLargeText() -> if (length < 120) type.title2 else type.body
        length < 90 -> type.largeTitle
        length < 180 -> type.title
        length < 320 -> type.title2
        else -> type.body
    }
}

@Composable
private fun QuestionWords(
    question: Question,
    onLink: (String) -> Unit,
    onMention: (String) -> Unit,
) {
    val body = question.body?.takeIf { it.isNotBlank() } ?: return
    ContentText(
        body,
        Modifier.fillMaxWidth().semantics { heading() },
        style = wordsStyle(body.length),
        isSelectable = true,
        onMention = onMention,
        onLink = onLink,
    )
}

@Composable
private fun QuestionMedia(question: Question) {
    val name = question.author?.takeUnless { question.isAnonymous }?.name ?: tr("guest.name")
    val photo = tr("feed.a11y.photo", "name" to name)
    when (val media = question.media) {
        is PostMedia.Image -> PostPicture(media.url, photo, settles = true)
        is PostMedia.Drawing -> PostPicture(media.url, tr("posts.a11y.drawing", "name" to name), settles = true)
        is PostMedia.Movie -> MovieCard(media)
        is PostMedia.Song -> SongCard(media)
        is PostMedia.Game -> GameShareCard(media.ref)
        // Questions have never carried these. Something newer than this app might.
        is PostMedia.Video, is PostMedia.Unknown ->
            Text(tr("notif.unavailable"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        null -> Unit
    }
}

/** The post that somebody asks about. */
@Composable
private fun AboutPost(
    about: Question.AboutPost,
    wasSent: Boolean,
    onOpen: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val opens = about.postId != null
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (opens) Modifier.pressable(onOpen, label = tr("questions.openPost")) else Modifier)
            .clip(OnvoShape.lg)
            .background(colors.canvas)
            .border(1.dp, colors.hairline, OnvoShape.lg)
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(colors.ring))
        Column(Modifier.weight(1f).padding(OnvoSpacing.md), Arrangement.spacedBy(3.dp)) {
            Text(
                tr(if (wasSent) "questions.about.sent" else "questions.about"),
                style = OnvoTheme.type.caption,
                color = colors.textSecondary,
            )
            val words = about.body?.takeIf { it.isNotBlank() } ?: tr(if (opens) "feed.card.viewPost" else "feed.card.unavailable")
            Text(
                words,
                Modifier.fillMaxWidth(),
                style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
                color = if (opens) colors.text else colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (opens) {
            Icon(
                OnvoIcon.ChevronRight,
                null,
                Modifier.align(Alignment.CenterVertically).padding(end = OnvoSpacing.md),
                size = 16.dp,
                tint = colors.textTertiary,
            )
        }
    }
}

/** Covers words that may hurt. The reader decides, and only for this visit. */
@Composable
private fun QuestionCover(
    reason: String?,
    onReveal: () -> Unit,
    onReport: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.lg),
        Arrangement.spacedBy(OnvoSpacing.lg),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).background(OnvoTheme.colors.fillPressed, CircleShape), Alignment.Center) {
            Icon(OnvoIcon.EyeOff, null, size = 28.dp, tint = OnvoTheme.colors.text)
        }
        Text(
            tr(if (reason == "harassment") "inbox.question.hiddenHarassment" else "inbox.question.hiddenOther"),
            Modifier.padding(horizontal = OnvoSpacing.lg),
            style = OnvoTheme.type.body,
            color = OnvoTheme.colors.text,
            textAlign = TextAlign.Center,
        )
        FlowLayout(alignment = Alignment.CenterHorizontally) {
            OnvoButton(tr("inbox.question.show"), onReveal, icon = OnvoIcon.Eye, kind = ButtonKind.Secondary, size = ButtonSize.Regular)
            OnvoButton(tr("inbox.report"), onReport, icon = OnvoIcon.Flag, kind = ButtonKind.Plain, size = ButtonSize.Regular)
        }
    }
}
