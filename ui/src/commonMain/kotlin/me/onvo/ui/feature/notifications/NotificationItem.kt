@file:OptIn(io.github.nativra.ui.ExperimentalNativraUiApi::class)

package me.onvo.ui.feature.notifications

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.uikit.UIKitImage
import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.core.time.RelativeTime
import me.onvo.domain.feature.notifications.AppNotification
import me.onvo.domain.feature.notifications.NotificationKind
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalAppLocale
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.tr
import me.onvo.ui.image.OnvoAsyncImage
import me.onvo.ui.image.resolveOnvoImageUrl
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.pressScale
import org.jetbrains.compose.resources.DrawableResource

// Retained for backwards compatibility with composeApp/App.kt until shell cleans up legacy icons.
data class NotificationIcons(
    val newFollower: DrawableResource,
    val intoUser: DrawableResource,
    val emptyStateRingtone: DrawableResource? = null,
)

val LocalNotificationIcons = staticCompositionLocalOf<NotificationIcons?> { null }

/**
 * Single notification card mirroring iOS `NotificationsView.rowContent`:
 * - 44dp single avatar OR up to 3 overlapping 32dp avatars (`-14dp` spacing) for grouped notifications.
 * - 18dp circular type badge at bottom-end with 1.5dp `systemBackground` border.
 * - Bold actor summary + regular secondary action clause across all 9 backend types (incl. bookmark).
 * - Unread 7dp brand dot + localized `RelativeTime.short`.
 * - Preview snippet (suppressed on storyView / storyLike / follow) + 44dp trailing media thumb.
 * - Long-press or trailing menu opens native `AdaptiveDropDown` (mute post, mute actor, turn off, remove).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotificationItem(
    notification: AppNotification,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    guestAvatarUrl: String? = null,
    onMarkRead: () -> Unit = {},
    readPending: Boolean = false,
    now: Instant = Clock.System.now(),
    onRemove: (() -> Unit)? = null,
    onMute: (() -> Unit)? = null,
    onMuteActor: (() -> Unit)? = null,
    onTurnOff: (() -> Unit)? = null,
) {
    val available = notification.destination != null
    val hasActions = onRemove != null || onMute != null || onMuteActor != null || onTurnOff != null
    var menuExpanded by remember(notification.id) { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(OnvoRadius.lg)
    val opaqueCardFill = OnvoColor.cardFill.compositeOver(OnvoColor.systemGroupedBackground)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (available) {
                    Modifier.pressScale(interactionSource, pressedScale = 0.985f, pressedAlpha = 0.6f)
                } else {
                    Modifier
                },
            )
            .clip(cardShape)
            .background(opaqueCardFill)
            .then(
                if (available || hasActions) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = available || hasActions,
                        onClick = { if (available && !readPending) onClick() },
                        onLongClick = if (hasActions) ({ menuExpanded = true }) else null,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (available) 1f else 0.65f),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                NotificationAvatarWithBadge(
                    notification = notification,
                    guestAvatarUrl = guestAvatarUrl,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NotificationSummaryText(
                            notification = notification,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (!notification.isRead) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(OnvoColor.brand),
                                )
                            }
                            val locale = LocalAppLocale.current
                            val relative = remember(notification.updatedAt, now, locale) {
                                RelativeTime.short(
                                    instant = notification.updatedAt,
                                    now = now,
                                    locale = locale.code,
                                )
                            }
                            Text(
                                text = relative,
                                style = OnvoFont.caption2,
                                color = OnvoColor.secondaryLabel,
                                maxLines = 1,
                            )
                        }
                    }

                    val preview = notification.displayPreview()
                    if (preview != null) {
                        Text(
                            text = preview,
                            style = OnvoFont.caption1.autoDirection(),
                            color = OnvoColor.secondaryLabel,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val mediaUrl = remember(notification.targetMediaUrl) {
                    resolveOnvoImageUrl(notification.targetMediaUrl)
                }
                if (mediaUrl != null) {
                    OnvoAsyncImage(
                        url = mediaUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholder = OnvoColor.secondarySystemBackground,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(9.dp)),
                    )
                }

                if (hasActions) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = tr("common.more"),
                                tint = OnvoColor.secondaryLabel,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        NotificationActionsMenu(
                            expanded = menuExpanded,
                            onDismiss = { menuExpanded = false },
                            notification = notification,
                            onMute = onMute,
                            onMuteActor = onMuteActor,
                            onTurnOff = onTurnOff,
                            onRemove = onRemove,
                        )
                    }
                }
            }

            if (!available) {
                Text(
                    text = tr("notif.unavailable"),
                    style = OnvoFont.footnote,
                    color = OnvoColor.secondaryLabel,
                )
            }
        }
    }
}

@Composable
private fun NotificationAvatarWithBadge(
    notification: AppNotification,
    guestAvatarUrl: String?,
) {
    val badgeBg = badgeColor(notification.kind)
    val badgeIcon = badgeVector(notification.kind)

    Box {
        when {
            notification.isGuest -> {
                Avatar(
                    url = guestAvatarUrl,
                    name = tr("guest.name"),
                    size = 44.dp,
                    isGuest = guestAvatarUrl == null,
                )
            }
            else -> {
                val shown = remember(notification.actors) {
                    notification.actors.filter { it.username.isNotBlank() }.take(3)
                }
                when {
                    shown.size >= 2 -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy((-14).dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            shown.forEach { actor ->
                                Avatar(
                                    url = actor.avatarUrl,
                                    name = actor.name.ifBlank { actor.username },
                                    size = 32.dp,
                                    modifier = Modifier
                                        .border(2.dp, OnvoColor.systemBackground, CircleShape),
                                )
                            }
                        }
                    }
                    shown.size == 1 -> {
                        val actor = shown.first()
                        Avatar(
                            url = actor.avatarUrl,
                            name = actor.name.ifBlank { actor.username },
                            size = 44.dp,
                        )
                    }
                    !notification.actorAvatarUrl.isNullOrBlank() ||
                        !notification.actorName.isNullOrBlank() ||
                        !notification.actorUsername.isNullOrBlank() -> {
                        Avatar(
                            url = notification.actorAvatarUrl,
                            name = notification.actorName
                                ?: notification.actorUsername
                                ?: tr("inbox.someone"),
                            size = 44.dp,
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(OnvoColor.secondarySystemBackground),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 3.dp, y = 3.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(badgeBg)
                .border(1.5.dp, OnvoColor.systemBackground, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(10.dp),
            )
        }
    }
}

@Composable
private fun NotificationSummaryText(
    notification: AppNotification,
    modifier: Modifier = Modifier,
) {
    val actionText = tr(actionKey(notification.kind))
    val lead = when {
        notification.isGuest -> tr("guest.name")
        notification.actors.isNotEmpty() -> {
            val first = notification.actors.first()
            first.name.ifBlank { first.username }
        }
        else -> notification.actorName?.takeIf { it.isNotBlank() }
            ?: notification.actorUsername?.takeIf { it.isNotBlank() }
            ?: ""
    }

    val names = when {
        lead.isEmpty() -> ""
        notification.actorCount <= 1 || notification.isGuest -> lead
        notification.actorCount == 2 && notification.actors.size >= 2 -> {
            val second = notification.actors[1].let { it.name.ifBlank { it.username } }
            tr("notif.aggTwo", "a" to lead, "b" to second)
        }
        else -> tr("notif.aggOthers", "a" to lead, "count" to (notification.actorCount - 1).coerceAtLeast(1))
    }

    val labelColor = OnvoColor.label
    val secondaryColor = OnvoColor.secondaryLabel
    val annotated = buildAnnotatedString {
        if (names.isNotEmpty() && notification.kind != NotificationKind.System) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = labelColor)) {
                append(names)
            }
            append(" ")
        }
        withStyle(SpanStyle(color = secondaryColor)) {
            append(actionText)
        }
    }

    Text(
        text = annotated,
        style = OnvoFont.subheadline.autoDirection(),
        modifier = modifier,
    )
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.NotificationActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    notification: AppNotification,
    onMute: (() -> Unit)?,
    onMuteActor: (() -> Unit)?,
    onTurnOff: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val actorUsername = notification.actors.firstOrNull { it.username.isNotBlank() }?.username
        ?: notification.actorUsername?.takeIf { it.isNotBlank() }
    val muteSourceLabel = tr("notif.muteSource")
    val muteActorLabel = actorUsername?.let { tr("notif.mute", "username" to it) }
    val turnOffLabel = tr("notif.turnOff")
    val removeLabel = tr("notif.remove")

    val iosItems = buildList {
        if (onMute != null) {
            add(
                AdaptiveDropDownItem(
                    title = muteSourceLabel,
                    iosIcon = UIKitImage.SystemName("bell.slash"),
                    onClick = {
                        onDismiss()
                        onMute()
                    },
                ),
            )
        }
        if (onMuteActor != null && muteActorLabel != null) {
            add(
                AdaptiveDropDownItem(
                    title = muteActorLabel,
                    iosIcon = UIKitImage.SystemName("person.slash"),
                    onClick = {
                        onDismiss()
                        onMuteActor()
                    },
                ),
            )
        }
        if (onTurnOff != null) {
            add(
                AdaptiveDropDownItem(
                    title = turnOffLabel,
                    iosIcon = UIKitImage.SystemName("bell.badge.slash"),
                    onClick = {
                        onDismiss()
                        onTurnOff()
                    },
                ),
            )
        }
        if (onRemove != null) {
            add(
                AdaptiveDropDownItem(
                    title = removeLabel,
                    iosIcon = UIKitImage.SystemName("trash"),
                    isDestructive = true,
                    onClick = {
                        onDismiss()
                        onRemove()
                    },
                ),
            )
        }
    }

    AdaptiveDropDown(
        expanded = expanded,
        onDismissRequest = onDismiss,
        iosItems = iosItems,
    ) {
        if (onMute != null) {
            DropdownMenuItem(
                text = { Text(muteSourceLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
                leadingIcon = {
                    Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = OnvoColor.label)
                },
                onClick = {
                    onDismiss()
                    onMute()
                },
            )
        }
        if (onMuteActor != null && muteActorLabel != null) {
            DropdownMenuItem(
                text = { Text(muteActorLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
                leadingIcon = {
                    Icon(Icons.Outlined.PersonOff, contentDescription = null, tint = OnvoColor.label)
                },
                onClick = {
                    onDismiss()
                    onMuteActor()
                },
            )
        }
        if (onTurnOff != null) {
            DropdownMenuItem(
                text = { Text(turnOffLabel, style = OnvoFont.subheadline, color = OnvoColor.label) },
                leadingIcon = {
                    Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = OnvoColor.label)
                },
                onClick = {
                    onDismiss()
                    onTurnOff()
                },
            )
        }
        if (onRemove != null) {
            DropdownMenuItem(
                text = { Text(removeLabel, style = OnvoFont.subheadline, color = OnvoColor.destructive) },
                leadingIcon = {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = OnvoColor.destructive)
                },
                onClick = {
                    onDismiss()
                    onRemove()
                },
            )
        }
    }
}

/** Suppresses previews on storyView / storyLike / follow so sibling story comments never leak. */
private fun AppNotification.displayPreview(): String? = when (kind) {
    NotificationKind.StoryView,
    NotificationKind.StoryLike,
    NotificationKind.NewFollower,
    -> null
    else -> body.takeIf { it.isNotBlank() }
}

