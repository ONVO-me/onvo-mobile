package me.onvo.feature.player.notices

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PlayNotice
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.ui.PlayerBanner
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomWait

/**
 * The one line under the controls: a release, an absent host, a room that ended, a wait, or a
 * short message. Only the ones with buttons take touches.
 */
@Composable
internal fun PlayerBannerView(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = OnvoTheme.motion
    val banner = PlayerBanner.of(state.session, state.chrome.dismissedEnding)
    AnimatedContent(
        banner,
        modifier,
        transitionSpec = {
            val enter =
                if (motion.isReduced) {
                    fadeIn(motion.fade())
                } else {
                    fadeIn(motion.control()) +
                        slideInVertically(motion.control()) { -it / 4 }
                }
            val exit =
                if (motion.isReduced) {
                    fadeOut(motion.fade())
                } else {
                    fadeOut(motion.control()) +
                        slideOutVertically(motion.control()) { -it / 4 }
                }
            enter togetherWith exit
        },
        contentAlignment = Alignment.TopCenter,
        contentKey = { it?.let { shown -> shown::class to (shown as? PlayerBanner.Notice)?.notice } },
        label = "banner",
    ) { shown ->
        Box {
            when (shown) {
                is PlayerBanner.Release -> ReleaseBanner(shown, state.room != null, onIntent)
                is PlayerBanner.OwnRoom -> OwnRoomBanner(shown, state.session.entry.isBusy, onIntent)
                is PlayerBanner.HostAway ->
                    BannerCapsule(OnvoIcon.Hourglass) {
                        CountedLine(tr("player.host.away"), shown.hostReturn.deadline, style = bannerStyle())
                    }
                is PlayerBanner.Ending -> EndingBanner(shown, state.session.entry.isBusy, onIntent)
                is PlayerBanner.Waiting -> WaitingBanner(shown.entry, onIntent)
                is PlayerBanner.Notice -> NoticeBanner(shown.notice, onIntent)
                null -> Unit
            }
        }
    }
}

@Composable
private fun bannerStyle() = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold)

/** Dark glass that keeps small text readable over any game. */
@Composable
private fun BannerCapsule(
    icon: OnvoIcon? = null,
    tint: Color = OnvoTheme.colors.action,
    content: @Composable RowScope.() -> Unit,
) = Row(
    Modifier
        .background(Color.Black.copy(alpha = 0.62f), OnvoShape.xxl)
        .glass(GlassVariant.Tinted(Color.Black), OnvoShape.xxl)
        .heightIn(min = 44.dp)
        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
        .semantics(mergeDescendants = false) {},
    Arrangement.spacedBy(10.dp),
    Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, null, isSolid = true, size = 18.dp, tint = tint)
    content()
}

@Composable
private fun RowScope.BannerText(
    text: String,
    maxLines: Int = 4,
) = Text(
    text,
    Modifier.weight(1f, fill = false),
    color = OnvoTheme.colors.text,
    style = bannerStyle(),
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun NoticeBanner(
    notice: PlayNotice,
    onIntent: (PlayerIntent) -> Unit,
) {
    val tint =
        when (notice.tone) {
            PlayNotice.Tone.Info -> OnvoTheme.colors.text
            PlayNotice.Tone.Good -> OnvoTheme.colors.action
            PlayNotice.Tone.Bad -> OnvoTheme.colors.danger
        }
    BannerCapsule(notice.icon, tint) {
        BannerText(notice.text)
        notice.action?.let { OnvoButton(it.title, { onIntent(PlayerIntent.RunNotice) }, size = ButtonSize.Small) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReleaseBanner(
    banner: PlayerBanner.Release,
    isInRoom: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val reloadAt = banner.release.reloadAt
    BannerCapsule(OnvoIcon.Rocket) {
        if (reloadAt != null) {
            Column(Modifier.weight(1f, fill = false), Arrangement.spacedBy(2.dp)) {
                RestartCountdown(reloadAt.toLong(), bannerStyle(), OnvoTheme.colors.text)
                if (isInRoom) Text(tr("player.release.rejoin"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
            }
        } else {
            FlowRow(
                Modifier.weight(1f, fill = false),
                Arrangement.spacedBy(10.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterVertically,
            ) {
                Text(
                    tr("player.release.available", "version" to banner.release.version),
                    Modifier.padding(vertical = 6.dp),
                    color = OnvoTheme.colors.text,
                    style = bannerStyle(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OnvoButton(tr("player.load.reload"), { onIntent(PlayerIntent.Reload) }, size = ButtonSize.Small)
                    OnvoButton(
                        tr("player.release.later"),
                        { onIntent(PlayerIntent.DismissRelease) },
                        kind = ButtonKind.Plain,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

/** The game restarts for everybody at the same moment. */
@Composable
internal fun RestartCountdown(
    deadline: Long,
    style: TextStyle,
    color: Color,
) {
    val words = tr("player.release.countdown", "seconds" to SECONDS)
    CountdownText(deadline, style = style, color = color, limit = LAST_SECONDS) { words.replace(SECONDS, it.toString()) }
}

private const val SECONDS = "\u0001"

/** Everybody hears of a restart this long before it. */
private const val LAST_SECONDS = 15

/** The player hosted this room and left it. It waits a minute for them. */
@Composable
private fun OwnRoomBanner(
    banner: PlayerBanner.OwnRoom,
    isBusy: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) = BannerCapsule(OnvoIcon.Door) {
    CountedLine(
        tr("player.host.yours"),
        banner.hostReturn.deadline,
        Modifier.weight(1f, fill = false),
        bannerStyle(),
        OnvoTheme.colors.text,
    )
    OnvoButton(
        tr("player.entry.return"),
        { onIntent(PlayerIntent.ReturnTo(banner.hostReturn.roomID)) },
        size = ButtonSize.Small,
        isLoading = isBusy,
    )
}

@Composable
private fun EndingBanner(
    banner: PlayerBanner.Ending,
    isBusy: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) = BannerCapsule(OnvoIcon.Door, OnvoTheme.colors.text) {
    BannerText(tr(PlayerWords.ending(banner.ending.reason)))
    if (PlayerWords.canRejoin(banner.ending.reason)) {
        OnvoButton(
            tr("player.closed.rejoin"),
            { onIntent(PlayerIntent.ReturnTo(banner.ending.roomID)) },
            size = ButtonSize.Small,
            isLoading = isBusy,
        )
        // Messages without a way back leave by themselves.
        IconButton(OnvoIcon.Close, tr("common.close"), { onIntent(PlayerIntent.DismissEnding) }, size = 32.dp)
    }
}

/** Waiting goes on while the player plays. A tap shows the details. */
@Composable
private fun WaitingBanner(
    entry: RoomEntryState,
    onIntent: (PlayerIntent) -> Unit,
) = BannerCapsule {
    Row(
        Modifier.weight(1f, fill = false).pressable({ onIntent(PlayerIntent.Show(PlayerPanel.Room)) }),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Spinner(size = 16.dp, color = OnvoTheme.colors.action)
        Label(PlayerText.wait(entry).first, Modifier.weight(1f, fill = false), bannerStyle(), OnvoTheme.colors.text)
        val wait = (entry as? RoomEntryState.Waiting)?.wait
        if (wait is RoomWait.Approval) CountdownText(wait.expiresAt, style = bannerStyle())
    }
    IconButton(OnvoIcon.Close, tr("player.wait.cancel"), { onIntent(PlayerIntent.CancelEntry) }, size = 32.dp)
}
