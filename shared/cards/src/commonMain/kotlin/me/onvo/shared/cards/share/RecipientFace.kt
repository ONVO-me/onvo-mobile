package me.onvo.shared.cards.share

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.MemberName
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.GroupAvatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.shared.cards.game.GameWords

/** A face to send to. The face itself says how it went. */
@Composable
fun RecipientFace(
    recipient: Recipient,
    progress: SendProgress?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSent = progress == SendProgress.Sent
    val person = (recipient.kind as? Recipient.Kind.Person)?.person
    val name = person?.name?.substringBefore(' ') ?: recipient.name
    Column(
        modifier
            .width(76.dp)
            .recipientVoice(recipient, progress, onClick)
            .pressable(onClick = onClick)
            .padding(vertical = OnvoSpacing.xs),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterHorizontally,
    ) {
        RecipientPicture(recipient, progress, 60.dp)
        Label(
            if (isSent) tr("invite.sent") else name,
            Modifier.fillMaxWidth(),
            OnvoTheme.type.caption,
            if (isSent) OnvoTheme.colors.text else OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** The same as a row, for search results and large text. */
@Composable
fun RecipientRow(
    recipient: Recipient,
    progress: SendProgress?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLarge = isLargeText()
    Row(
        modifier
            .fillMaxWidth()
            .recipientVoice(recipient, progress, onClick)
            .pressableRow(onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = OnvoSpacing.page, vertical = 6.dp),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        RecipientPicture(recipient, progress, 44.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            val style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold)
            when (val kind = recipient.kind) {
                is Recipient.Kind.Person ->
                    MemberName(
                        kind.person.name,
                        isVerified = kind.person.isVerified,
                        membershipBadge = kind.person.membershipBadge,
                        creatorBadge = kind.person.creatorBadge,
                        badges = kind.person.badges,
                        style = style,
                    )
                is Recipient.Kind.Group -> Label(kind.name, style = style)
            }
            val detail =
                when (val kind = recipient.kind) {
                    is Recipient.Kind.Person -> GameWords.handle(kind.person.username)
                    is Recipient.Kind.Group -> tr("invite.group", "count" to kind.members)
                }
            Label(detail, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
            if (isLarge) SendWord(progress)
        }
        if (!isLarge) SendWord(progress)
    }
}

/** What a tap on the row does. */
@Composable
private fun SendWord(progress: SendProgress?) {
    val word =
        when (progress) {
            SendProgress.Sent -> "invite.openChat"
            is SendProgress.Failed -> "invite.retry"
            SendProgress.Sending, null -> "invite.send"
        }
    Label(
        tr(word),
        Modifier.alpha(if (progress == SendProgress.Sending) 0.4f else 1f),
        color = if (progress == SendProgress.Sent) OnvoTheme.colors.textSecondary else OnvoTheme.colors.accent,
    )
}

@Composable
private fun Modifier.recipientVoice(
    recipient: Recipient,
    progress: SendProgress?,
    onClick: () -> Unit,
): Modifier {
    val isSent = progress == SendProgress.Sent
    val label = tr(if (isSent) "invite.sentTo" else "invite.sendTo", "name" to recipient.name)
    val value =
        when (progress) {
            SendProgress.Sending -> tr("common.loading")
            is SendProgress.Failed -> tr("invite.failed")
            SendProgress.Sent, null -> null
        }
    val hint = if (isSent) tr("invite.openChat") else null
    return clearAndSetSemantics {
        contentDescription = label
        role = Role.Button
        value?.let { stateDescription = it }
        onClick(hint) {
            onClick()
            true
        }
    }
}

@Composable
private fun RecipientPicture(
    recipient: Recipient,
    progress: SendProgress?,
    size: Dp,
) {
    val colors = OnvoTheme.colors
    val faded by animateFloatAsState(if (progress == SendProgress.Sending) 0.55f else 1f, OnvoTheme.motion.control())
    Box(Modifier.size(size), Alignment.Center) {
        Box(Modifier.alpha(faded)) {
            when (val kind = recipient.kind) {
                is Recipient.Kind.Person -> Avatar(kind.person.avatarUrl, kind.person.name, size = size - 6.dp)
                is Recipient.Kind.Group ->
                    if (kind.avatars.size > 1) {
                        GroupAvatar(kind.avatars, size = size - 6.dp, border = colors.sheet)
                    } else {
                        Avatar(kind.avatars.firstOrNull(), kind.name, size = size - 6.dp)
                    }
            }
        }
        when (progress) {
            SendProgress.Sending -> SendingRing(Modifier.matchParentSize())
            SendProgress.Sent -> Box(Modifier.matchParentSize().border(2.dp, colors.ring, CircleShape))
            is SendProgress.Failed -> Box(Modifier.matchParentSize().border(2.dp, colors.danger, CircleShape))
            null -> Unit
        }
        val motion = OnvoTheme.motion
        AnimatedContent(
            progress,
            Modifier.align(Alignment.BottomEnd),
            transitionSpec = { motion.appear togetherWith motion.disappear },
            contentKey = { it?.let { state -> state::class } },
        ) { state ->
            val isSent = state == SendProgress.Sent
            if (isSent || state is SendProgress.Failed) {
                Box(
                    Modifier
                        .size(26.dp)
                        .background(colors.sheet, CircleShape)
                        .padding(2.dp)
                        .background(if (isSent) colors.action else colors.danger, CircleShape),
                    Alignment.Center,
                ) {
                    Icon(
                        if (isSent) OnvoIcon.Check else OnvoIcon.Refresh,
                        null,
                        size = 13.dp,
                        tint = if (isSent) colors.onAction else colors.sheet,
                    )
                }
            }
        }
    }
}

@Composable
private fun SendingRing(modifier: Modifier = Modifier) {
    val color = OnvoTheme.colors.ring
    val turn =
        if (LocalReduceMotion.current) {
            null
        } else {
            rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart))
        }
    Box(
        modifier.drawBehind {
            val line = 2.dp.toPx()
            drawArc(
                color = color,
                startAngle = -90f + (turn?.value ?: 0f),
                sweepAngle = 252f,
                useCenter = false,
                topLeft = Offset(line, line),
                size = Size(size.width - 2 * line, size.height - 2 * line),
                style = Stroke(line, cap = StrokeCap.Round),
            )
        },
    )
}
