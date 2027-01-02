package me.onvo.feature.notifications.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Kind

internal val FaceSize = 44.dp

/** One or two faces with the sign of what happened. */
@Composable
internal fun NoticeFaces(
    notice: AppNotification,
    guestAvatar: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(FaceSize)) {
        val people = notice.actors
        when {
            notice.destination == null -> Symbol(OnvoIcon.BellOff)
            notice.isGuest -> Avatar(guestAvatar, tr("guest.name"), size = FaceSize, isGuest = true)
            people.size > 1 -> {
                Avatar(people[1].avatarUrl, people[1].name, Modifier.align(Alignment.TopEnd), size = STACKED, isBusiness = people[1].isBusiness)
                Rimmed(Modifier.align(Alignment.BottomStart).offset(x = (-2).dp, y = 2.dp)) {
                    Avatar(people[0].avatarUrl, people[0].name, size = STACKED, isBusiness = people[0].isBusiness)
                }
            }
            people.isNotEmpty() -> Avatar(people[0].avatarUrl, people[0].name, size = FaceSize, isBusiness = people[0].isBusiness)
            else -> Symbol(if (notice.kind == Kind.GameResponse) OnvoIcon.Link else OnvoIcon.Person)
        }
        if (notice.destination != null) {
            Rimmed(Modifier.align(Alignment.BottomEnd).offset(x = 7.dp, y = 7.dp)) { Mark(notice.kind) }
        }
    }
}

/** Sets a shape apart from the one below it. */
@Composable
private fun Rimmed(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Box(modifier.background(OnvoTheme.colors.card, CircleShape).padding(2.dp)) { content() }

@Composable
private fun Symbol(icon: OnvoIcon) = Box(Modifier.size(FaceSize).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) {
    Icon(icon, null, size = 21.dp, tint = OnvoTheme.colors.textSecondary)
}

@Composable
private fun Mark(kind: Kind) {
    val colors = OnvoTheme.colors
    val (disc, sign) =
        when (kind) {
            Kind.Like, Kind.StoryLike -> colors.heart to Color.White
            Kind.Repost -> colors.repost to colors.canvas
            Kind.GameComment, Kind.GameResponse, Kind.RoomReady, Kind.PlusGift, Kind.CrewInvite, Kind.CrewJoined ->
                colors.action to colors.onAction
            else -> colors.text to colors.canvas
        }
    Box(Modifier.size(22.dp).background(disc, CircleShape), Alignment.Center) {
        Icon(kind.icon, null, isSolid = true, size = 13.dp, tint = sign)
    }
}

private val STACKED: Dp = 30.dp
