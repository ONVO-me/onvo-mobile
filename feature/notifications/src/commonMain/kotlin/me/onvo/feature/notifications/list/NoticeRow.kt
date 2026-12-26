package me.onvo.feature.notifications.list

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.SwipeTone
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artEdge
import me.onvo.design.text.RelativeTimeText
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.AppNotification.State
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.Relation
import me.onvo.shared.people.UnfollowDialog
import me.onvo.shared.people.rememberFollowControl
import me.onvo.shared.people.rememberPeopleActions

/** A row with everything that can be done with it: tap, swipes and the menu. */
@Composable
internal fun NoticeCell(
    notice: AppNotification,
    follow: FollowState?,
    guestAvatar: String?,
    onIntent: (NotificationsIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isMenuOpen by remember { mutableStateOf(false) }
    var isBlocking by remember { mutableStateOf(false) }
    val remove = { onIntent(NotificationsIntent.Remove(notice)) }
    val markRead = { onIntent(NotificationsIntent.MarkRead(notice)) }
    val isRead = notice.state == State.Read
    SwipeActions(
        modifier = modifier,
        start =
            if (isRead) {
                persistentListOf()
            } else {
                persistentListOf(
                    SwipeAction(tr("alerts.markRead"), OnvoIcon.Check, SwipeTone.Action, markRead),
                )
            },
        end = persistentListOf(SwipeAction(tr("notif.remove"), OnvoIcon.Trash, SwipeTone.Danger, remove)),
        allowsFullSwipe = true,
        surface = OnvoTheme.colors.card,
        onLongClick = { isMenuOpen = true },
        onClick = { onIntent(NotificationsIntent.Open(notice)) },
    ) {
        Box {
            NoticeRow(notice, follow, guestAvatar)
            OnvoMenu(isMenuOpen, { isMenuOpen = false }, menu(notice, onIntent) { isBlocking = true })
        }
    }
    val person = notice.onlyPerson
    if (isBlocking && person != null) {
        val people = rememberPeopleActions()
        BlockDialog(person, onDismiss = { isBlocking = false }) {
            people.setBlocked(person, true) { onIntent(NotificationsIntent.Refresh) }
        }
    }
}

@Composable
private fun menu(
    notice: AppNotification,
    onIntent: (NotificationsIntent) -> Unit,
    onBlock: () -> Unit,
): List<MenuEntry> {
    val markRead = MenuEntry(tr("alerts.markRead"), OnvoIcon.Check) { onIntent(NotificationsIntent.MarkRead(notice)) }
    val mute = MenuEntry(tr("notif.muteSource"), OnvoIcon.BellOff) { onIntent(NotificationsIntent.MuteSource(notice)) }
    val key = notice.kind.preference
    val turnOff = MenuEntry(tr("notif.turnOff"), OnvoIcon.BellMinus) { key?.let { onIntent(NotificationsIntent.TurnOff(it)) } }
    val block =
        notice.onlyPerson?.let {
            MenuEntry(
                tr("postMenu.block", "username" to it.username),
                OnvoIcon.Ban,
                isDestructive = true,
                startsSection = true,
                onClick = onBlock,
            )
        }
    val remove =
        MenuEntry(tr("notif.remove"), OnvoIcon.Trash, isDestructive = true, startsSection = block == null) {
            onIntent(NotificationsIntent.Remove(notice))
        }
    return buildList {
        if (notice.state != State.Read) add(markRead)
        if (notice.mutablePost != null) add(mute)
        if (key != null) add(turnOff)
        block?.let(::add)
        add(remove)
    }
}

/** Who did what, when, and what it is about. */
@Composable
internal fun NoticeRow(
    notice: AppNotification,
    follow: FollowState?,
    guestAvatar: String?,
) {
    val isLarge = isLargeText()
    val newcomer = notice.onlyPerson?.takeIf { notice.kind == Kind.Follow && notice.destination != null && follow != null }
    val says = spoken(notice)
    val unread = tr("alerts.unread")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(14.dp),
    ) {
        NoticeFaces(notice, guestAvatar)
        Column(Modifier.weight(1f).heightIn(min = FaceSize), Arrangement.Center) {
            Words(
                notice,
                Modifier.clearAndSetSemantics {
                    contentDescription = says
                    if (notice.state != State.Read) stateDescription = unread
                },
            )
            if (newcomer != null && isLarge) FollowBack(newcomer, follow, Modifier.padding(top = OnvoSpacing.sm))
        }
        Row(
            Modifier.heightIn(min = FaceSize),
            Arrangement.spacedBy(10.dp),
            Alignment.CenterVertically,
        ) {
            if (newcomer != null && !isLarge) FollowBack(newcomer, follow)
            if (notice.targetMediaUrl != null && notice.destination != null && !isLarge) {
                RemoteImage(notice.targetMediaUrl, null, Modifier.size(FaceSize).clip(OnvoShape.md).artEdge(OnvoShape.md))
            }
            UnreadDot(notice.state != State.Read)
        }
    }
}

@Composable
private fun Words(
    notice: AppNotification,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    Column(modifier, Arrangement.spacedBy(3.dp)) {
        if (notice.destination == null) {
            Text(tr("notif.unavailable"), style = type.callout, color = colors.textSecondary)
        } else {
            Text(sentence(notice), style = type.callout.copy(fontWeight = FontWeight.Normal))
            notice.quote?.let {
                Text(
                    "“$it”",
                    style = type.meta.copy(textDirection = TextDirection.Content),
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RelativeTimeText(notice.createdAt, style = type.caption, color = colors.textTertiary)
    }
}

/** Keeps its place after it fades, so the row does not move. */
@Composable
private fun UnreadDot(isUnread: Boolean) {
    val alpha by animateFloatAsState(if (isUnread) 1f else 0f, OnvoMotion.fade(), label = "unread")
    Box(Modifier.alpha(alpha).size(8.dp).background(OnvoTheme.colors.ring, CircleShape))
}

@Composable
internal fun FollowBack(
    person: Author,
    follow: FollowState?,
    modifier: Modifier = Modifier,
) {
    val control = rememberFollowControl(if (follow == null) person else person.with(follow))
    val title =
        when (control.relation) {
            Relation.None -> tr("alerts.followBack")
            Relation.Requested -> tr("profile.follow.requested")
            Relation.Following -> tr("profile.follow.following")
            Relation.Self, Relation.Blocked -> return
        }
    OnvoButton(
        title = title,
        onClick = control::tap,
        modifier = modifier,
        kind = if (control.relation == Relation.None) ButtonKind.Inverse else ButtonKind.Secondary,
        size = ButtonSize.Small,
    )
    if (control.isAsking) {
        UnfollowDialog(person, onConfirm = control::unfollow, onDismiss = control::stopAsking)
    }
}
