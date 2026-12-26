package me.onvo.feature.notifications.requests

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.AvatarStack
import me.onvo.design.media.StackPerson
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.feature.notifications.list.FaceSize
import me.onvo.feature.notifications.list.FollowBack

/** Somebody who asks to follow, with the two answers, or the way to follow them back. */
@Composable
internal fun RequestRowView(
    row: RequestRow,
    onOpen: (Author) -> Unit,
    onApprove: (Author) -> Unit,
    onDecline: (Author) -> Unit,
    modifier: Modifier = Modifier,
) {
    val padded = modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp)
    val controls = @Composable {
        if (row.isApproved) FollowBack(row.person, row.person.follow) else Answers(row.person, onApprove, onDecline)
    }
    if (isLargeText()) {
        Column(padded, Arrangement.spacedBy(10.dp)) {
            Identity(row.person, onOpen, Modifier.fillMaxWidth())
            controls()
        }
    } else {
        Row(padded, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            Identity(row.person, onOpen, Modifier.weight(1f))
            controls()
        }
    }
}

@Composable
private fun Identity(
    person: Author,
    onOpen: (Author) -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier.pressable({ onOpen(person) }).heightIn(min = 48.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Avatar(person.avatarUrl, person.name, size = FaceSize)
        Column(Modifier.weight(1f)) {
            Text(
                person.name,
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                OnvoFormat.leftToRight("@${person.username}"),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Answers(
    person: Author,
    onApprove: (Author) -> Unit,
    onDecline: (Author) -> Unit,
) {
    val haptics = rememberHaptics()
    val approve = tr("privacy.approve")
    val decline = tr("privacy.decline")
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoButton(
            title = approve,
            onClick = {
                haptics.success()
                onApprove(person)
            },
            modifier = Modifier.semantics { contentDescription = "$approve, ${person.name}" },
            size = ButtonSize.Small,
        )
        OnvoButton(
            title = decline,
            onClick = {
                haptics.tap()
                onDecline(person)
            },
            modifier = Modifier.semantics { contentDescription = "$decline, ${person.name}" },
            kind = ButtonKind.Secondary,
            size = ButtonSize.Small,
        )
    }
}

/** Many requests as one line that opens their page. */
@Composable
internal fun RequestSummary(
    state: RequestsState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val people = state.rows.filterNot { it.isApproved }.map { it.person }
    val first = people.firstOrNull() ?: return
    Row(
        modifier
            .fillMaxWidth()
            .pressableRow(onClick = onOpen)
            .heightIn(min = 72.dp)
            .padding(horizontal = 14.dp, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        if (!isLargeText()) {
            AvatarStack(
                people.map { StackPerson(it.id, it.name, it.avatarUrl) },
                Modifier,
                total = minOf(people.size, 3),
                size = 36.dp,
                border = OnvoTheme.colors.card,
            )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(tr("privacy.requests"), style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold))
            Text(
                if (state.total > 1) {
                    trPlural("alerts.requests.more", state.total - 1, "name" to first.name)
                } else {
                    tr("alerts.requests.from", "name" to first.name)
                },
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
            )
        }
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    }
}