@Composable
private fun badgeColor(kind: NotificationKind): Color = when (kind) {
    NotificationKind.PostLike, NotificationKind.StoryLike -> OnvoColor.likeActive
    NotificationKind.NewFollower -> OnvoColor.brand
    NotificationKind.Repost -> OnvoColor.green
    NotificationKind.Bookmark -> OnvoColor.orange
    NotificationKind.PostReply,
    NotificationKind.StoryReply,
    NotificationKind.MessageReceived,
    NotificationKind.MentionInPost,
    NotificationKind.MentionInStory,
    -> OnvoColor.blue
    NotificationKind.StoryView -> OnvoColor.systemGray
    NotificationKind.Recommendation, NotificationKind.System -> OnvoColor.brand
}

private fun badgeVector(kind: NotificationKind): ImageVector = when (kind) {
    NotificationKind.MessageReceived -> Icons.Outlined.HelpOutline
    NotificationKind.NewFollower -> Icons.Outlined.PersonAdd
    NotificationKind.PostReply -> Icons.AutoMirrored.Outlined.Reply
    NotificationKind.PostLike, NotificationKind.StoryLike -> Icons.Filled.Favorite
    NotificationKind.Repost -> Icons.Outlined.Repeat
    NotificationKind.Bookmark -> Icons.Filled.Bookmark
    NotificationKind.StoryView -> Icons.Outlined.Visibility
    NotificationKind.StoryReply -> Icons.Outlined.ChatBubbleOutline
    NotificationKind.MentionInPost,
    NotificationKind.MentionInStory,
    NotificationKind.Recommendation,
    NotificationKind.System,
    -> Icons.Outlined.NotificationsNone
}

private fun actionKey(kind: NotificationKind): String = when (kind) {
    NotificationKind.MessageReceived -> "notif.question"
    NotificationKind.NewFollower -> "notif.follow"
    NotificationKind.PostReply -> "notif.reply"
    NotificationKind.PostLike -> "notif.like"
    NotificationKind.Repost -> "notif.repost"
    NotificationKind.Bookmark -> "notif.bookmark"
    NotificationKind.StoryLike -> "notif.story_like"
    NotificationKind.StoryView -> "notif.story_view"
    NotificationKind.StoryReply -> "notif.story_comment"
    NotificationKind.MentionInPost, NotificationKind.MentionInStory -> "notif.reply"
    NotificationKind.Recommendation, NotificationKind.System -> "notif.title"
}
