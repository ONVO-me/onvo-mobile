package me.onvo.feature.player.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.room.PersonName
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerReport
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.rememberIs24Hour
import me.onvo.play.contract.RoomChatTarget

/** One message. The first of a run carries the name, the last one the time. */
@Composable
internal fun ChatBubble(
    state: PlayerState,
    row: ChatRow,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entry = row.entry
    val isMine = entry.isMine
    val person = state.person(entry.message.from)
    val time = PlayerText.time(entry.sentAtMillis, rememberIs24Hour())
    val menu = bubbleMenu(state, entry, prompts, onIntent)
    val mentionsMe = !isMine && RoomMentions.mentions(entry.message.text, state.session.me?.username)
    val spoken =
        listOfNotNull(
            tr(
                "player.a11y.message",
                "name" to if (isMine) tr("player.member.you") else entry.senderName,
                "text" to entry.message.text,
                "time" to time,
            ),
            if (mentionsMe) tr("player.a11y.mentioned") else null,
        ).joinToString(". ")
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = if (row.startsRun) 14.dp else 3.dp)
            .clearAndSetSemantics {
                contentDescription = spoken
                customActions =
                    menu.map { item ->
                        CustomAccessibilityAction(item.title) {
                            item.onClick()
                            true
                        }
                    }
            },
    ) {
        row.day?.let {
            Text(
                PlayerText.day(it),
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = OnvoSpacing.sm),
                color = OnvoTheme.colors.textTertiary,
                style = OnvoTheme.type.caption,
            )
        }
        Column(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(3.dp),
            if (isMine) Alignment.End else Alignment.Start,
        ) {
            if (row.startsRun && !isMine) {
                PersonName(
                    entry.senderName,
                    person,
                    Modifier.padding(start = 6.dp),
                    OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold),
                    OnvoTheme.colors.textSecondary,
                )
            }
            BubbleText(state, row, mentionsMe, menu)
            if (row.endsRun) {
                Text(time, Modifier.padding(horizontal = 6.dp), color = OnvoTheme.colors.textTertiary, style = OnvoTheme.type.caption)
            }
        }
    }
}

@Composable
private fun BubbleText(
    state: PlayerState,
    row: ChatRow,
    mentionsMe: Boolean,
    menu: List<MenuEntry>,
) {
    val entry = row.entry
    val colors = OnvoTheme.colors
    val opacity by animateFloatAsState(if (entry.isPending) 0.55f else 1f, OnvoTheme.motion.fade())
    val shape = bubbleShape(row)
    val names =
        state.session.people.values
            .mapTo(mutableSetOf()) { it.username }
    val text = entry.message.text
    // Mine are lemon already, so weight alone has to do there.
    val mention = SpanStyle(fontWeight = FontWeight.SemiBold, color = if (entry.isMine) colors.onAction else colors.accent)
    Text(
        buildAnnotatedString {
            append(text)
            for (range in RoomMentions.ranges(text, names)) addStyle(mention, range.first, range.last + 1)
        },
        Modifier
            .padding(start = if (entry.isMine) 48.dp else 0.dp, end = if (entry.isMine) 0.dp else 48.dp)
            .graphicsLayer { alpha = opacity }
            .clip(shape)
            .contextMenu(menu)
            .background(if (entry.isMine) colors.action else colors.cardRaised)
            .border(1.dp, if (mentionsMe) colors.ring else Color.Transparent, shape)
            .padding(horizontal = 15.dp, vertical = 9.dp),
        color = if (entry.isMine) colors.onAction else colors.text,
        style = OnvoTheme.type.callout.copy(textDirection = TextDirection.Content),
    )
}

/** Bubbles of a run lean on each other on the sender's side. */
private fun bubbleShape(row: ChatRow): Shape {
    val round = OnvoRadius.bubble
    val top = if (row.startsRun) round else OnvoRadius.bubbleTail
    val bottom = if (row.endsRun) round else OnvoRadius.bubbleTail
    return if (row.entry.isMine) RoundedCornerShape(round, top, bottom, round) else RoundedCornerShape(top, round, round, bottom)
}

@Composable
private fun bubbleMenu(
    state: PlayerState,
    entry: ChatEntry,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
): List<MenuEntry> {
    val seat = entry.message.from
    val person = state.person(seat)
    val direct = RoomChatTarget.Direct(seat)
    val copy = MenuEntry(tr("player.chat.copy"), OnvoIcon.Copy) { onIntent(PlayerIntent.CopyText(entry.message.text)) }
    if (entry.isMine) return listOf(copy)
    val profile = MenuEntry(tr("player.member.viewProfile"), OnvoIcon.Person) { onIntent(PlayerIntent.Show(PlayerPanel.Profile(seat))) }
    val message = MenuEntry(tr("player.member.message"), OnvoIcon.Chat) { onIntent(PlayerIntent.Conversation(direct)) }
    val hide = MenuEntry(tr("player.chat.hidePlayer"), OnvoIcon.EyeOff) { onIntent(PlayerIntent.HideMessages(seat, true)) }
    // Nobody knows the account of a guest. The room they write in can be looked at.
    val room = state.room?.takeIf { it.listing.listed }
    val game = state.game?.takeUnless { it.isLink }
    val about =
        when {
            person != null -> PlayerReport.OfPlayer(person)
            room != null && game != null -> PlayerReport.OfRoom(room.id, game.id)
            else -> null
        }
    val report =
        MenuEntry(
            tr(if (person != null) "player.profile.report" else "player.room.report"),
            OnvoIcon.Flag,
            isDestructive = true,
            startsSection = true,
        ) { prompts.report = about }
    val block =
        MenuEntry(tr("postMenu.block", "username" to person?.username.orEmpty()), OnvoIcon.Ban, isDestructive = true) {
            prompts.blocking =
                person
        }
    return buildList {
        add(copy)
        if (person != null) add(profile)
        if (direct in state.chat.conversations && state.chat.target != direct) add(message)
        add(hide)
        if (about != null) add(report)
        if (state.session.hasAccount && person != null) add(block)
    }
}
