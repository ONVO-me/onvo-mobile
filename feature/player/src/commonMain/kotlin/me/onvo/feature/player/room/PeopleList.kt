package me.onvo.feature.player.room

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.badges.BadgeAffiliation
import me.onvo.design.badges.MemberName
import me.onvo.design.components.GroupedSection
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.controls.VoiceAura
import me.onvo.feature.player.controls.VoiceAuraSource
import me.onvo.feature.player.controls.VoiceBars
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.photo
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.voice.VoiceMachine

/** Everybody in the room, in the order they came. */
@Composable
internal fun PeopleList(
    state: PlayerState,
    room: RoomSnapshot,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) = GroupedSection(title = tr("player.room.people"), isRaised = true) {
    for (seat in room.members) key(seat.id) { SeatRow(state, room, seat, prompts, onIntent) }
}

@Composable
private fun SeatRow(
    state: PlayerState,
    room: RoomSnapshot,
    seat: RoomMember,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val person = state.person(seat.id)
    val name = state.name(seat.id)
    val actions = SeatActions.of(seat, room, hasProfile = person != null, isBlocked = state.isBlocked(seat.id))
    var isMenuOpen by remember { mutableStateOf(false) }
    val openMenu = if (actions.isEmpty) null else ({ isMenuOpen = true })
    val manage = tr("player.member.manage", "name" to name)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (seat.connected) 1f else 0.55f }
            .padding(start = OnvoSpacing.lg, end = OnvoSpacing.xs, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val open = { onIntent(PlayerIntent.Show(PlayerPanel.Profile(seat.id))) }
        val touch =
            when {
                actions.profile -> Modifier.pressable(open, onLongClick = openMenu, longClickLabel = manage)
                openMenu != null -> Modifier.pressable(openMenu, manage)
                else -> Modifier
            }
        Row(
            Modifier.weight(1f).then(touch).padding(vertical = 2.dp),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            SeatFace(state, seat, person, name, size = 42.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    PersonName(name, person, Modifier.weight(1f, fill = false))
                    // A long name gives way, not this.
                    if (seat.id == room.selfID) {
                        Label("· " + tr("player.member.you"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
                    }
                }
                Text(
                    PlayerText.seat(seat, room),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.meta,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                SeatVoiceLine(state, seat.id)
            }
        }
        if (openMenu != null) {
            Box {
                IconButton(OnvoIcon.More, manage, openMenu, tint = OnvoTheme.colors.textSecondary)
                OnvoMenu(isMenuOpen, { isMenuOpen = false }, seatMenu(state, room, seat, name, prompts, onIntent), header = name)
            }
        }
    }
}

/** The name of a person with the badges of their account, or of somebody without one. */
@Composable
internal fun PersonName(
    name: String,
    person: RoomPerson?,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
    color: androidx.compose.ui.graphics.Color = OnvoTheme.colors.text,
    wraps: Boolean = false,
) = MemberName(
    name,
    modifier,
    isVerified = person?.isVerified == true,
    membershipBadge = person?.membershipBadge,
    creatorBadge = person?.creatorBadge,
    badges = person?.badges.orEmpty(),
    isBusiness = person?.accountType == "business",
    affiliation = person?.affiliation?.let { BadgeAffiliation(it.id, it.username, it.displayName ?: it.username, it.avatarUrl) },
    style = style,
    color = color,
    wraps = wraps,
)

/** Photo, flag of a guest, or a mask. The lemon ring says who speaks. */
@Composable
internal fun SeatFace(
    state: PlayerState,
    seat: RoomMember,
    person: RoomPerson?,
    name: String,
    size: Dp,
) {
    val isSpeaking = seat.id in state.voice.speaking && seat.id !in state.voice.silenced
    val isBusiness = person?.accountType == "business"
    Box(contentAlignment = Alignment.Center) {
        VoiceAura(VoiceAuraSource.Talking(isSpeaking), Modifier.size(size), hasRim = true, isSquare = isBusiness)
        if (person == null && seat.guest && seat.anonymous != true) {
            Box(Modifier.size(size).background(OnvoTheme.colors.fill, CircleShape).clearAndSetSemantics {}, Alignment.Center) {
                val flag = PlayerText.country(seat.country)?.flag
                if (flag != null) {
                    val textSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
                    Text(flag, style = OnvoTheme.type.body.copy(fontSize = textSize))
                } else {
                    Icon(OnvoIcon.Globe, null, size = size * 0.5f, tint = OnvoTheme.colors.textSecondary)
                }
            }
        } else {
            Avatar(
                person?.photo,
                name,
                size = size,
                isGuest = seat.anonymous == true,
                isBusiness = person?.accountType == "business",
            )
        }
    }
}

@Composable
private fun SeatVoiceLine(
    state: PlayerState,
    seat: String,
) {
    val voice = state.voice
    val isConnected = voice.link == VoiceMachine.Link.Connected || voice.link == VoiceMachine.Link.Rotating
    val shown = SeatVoice.of(seat, isConnected, voice.silenced, voice.speaking, voice.openMics) ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (shown == SeatVoice.Speaking) {
            VoiceBars(height = 10.dp, color = OnvoTheme.colors.accent)
        }
        Text(
            PlayerText.seatVoice(shown),
            color = if (shown == SeatVoice.Speaking) OnvoTheme.colors.accent else OnvoTheme.colors.textTertiary,
            style = OnvoTheme.type.caption,
        )
    }
}
