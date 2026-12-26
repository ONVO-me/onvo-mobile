package me.onvo.shared.cards.rooms

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.onvo.core.state.value
import me.onvo.design.components.CappedText
import me.onvo.design.components.FactPill
import me.onvo.design.components.LiveDot
import me.onvo.design.components.PillSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.CoverImage
import me.onvo.design.media.artScrim
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.play.PlayStage
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.session.member
import me.onvo.shared.cards.CardServices
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.cardVoice

/** The public room somebody plays in right now. */
@Immutable
data class Presence(
    val person: Author,
    val item: RoomItem,
    val isHosting: Boolean,
    val isOwn: Boolean = false,
)

/** What [person] plays in, kept fresh while the screen shows it. Null while there is nothing to see. */
@Composable
fun rememberPresence(person: Author): Presence? {
    val services = cardServices() ?: return null
    val presence by remember(services, person.id) { services.presence(person) }.collectAsStateWithLifecycle(null)
    return presence?.takeIf { it.person.id == person.id }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun CardServices.presence(person: Author): Flow<Presence?> = play.stage
    .map { it == PlayStage.FullScreen }
    .distinctUntilChanged()
    .flatMapLatest { isCovered ->
        if (isCovered) return@flatMapLatest emptyFlow()
        rooms.liveRoomOf(person.id).flatMapLatest { found ->
            if (found == null) return@flatMapLatest flowOf(null)
            combine(games.card(found.game), session.state) { game, session ->
                game.value?.let { Presence(person, RoomItem(it, found.room), found.hosting, isOwn = session.member?.id == person.id) }
            }
        }
    }.distinctUntilChanged()

/**
 * The public room somebody plays in right now, below the header of their profile. There is
 * nothing to see, and no placeholder, while they play in none.
 */
@Composable
fun PresenceCard(
    presence: Presence?,
    modifier: Modifier = Modifier,
    taps: RoomTaps = roomTaps(),
) {
    // Keeps the room on the card while it leaves.
    var shown by remember { mutableStateOf(presence) }
    if (presence != null) shown = presence
    AnimatedVisibility(
        presence != null,
        modifier.fillMaxWidth(),
        enter = OnvoTheme.motion.unfold,
        exit = OnvoTheme.motion.fold,
    ) { shown?.let { PresenceContent(it, taps) } }
}

@Composable
private fun PresenceContent(
    presence: Presence,
    taps: RoomTaps,
) {
    val item = presence.item
    val open = { taps.open(item) }
    val words = presence.status + ". " + RoomWords.spoken(item, taps.isInside(item))
    val colors = OnvoTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .cardVoice(words, roomMenu(item, taps), item.room.name, open, tr("rooms.a11y.open"))
            .pressable(onClick = open)
            .clip(OnvoShape.xxl)
            .background(colors.card)
            .border(1.dp, colors.hairline, OnvoShape.xxl),
    ) {
        CoverImage(item.game.cover, GameWords.title(item.game), Modifier.fillMaxWidth(), radius = 0.dp) {
            OnArt(presence, Modifier.align(Alignment.BottomCenter))
        }
        val names: @Composable (Modifier) -> Unit = { place ->
            Column(place, Arrangement.spacedBy(3.dp)) {
                Text(
                    RoomWords.name(item.room),
                    style = OnvoTheme.type.headline,
                    maxLines = if (isLargeText()) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    GameWords.title(item.game),
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                    maxLines = if (isLargeText()) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isLargeText()) {
            Column(Modifier.padding(14.dp), Arrangement.spacedBy(OnvoSpacing.md)) {
                names(Modifier)
                RoomJoinButton(taps.action(item), open, isShort = true)
            }
        } else {
            Row(Modifier.padding(14.dp), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
                names(Modifier.weight(1f))
                RoomJoinButton(taps.action(item), open, isShort = true)
            }
        }
    }
}

@Composable
private fun OnArt(
    presence: Presence,
    modifier: Modifier = Modifier,
) {
    // The cover does not grow with the text. TalkBack and the lines below say the rest.
    CappedText {
        Row(
            modifier.fillMaxWidth().artScrim().padding(OnvoSpacing.md),
            Arrangement.spacedBy(OnvoSpacing.sm),
            Alignment.CenterVertically,
        ) {
            Avatar(presence.person.avatarUrl, presence.person.name, size = 34.dp)
            LiveDot(color = OnvoColors.Lemon)
            Label(presence.status, Modifier.weight(1f), OnvoTheme.type.meta, Color.White)
            FactPill(RoomWords.seats(presence.item.room), icon = OnvoIcon.People, surface = PillSurface.OnArt)
        }
    }
}

/** The way into the same room, for a bar that stays while the header of the profile scrolls away. */
@Composable
fun PresencePill(
    presence: Presence,
    modifier: Modifier = Modifier,
    taps: RoomTaps = roomTaps(),
) {
    val words = RoomWords.spoken(presence.item, taps.isInside(presence.item))
    Box(modifier) {
        RoomJoinButton(
            taps.action(presence.item),
            { taps.open(presence.item) },
            Modifier.semantics { contentDescription = words },
            isShort = true,
        )
    }
}

private val Presence.status: String
    @Composable
    get() =
        tr(
            when {
                isOwn -> "rooms.state.yours"
                isHosting -> "rooms.presence.hosting"
                else -> "rooms.presence.playing"
            },
        )
